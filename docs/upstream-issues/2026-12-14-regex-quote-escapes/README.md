# `\Q...\E` quoting in regex literals silently does not match

**Proposed title:** Regex `\Q...\E` literal quoting is unsupported (ECMAScript grammar) and silently fails to match

## Description

`re_pattern` compiles with `std::regex_constants::ECMAScript`, which has no `\Q...\E` quoting. Java regex does. The pattern compiles without error but never matches, so code ported from Clojure quietly returns wrong results. Clojure code often builds patterns with `\Q...\E` or `java.util.regex.Pattern/quote`, and jank cannot resolve `Pattern/quote` either.

## Reproduction steps

`repro.jank`:

```clojure
(prn (re-matches #"\Qa.b\E" "a.b"))   ; Clojure: "a.b"
(prn (re-matches #"\Qa.b\E" "axb"))   ; Clojure: nil
```

```
$ jank run repro.jank
nil
nil
```

Exit status: 0. Full output: `actual.txt`.

Expected output:

```
"a.b"
nil
```

## Suggestion

Any of these would help:

1. Rewrite `\Q...\E` spans into escaped literals before calling `std::regex`.
2. Raise an error for unsupported Java-only syntax instead of compiling to a pattern that cannot match.
3. Document the grammar difference on the "Differences from Clojure" page.

kmetia's workaround escapes regex metacharacters:

```clojure
(clojure.string/replace s #"[\\^$.|?*+()\[\]{}]" #(str "\\" %))
```

## jank health check / machine information

See [../README.md](../README.md#environment).
