# Feature request: provide `clojure.edn`

**Template:** feature request

## Is your feature request related to a problem?

`clojure.edn` is unavailable, so portable `.cljc` code that reads configuration or state cannot load:

```clojure
(require '[clojure.edn :as edn])
(prn (edn/read-string "{:a 1}"))
```

```
$ jank run repro.jank
─ runtime/module-not-found ─────────────────────────────────────────────────────
error: The module `clojure.edn` could not be found.
```

Exit status: 1. Full output: `actual.txt`.

`clojure.core/read-string` can replace it with `*read-eval*` disabled, and reader conditionals are disabled by default. However:

- Reader options other than `:read-cond` and `:features` are ignored. EDN options such as `:default`, `:readers` and `:eof` are unavailable.
- Only `#inst`, `#uuid` and `#cpp` tags are accepted. Other tags are parse errors, even with `{:default tagged-literal}`.
- `#cpp` is accepted, but it is not EDN.

```clojure
(read-string {:default tagged-literal} "#my/tag 1") ; parse error, not a tagged literal
```

## Describe the solution you'd like

Add a `clojure.edn` namespace with `read-string` (and `read` once readers exist). It should:

- Never evaluate and accept only EDN syntax (no `#cpp`, no syntax quote).
- Support `:readers`, `:default` and `:eof`, as Clojure does.

## Describe alternatives you've considered

kmetia binds `*read-eval*` false around `read-string` under `#?(:jank ...)`. It treats unknown tags as malformed input, so the `:edn-opts {:default ...}` used by some kmet configuration readers does not work.

## Overlap

The search found no existing issue. #139 (module system) is unrelated.
