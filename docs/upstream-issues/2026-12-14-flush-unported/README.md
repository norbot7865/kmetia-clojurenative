# `flush` is unported, and its error message says `flesh`

**Proposed action:** Comment on #638 (missing functionality) or #635 (pending port). Neither checklist mentions `flush`. File a small issue only if maintainers prefer one.

## Description

`(flush)` always throws `TODO: port flesh`. The message has a typo, so searching for `flush` does not find it. Programs that print a prompt without a newline, or print before exiting through native code, cannot flush output through Clojure.

## Reproduction steps

`repro.jank`:

```clojure
(print "no newline")
(flush)
```

```
$ jank run repro.jank
no newline#error {
 :cause "TODO: port flesh"
 :data {}
 ...
```

Exit status: 1. Full output: `actual.txt`.

Expected: `no newline`, then exit status 0.

The stub is at `clojure/core.jank` line 5908 at `15a4be9`. A minimal implementation could flush the stream used by `print`.

## jank health check / machine information

See [../README.md](../README.md#environment).
