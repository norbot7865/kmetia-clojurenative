# `(is (thrown? cpp/…))` fails codegen

## Summary

`clojure.test`'s `thrown?` assert-expr with a C++ exception type fails at
codegen with `codegen/internal-failure: A cpp_type expression was found
during codegen, but that should not be possible` — even though the same
type in a hand-written `try`/`catch` compiles and works.

## Repro

```sh
jank --module-path <src> run repro.jank   # any module path; no deps
```

`manual-catch-works` compiles and passes; `thrown-with-cpp-type` never
runs — the whole file fails analysis/codegen.

## Expected

`thrown?` expands to a `try`/`catch` around the body; a `catch` clause
naming `cpp/jank.runtime.object_ref` is legal jank, so the expansion
should compile the same way.

## Actual

```
error: A cpp_type expression was found during codegen, but that should not be possible.
```

## Environment

jank 0.1-alpha (Nix `jank-git`, Clang 23.1.0), revision matching
`clojurenative/compiler+runtime` 15a4be957.

## Duplicate search

`repo:clojurenative/clojurenative codegen cpp_type` finds #499
(`cpp/type at invalid position`, "cpp_type has no codegen"), which is the
same underlying class — a `cpp_type` expression reaching an invalid
position. This draft's manifestation is distinct: the type is in a legal
`catch` position but arrives there through `assert-expr`'s macro
expansion, and the failure is a compile-time internal error rather than
the runtime message #499 shows. Likely the same fix; filing as a comment
candidate on #499 rather than a separate issue unless the expansion path
turns out to need its own handling.
