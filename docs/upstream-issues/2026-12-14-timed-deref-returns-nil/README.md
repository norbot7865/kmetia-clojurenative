# Three-argument `deref` silently returns `nil`

**Proposed title:** `(deref ref timeout-ms timeout-val)` is an empty stub that returns `nil`

## Description

The timed arity of `deref` in `clojure/core.jank` (line 1096 at `15a4be9`, unchanged on `main`) has only commented-out code, so it returns `nil` immediately. It does not wait or return `timeout-val`, and it does not fail as other unported functions do with `TODO: port ...`. Code that relies on a bounded wait therefore misreads an undelivered promise as delivered `nil`.

## Reproduction steps

`repro.jank`:

```clojure
(prn (deref (promise) 10 :timeout))   ; Clojure: :timeout
(prn (deref (delay :v) 10 :timeout))  ; Clojure: :v
```

```
$ jank run repro.jank
nil
nil
```

Exit status: 0. Full output: `actual.txt`.

Expected output:

```
:timeout
:v
```

## Suggestion

`obj::promise` already has a mutex and `condition_variable_any`, so `promise` can use `sync.wait_for(...)` with the same predicate as `deref()`. `future` can use a timed wait on its state. Clojure's timed `deref` also accepts other `IBlockingDeref` values. As an interim step, throw `TODO: port timed deref` instead of returning `nil`.

kmetia uses this C++ interop workaround for promises:

```cpp
auto const p{ expect_object<obj::promise>(o) };
auto locked{ p->state.wlock() };
p->sync.wait_for(locked.as_lock(), std::chrono::milliseconds(ms),
                 [&] { return locked->status == obj::promise_status::ready; });
```

## jank health check / machine information

See [../README.md](../README.md#environment).
