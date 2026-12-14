# Reloading a namespace after `remove-ns` fails with C++ symbol redefinition

**Proposed title:** `remove-ns` resets the per-namespace symbol counter, so recompiling the namespace emits the same `extern "C"` names and fails with "redefinition of 'ns$fn_1_0'"

## Description

JIT linkage names come from `context::unique_string`, which formats `prefix_N` with `++ns->symbol_counter` on the *current namespace object*. `remove-ns` drops that object. When the same namespace is created and compiled again, its new counter starts from zero and produces the same `extern "C"` symbol (for example `fix_plain$f_1_0`). The interpreter already holds that definition, so Clang rejects the module.

`(require 'lib :reload)` still works because it reuses the namespace object and its counter. Unload-then-load does not work. That is the usual `clojure.tools.namespace`-style refresh, and kmetia's loader requires it to clean up after a failed load (see the [require-failure-error-ref](../2026-12-14-require-failure-error-ref/) draft).

## Reproduction steps

`src/fix/plain.cljc`:

```clojure
(ns fix.plain)
(defn f [] 3)
```

`repro.jank`:

```clojure
(require 'fix.plain)
(prn :first ((resolve 'fix.plain/f)))

;; Unload: drop the namespace and forget the load, as clojure.tools.namespace does.
(remove-ns 'fix.plain)
(swap! @#'clojure.core/*loaded-libs* disj 'fix.plain)

(require 'fix.plain)
(prn :after-remove ((resolve 'fix.plain/f)))   ; Clojure: 3
```

```
$ jank --module-path src run repro.jank
In file included from <<< inputs >>>:1:
input_line_6:2:38: error: redefinition of 'fix_plain$f_1_0'
    2 | extern "C" jank::runtime::object_ref fix_plain$f_1_0(jank::runtime::object_ref const f) {
      |                                      ^
input_line_5:2:38: note: previous definition is here
error: Parsing failed.
─ codegen/internal-failure ─────────────────────────────────────────────────────
error: Unable to compile C++ source.
```

`:first 3` is printed before this error. The build is non-zero. Full output: `actual.txt`.

Expected output:

```
:first 3
:after-remove 3
```

The same collision happens with `(eval '(do (ns a.x) (defn f [] 2)))` after `(remove-ns 'a.x)`. In that case `eval` does not report the compile error, and the later call fails with `Invalid call to nil with 0 args`.

## Suggestion

Generate linkage names that stay unique for the process. For example, use a global counter, or keep a per-namespace-name counter that survives `remove-ns`.

## Related

- #1062 (vector constants collide across namespaces by hash, closed). That was another name-collision bug in generated code.
- #582 (ODR violation for `cpp/raw` functions during AOT, closed)

## jank health check / machine information

See [../README.md](../README.md#environment).
