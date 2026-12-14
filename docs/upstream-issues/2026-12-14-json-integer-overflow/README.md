# clojure.data.json silently wraps or rounds large integer literals

Run `jank run repro.jank` (tested with jank-0.1-alpha, Clang 23.1.0; workspace upstream checkout `15a4be9`). The first integer wraps to `-9223372036854775808`; the second is rounded to a double. See `actual.txt`.

Expected with Clojure data.json 2.5.2: both literals are exact integers (`9223372036854775808N` and `123456789012345678901234567890N`). Verified with Babashka and checked against the JVM data.json `read-integer` implementation: it falls back to `bigint` after `Long/valueOf` fails.

In `compiler+runtime/src/cpp/clojure/data/json_native.cpp`, the unsigned and signed integer branches both get an `i64` from nlohmann JSON, while larger literals have already been parsed as floating-point when `read` sees them. A bounds check would prevent the wrap but would not recover the larger literal; exact conversion needs access to the original integer token.

Duplicate check: searched the public upstream tracker for `"data.json"` and `json overflow` and checked sibling issue notes. Related changes: #818 (initial data.json support) and #1123 (nil handling); no matching report found.
