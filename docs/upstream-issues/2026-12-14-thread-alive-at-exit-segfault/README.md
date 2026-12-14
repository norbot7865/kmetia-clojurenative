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

## Additional context

kmetia's `kmet.host.concurrent` adds `exit!` (which calls `_Exit`) and a `live-workers` count, so tests can wait for workers before returning. A runtime-level option would help: daemon semantics, or joining or cancelling futures before LLVM shutdown.

## jank health check / machine information

See [../README.md](../README.md#environment).
