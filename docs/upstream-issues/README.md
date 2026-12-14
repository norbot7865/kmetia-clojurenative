# Upstream issue drafts

These ClojureNative (jank) issue drafts come from porting kmetia. They have not been filed. Each directory contains:

- `README.md`: the issue body, following the upstream bug-report template
- `repro.jank`: the minimal reproduction
- `actual.txt`: the output and exit status from running the reproduction

Reproduce from inside a draft directory:

    jank run repro.jank; echo "exit status: $?"

## Environment

All drafts were verified on 2026-12-14 with this environment:

- jank `jank-0.1-alpha`, Release build. Binary version:
  `x86_64-unknown-linux-gnu-a7478056bbc15121eaa62667fdd8978b22b93f52b4ad7e78236b1d1250336947`
- Source: `clojurenative/clojurenative` `15a4be957ebe655fd2ef1b9cc1c8221798c94fdd`.
  `origin/main` (`ea349dd1b`, 2026-12-11) adds only two commits. Neither touches codegen or `core.jank`.
- Clang 23.1.0 (Nix wrapper)
- `Linux lima-default 6.19.10-300.fc44.x86_64 x86_64 GNU/Linux` (Fedora 44)
- `jank check-health`: all checks passed, including JIT and AOT

## Index and duplicate search

Searched on 2026-12-14 in the public tracker at `github.com/clojurenative/clojurenative`, with GitHub issue search across open and closed issues and PRs. `jank-lang/jank` redirects there. Searched these sibling sources: `kmet-agent/upstream-bugs.md` (lists Jolt issues only) and the documentation in `srce`, `host` and `sklop`. None of them mention these issues.

| Draft | Kind | Overlap found | Recommendation |
|---|---|---|---|
| [catch-all-with-finally](2026-12-14-catch-all-with-finally/) | codegen bug | #1009 (implemented catch-all), #345 (try/finally); no existing report | file |
| [catch-all-binding-is-nil](2026-12-14-catch-all-binding-is-nil/) | silent semantic bug | #1009, #943; the book still says catch-all is unsupported | file |
| [rest-args-are-not-coll](2026-12-14-rest-args-are-not-coll/) | silent semantic bug | none found (searched `native_array_sequence`, `coll?`) | file |
| [case-nil-branches-typed-nil](2026-12-14-case-nil-branches-typed-nil/) | codegen/type bug | related, closed: #1116 (#995, #1025, #1187), #1179; no existing report | file |
| [infinite-loop-in-let-bound-fn](2026-12-14-infinite-loop-in-let-bound-fn/) | codegen bug | none | file |
| [thread-alive-at-exit-segfault](2026-12-14-thread-alive-at-exit-segfault/) | runtime crash | related: open #854 (exit segfault, avoided with `cpp/exit`); closed #986 and #1141 (future crashes, different trigger) | comment on #854 or file and link to it |
| [remove-ns-reload-symbol-collision](2026-12-14-remove-ns-reload-symbol-collision/) | codegen bug | related, closed: #1062 and #582 (name collisions); no existing report | file |
| [require-failure-error-ref](2026-12-14-require-failure-error-ref/) | semantic bug | #139 and #616 (module system, closed); no existing report | file |
| [timed-deref-returns-nil](2026-12-14-timed-deref-returns-nil/) | missing feature, silent | none; #841 enabled `realized?` tests only | file |
| [flush-unported](2026-12-14-flush-unported/) | missing feature | maybe covered by #638 / #635 checklists (do not list `flush`) | comment on #638 |
| [regex-quote-escapes](2026-12-14-regex-quote-escapes/) | compatibility, silent | #452 (added regex support); no existing report | file |
| [clojure-edn-namespace](2026-12-14-clojure-edn-namespace/) | missing namespace | none (#139 is unrelated) | feature request |
| [json-integer-overflow](2026-12-14-json-integer-overflow/) | silent data loss | #818 and #1123; no existing report | file |
| [thrown-cpp-type-codegen](2026-12-14-thrown-cpp-type-codegen/) | codegen bug, macro-expansion path | #499 (`cpp/type` at invalid position, same class) | comment on #499 |

These issues need no draft:

- `rseq` throws `TODO: port rseq`. It is already listed as unchecked in #635.
- `instance?` is unsupported. It is already listed in #638.
- Only `#inst`, `#uuid` and `#cpp` reader tags are accepted, and `{:default ...}` is ignored. These are covered by the [clojure-edn-namespace](2026-12-14-clojure-edn-namespace/) draft.
- The Babashka `proc/pid` failure in `host` is local. `kmet-agent` requires Babashka 1.13.231 or newer, but the sandbox has 1.13.229. This is tracked as Beads issue `kmetia-hil`.
