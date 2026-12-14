# A `fn` containing a non-terminating `loop` fails to compile inside `let`

**Proposed title:** `'break' statement not in loop` when a `let`-bound `fn` contains a `loop` with no exit branch

## Description

A `fn` whose body is a `loop` that only `recur`s fails C++ compilation when the `fn` is bound in a `let`. The same `fn` compiles under top-level `def`. A loop with an exit branch compiles in both places. The error points into `clojure/core.jank`, not the user file.

Worker loops are usually unbounded and end with an exception or a thread exit, so idiomatic code hits this.

## Reproduction steps

`repro.jank`:

```clojure
(let [f (fn [] (loop [] (recur)))]
  (prn :compiled (fn? f)))
```

```
$ jank run repro.jank
In file included from <<< inputs >>>:1:
/build/source/compiler+runtime/src/jank/clojure/core.jank:3597:2: error: 'break' statement not in loop or switch statement
 3597 |  break; }
      |  ^
error: Parsing failed.
─ codegen/internal-failure ─────────────────────────────────────────────────────
error: Unable to compile C++ source.
```

Exit status: 1. Full output: `actual.txt`.

Expected output: `:compiled true`. The `fn` is never called.

Variants:

| Form | Result |
|---|---|
| `(def w (fn [] (loop [n 0] (vec (range 10)) (recur (inc n)))))` | compiles |
| `(let [f (fn [] (loop [n 0] (recur (inc n))))] ...)` | fails |
| `(let [f (fn [] (loop [n 0] (vec (range 10)) (recur (inc n))))] ...)` | fails |
| `(let [f (fn [] (loop [n 0] (if (< n 3) (recur (inc n)) n)))] (f))` | `3` |

The diagnostic location is also misleading. `core.jank:3597` is not the user form.

## jank health check / machine information

See [../README.md](../README.md#environment).
