# Process crashes at exit while a `future` is still running

**Proposed title:** SIGSEGV/SIGABRT on exit when a `future` (or other GC-registered thread) is still blocked

**Overlap:** This is likely the same teardown problem as open #854. That issue reports a segfault after user code completes, which an explicit `(cpp/exit 0)` avoids. That case involved cpp-httplib. This reproduction needs only core `future` and `promise`. Recommendation: post it as a comment on #854 rather than file a new issue. Closed #986 and #1141 also involved futures and exit status 139, but they crash while threads run, not at exit.

## Description

If the program body returns while a `future` thread is still running, the process crashes during teardown. Of four runs, two segfaulted (139) and two aborted (134). Clojure JVM waits about a minute for the agent pool, or exits immediately after `shutdown-agents`; it does not crash. Detached GC-registered threads created through C++ interop crash the same way.

`jank_shutdown_dynamic_embedded` has `/* TODO: Tear down RT context. Stop all background threads. */`. The `llvm_shutdown_obj` in `jank_init_dynamic` appears to destroy JIT state while the background thread still runs JIT-compiled code or allocates.

## Reproduction steps

`repro.jank`:

```clojure
(def gate (promise))
(def blocked (future (deref gate)))
(println "body done")
```

```
$ jank run repro.jank; echo "exit status: $?"
Segmentation fault (core dumped)
exit status: 139
```

`body done` is usually lost because stdout is not flushed before the crash, and `(flush)` is unported (see the `flush-unported` draft). Full output: `actual.txt`.

Expected output: `body done`, then exit status 0, or a documented wait for non-daemon threads.

A workaround that skips teardown exits with 0:

```clojure
(cpp/raw "#include <cstdio>\n#include <cstdlib>")
(def gate (promise))
(def blocked (future (deref gate)))
(println "body done")
(cpp/std.fflush cpp/nullptr)
(cpp/std._Exit 0)
```

This workaround is saved as `workaround.jank`.

## Narrowed cause (2026-12-14)

The crash needs the program to exit **while the new thread is still being
JIT-compiled**. gdb (jank 8 threads, abort variant):

```
free(): invalid pointer
#6  clang::IncrementalParser::ParseOrWrapTopLevelDecl()
#8  clang::Interpreter::ParseAndExecute(llvm::StringRef, clang::Value*)
#9  jank::jit::processor::eval_string(...)
#10 jank::runtime::obj::deferred_cpp_function::realize() const
#11 jank::runtime::obj::deferred_cpp_function::call() const
#12 std::thread::_State_impl<... jank::runtime::future(...)::$_0>::_M_run()
```

while thread 1 (main) is already in `llvm::FoldingSetIteratorImpl::advance`
(LLVM teardown). Two threads use the clang interpreter at once; compare
the closed #994 "Guard against concurrent access to clang::Interpreter".

Evidence, 10 runs each, exit statuses all 0 unless noted:

| program | result |
|---|---|
| `repro.jank` (future blocks on a promise, body returns at once) | 7 of 8 runs 139 |
| `repro-parked-future.jank` (same, body sleeps 0/50/200/500/1500 ms before returning) | 0 of 50 crash |
| future delivered and derefed before exit | 0 of 10 crash |

So a thread that is already running and parked is safe at exit in these
runs; the window is the thread's first-call JIT compile. A workaround that
avoids it without skipping teardown: wait until the thread has started
running before returning (kmetia's `kmet.host.concurrent/spawn` now blocks
on a `started` promise: 0 of 30 crash, versus 23 of 30 before).

This points at the interpreter lock rather than only at the thread-local
destructor problem of #854, so it may be a separate bug worth its own
issue. Teardown should either join in-flight JIT work or take the same
lock the compile takes.

## Additional context

kmetia's `kmet.host.concurrent` adds `exit!` (which calls `_Exit`) and a `live-workers` count, so tests can wait for workers before returning. A runtime-level option would help: daemon semantics, or joining or cancelling futures before LLVM shutdown.

## jank health check / machine information

See [../README.md](../README.md#environment).
