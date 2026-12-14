# `(catch :default e ...)` binds `e` to `nil`

**Proposed title:** Catch-all binding is silently `nil`, even for `ex-info`; reject it or bind the thrown object

## Description

A catch-all with `:default` (added in #1009) accepts a binding symbol, but the symbol is always bound to `nil`. That holds even when the thrown value is a jank object such as `ex-info`. The analyzer models a catch-all as a C++ `catch(...)` with a `void` type, so it has no value. The book still says catch-all is unsupported (`book/src/cpp-interop/native-exceptions.md`: "jank doesn't yet support the equivalent of C++'s catch all ... but doesn't provide the value").

In ClojureScript, `(catch :default e ...)` is the standard way to catch anything and use the value, and cljc code copies this pattern. On jank the handler runs with `e = nil`. Code then fails later, far from the cause, or `(ex-message e)` silently returns `nil`. All upstream catch-all tests ignore the binding with `_`, so they don't cover this.

## Reproduction steps

`repro.jank`:

```clojure
(prn (try (throw (ex-info "boom" {:a 1}))
          (catch :default e
            [(type e) (ex-message e)])))
```

```
$ jank run repro.jank
─ runtime/uncaught-exception ───────────────────────────────────────────────────
error: An object of type `exception_info` was expected here, but a `nil` was provided instead.
...
#0  in jank::runtime::ex_message at .jank-wrapped
```

Exit status: 1. Full output: `actual.txt`. With `(type e)` alone the result is `"nil"`.

Expected output, matching ClojureScript semantics:

```
["exception_info" "boom"]
```

## Suggestion

Either:

1. Bind the value when there is one. Lower `(catch :default e body)` to a `catch(object_ref)` clause that binds `e`, a `catch(std::exception)` clause that wraps it, and a final `catch(...)` with `e = nil`, or
2. Report an analyzer error when the catch-all binding is not `_` and is used, and update the book.

Workaround (kmetia `srce` `ctx/attempt`): list `catch cpp/jank.runtime.object_ref e` and `catch cpp/std.exception e` before an unbound `catch :default _`.

## Related

- #1009 (catch-all implementation), #943 (throwing native values)
- [catch-all-with-finally](../2026-12-14-catch-all-with-finally/) (separate codegen bug in the same feature)

## jank health check / machine information

See [../README.md](../README.md#environment).
