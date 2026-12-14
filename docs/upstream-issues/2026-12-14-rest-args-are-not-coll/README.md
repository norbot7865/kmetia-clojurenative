# `(coll? x)` is false for `& rest` arguments, macro `&body` and `cons`

**Proposed title:** `coll?` returns false for seqs that are `seq?` (variadic rest args, `&body`, `cons`)

## Description

In Clojure every `ISeq` is an `IPersistentCollection`, so `(seq? x)` implies
`(coll? x)`. In jank, `& rest` arguments (including a macro's `&body`) are
`native_array_sequence` objects and `cons` cells are `cons`. Both answer
`(seq? x)` true and `(coll? x)` false. `persistent_vector_sequence`, lazy
sequences and lists answer true to both.

`coll?` calls `jank::runtime::is_collection`, which tests the
`behavior::collection_like` concept (`src/cpp/jank/runtime/core/seq.cpp`,
marked `TODO: Port visit_object: collection_like`). The two types above don't
satisfy it, though both are `sequential` and `seqable`.

Code that walks forms in a macro and tests `(coll? form)` before recursing
skips the whole body. Our case was a `rewrite-derefs` code walker in hikap: it
silently returned the body unchanged, so nothing was rewritten and no error
was raised. Library code that dispatches on `coll?` (walkers, printers,
`clojure.walk`-style helpers) hits this for any rest-args value.

## Reproduction steps

`repro.jank` (output in `actual.txt`):

```
$ jank run repro.jank
macro &body   seq? true coll? false
apply rest    [true false native_array_sequence]
fn & rest     [true false native_array_sequence]
seq of vector [true true persistent_vector_sequence]
map lazy      [true true lazy_sequence]
cons          [true false cons]
rest          [true true persistent_vector_sequence]
```

## Expected

`(coll? x)` is true wherever `(seq? x)` is, as in Clojure. At least the
`native_array_sequence` and `cons` types should be `collection_like`.

## Workaround

Test `(or (seq? x) (vector? x) (map? x) (set? x))` instead of `coll?`.

## Duplicate search

Searched clojurenative/clojurenative issues for `native_array_sequence coll?`,
`coll? macro &body` and `native_array_sequence collection_like` on
2026-12-14: no matches.
