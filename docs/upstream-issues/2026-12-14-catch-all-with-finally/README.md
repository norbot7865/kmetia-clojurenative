# `try` with `(catch :default ...)` and `finally` fails C++ compilation

**Proposed title:** `try` combining `(catch :default ...)` with `finally` emits `catch(...)` before other handlers

## Description

When a `try` has both a catch-all `(catch :default _ ...)` and a `finally`, generated C++ fails to parse. Clang reports `catch-all handler must come last`. The generated code puts `catch(...)` ahead of a handler that the `finally` lowering adds. Without `finally` it compiles, as does a typed catch with `finally`. Upstream tests under `test/jank/form/try/catch-all/` do not cover `finally`. Related: #1009 (catch-all implementation) and #345 (try/finally codegen).

## Reproduction steps

`repro.jank`:

```clojure
(defn run [f]
  (try (f)
       (catch :default _ :caught)
       (finally (println "finally"))))
(prn (run #(throw (ex-info "boom" {}))))
```

```
$ jank run repro.jank
In file included from <<< inputs >>>:1:
repro.jank:2:1: error: catch-all handler must come last
    2 | catch(...) {
      | ^
error: Parsing failed.
─ codegen/internal-failure ─────────────────────────────────────────────────────
error: Unable to compile C++ source.
```

Exit status: 1. Full output: `actual.txt`.

Expected output, matching Clojure JVM:

```
finally
:caught
```

Variants:

| Form | Result |
|---|---|
| `(try (throw ...) (catch :default _ :caught) (finally nil))` | fails, as above |
| `(try :ok (catch cpp/jank.runtime.object_ref _ :c) (finally nil))` | `:ok` |
| `(try (throw ...) (catch cpp/jank.runtime.object_ref _ :typed) (catch :default _ :all))` | `:typed` |

Workaround: nest the forms as `(try (try body (catch :default _ ...)) (finally ...))`.

## jank health check / machine information

See [../README.md](../README.md#environment). All checks passed.

## Additional context

Found while porting `kmet.host.concurrent/spawn` to jank.
