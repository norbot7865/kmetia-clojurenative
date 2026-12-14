# A failing `require` throws `jank::error_ref`, skips cleanup and poisons retries

**Proposed title:** A load error in `require` escapes `load-lib`'s cleanup as `jank::error_ref`; the half-loaded namespace stays in `*loaded-libs*`, so a retry is a no-op

## Description

When a namespace throws while it loads, `require` throws a `jank::error_ref` (`jtl::ref<error::base>`) instead of the original `ex-info`. The same type is thrown when the module is missing or has a syntax error. `clojure.core/load` calls `.expect_ok` on `load_module`'s result. The failed `ex-info` is pretty-printed into the error message, so its data is lost.

This has two consequences:

1. **`load-lib`'s cleanup never runs.** It is `(catch cpp/jank.runtime.object_ref e (when undefined-on-entry? (remove-ns lib)) (throw e))`, but an `error_ref` is not an `object_ref`. The half-created namespace stays. The `ns` form had already added it to `*loaded-libs*`, the same way JVM Clojure does.
2. **Retrying is silently a no-op.** The lib is in `*loaded-libs*`, so a later `(require 'lib)` skips loading. Callers get a namespace without the definitions after the failure point, and nothing reports an error. JVM Clojure removes the namespace in `load-lib`'s `catch`, and the retry loads it again.

User code can catch the failure only with `(catch :default _ ...)`, which has no binding (see the [catch-all-binding-is-nil](../2026-12-14-catch-all-binding-is-nil/) draft), or with `(catch cpp/jank.error_ref e ...)`, which has no Clojure-level accessors. A `jank::error_ref` catch requires `#include <jank/error.hpp>`.

## Reproduction steps

`src/fix/boom.cljc`:

```clojure
(ns fix.boom)
(def partial-def :defined-before-failure)
(when-not @@(resolve 'user/allow) (throw (ex-info "boom at load" {})))
(def ready :yes)
```

`repro.jank`:

```clojure
(def allow (atom false))

(prn :catch-object-ref
     (try (require 'fix.boom) :loaded
          (catch cpp/jank.runtime.object_ref e [:caught (ex-message e)])
          (catch :default _ :only-catch-all-matched)))
(in-ns 'user)
(prn :left-behind (some? (find-ns 'fix.boom)) (contains? (loaded-libs) 'fix.boom))

;; The cause is fixed; a plain retry should now load the namespace.
(reset! allow true)
(require 'fix.boom)
(prn :after-retry (resolve 'fix.boom/ready))
```

```
$ jank --module-path src run repro.jank
:catch-object-ref :only-catch-all-matched
:left-behind true true
:after-retry nil
```

Exit status: 0. Full output: `actual.txt`.

Expected output, matching JVM Clojure `load-lib`:

```
:catch-object-ref [:caught "boom at load"]
:left-behind false false
:after-retry #'fix.boom/ready
```

(`(in-ns 'user)` is needed because the failed load also leaves `*ns*` bound to `fix.boom`.)

## Suggestion

- Rethrow the original object when a load fails, and wrap other `error_ref` values in `ex-info` (for example with `:jank/error-kind`) so `catch object_ref` handles them.
- Alternatively, make `load-lib`'s cleanup catch every exception type and rethrow.
- Restore `*ns*` after a failed load.

## Related

- #139 (module system robustness, closed), #616 (module-loader tests, closed). Neither covers failure cleanup.
- kmetia's loader conformance case 15 ("a failed load leaves nothing and retries") requires this behavior for a native code backend.

## jank health check / machine information

See [../README.md](../README.md#environment).
