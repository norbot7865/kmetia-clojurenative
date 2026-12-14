# `case` with a `nil` branch and a `nil` default throws for any other result

**Proposed title:** `case` result typed as `nil` when one branch and the default are literal `nil`; other branches throw at runtime

## Description

If a `case` has at least one literal `nil` branch and also a literal `nil` default, jank seems to infer the whole expression's type as `nil`. Any other branch that returns a non-nil value then fails at runtime with `An object of type nil was expected here`. A missing default, a second non-nil branch, or `(when false ...)` in place of the `nil` literal all avoid the bug.

The pattern is common in dispatch functions, for example `(case kind :a (lookup-a) :b nil nil)`. Code from Clojure therefore compiles but throws only when the non-nil branch is taken.

## Reproduction steps

`repro.jank`:

```clojure
(prn (case 1 1 [1] 2 nil nil))   ; Clojure: [1]
```

```
$ jank run repro.jank
─ runtime/uncaught-exception ───────────────────────────────────────────────────
error: An object of type `nil` was expected here, but a `persistent_vector` was provided instead.

Unable to read file: /build/source/compiler+runtime/src/jank/clojure/core.jank
```

Exit status: 1. Full output: `actual.txt`.

Expected output: `[1]`

Variants (same build):

| Form | Result |
|---|---|
| `(case 1 1 [1] 2 nil nil)` | throws: expected `nil`, got `persistent_vector` |
| `(case 1 1 :a 2 nil nil)` / `1 "s"` / `1 1` / `1 {:a 1}` | throws similarly (keyword, string, integer, map) |
| `(case 2 1 [1] 2 nil nil)` | `nil` (the nil branch works) |
| `(case 1 1 [1] 2 nil 2)` | `[1]` |
| `(case 1 1 [1] nil)` | `[1]` |
| `(case 1 1 [1] 2 nil 3 nil)` | `[1]` (a second nil branch avoids it) |
| `(case 1 1 [1] 2 (when false 1) nil)` | `[1]` |

The error also points to `core.jank` instead of the user's file.

## Related

- #1116 ("Improve `case` special form branch analysis for C++ interop") fixed #995, #1025 and #1187, which are other `case` branch-typing bugs. This report has a different trigger: two `nil` literals with a boxed object result.
- #1179 (a similar `if` branch-typing bug with closed-over locals, closed)
- #1212 (open; improves `case` error reporting)

## jank health check / machine information

See [../README.md](../README.md#environment). `origin/main` contains no later commits in the analyzer or codegen.
