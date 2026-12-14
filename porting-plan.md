# ClojureNative support for kmet-agent

**`srce` is the clearest first repository to port, followed by `sklop`.** Together, they would give us a working native plugin kernel, dependency injection, service lifecycle, event dispatch and application composition system without having to solve protocols, records or JVM interoperability first.

I would approach this as a bottom-up port of the kmetia libraries, rather than trying to compile `kmet-agent` itself and addressing errors as they arise.

## 1. Investigation results

I inspected all 11 kmetia dependencies pinned in `kmet-agent/deps.edn`, including temporary checkouts of the repositories missing from this workspace. All inspected revisions match the pinned commits.

I also checked the actual ClojureNative implementation in `../clojurenative/` at commit `15a4be957`, rather than relying solely on its documentation. There are some important differences beyond the documented missing protocols and records.

### Portability ranking

| Priority | Repository | Source files¹ | Protocols | Records | Difficulty | Main obstacle |
|---|---|---:|---:|---:|---|---|
| 1 | [srce](https://github.com/kmetia/srce) | 4 | 0 | 0 | 🟢 Low | Exception handling, `IPending`, `rseq` |
| 2 | [sklop](https://github.com/kmetia/sklop) | 1 | 0 | 0 | 🟢 Low | Needs srce and two host functions |
| 3 | [host](https://github.com/kmetia/host) | 4 | 0 | 0 | 🟡 Medium | Threads, filesystem, processes, `IDeref` |
| 4 | [loader](https://github.com/kmetia/loader) | 3 | 1 | 1 | 🟡 Medium | Loader abstraction, JVM loading, filesystem |
| 5 | [reakt](https://github.com/kmetia/reakt) | 2 | 2 | 1 | 🟠 Medium–high | Reactive references, `reify`, weak references |
| 6 | [hikap](https://github.com/kmetia/hikap) | 3 | 1 | 1 | 🟠 Medium–high | Depends on reakt, custom dereferenceable objects |
| 7 | [net](https://github.com/kmetia/net) | 6 | 0 | 0 | 🟠 High | HTTP, JSON, crypto, Java streams |
| 8 | [ai](https://github.com/kmetia/ai) | 34 | 0 | 5 | 🔴 High | Network, Malli, authentication, provider integrations |
| 9 | [mcp](https://github.com/kmetia/mcp) | 5 | 0 | 0 | 🔴 High | core.async, transports, subprocesses |
| 10 | [tk](https://github.com/kmetia/tk) | 7 | 0 | 2 | 🔴 High | Tcl/Tk native integration, hikap |
| 11 | [tui](https://github.com/kmetia/tui) | 47 | 6 | 17 | 🔴 Very high | Protocol-heavy component model, JLine, interop |

¹ Counts of `.clj` and `.cljc` source files. Protocol and record counts are static source occurrences, including macro definitions, not expanded forms.

These are estimated porting difficulties, **not claims of successful native compilation**. The ClojureNative executable isn't installed or built in this sandbox.

### Dependency graph

```text
                       kmet-agent
                            │
          ┌─────────────────┼─────────────────┐
          │                 │                 │
       Kernel            Providers            UI
          │                 │                 │
        sklop           ai     mcp         tui    tk
         /  \             \   /              \   /
        /    \             net              hikap
      srce   host ◄─────────┘                 │
               │                            reakt
               │
           OS services

       loader ─── filesystem / runtime loading
```

There are three largely independent development tracks:

- **Kernel:** srce → sklop
- **Headless agent:** host → net → ai → mcp
- **Interactive UI:** reakt → hikap → tui / tk

This is encouraging: a headless ClojureNative agent does not need to wait for the UI libraries to become portable.

---

## 2. `srce` — ideal first port

Local repository: `srce/`

This is remarkably well positioned for ClojureNative.

The kernel already represents its abstractions through ordinary Clojure data structures rather than JVM classes:

- Maps
- Atoms
- Volatiles
- Keywords
- Functions
- Dynamic bindings
- Persistent collections

It has no runtime library dependencies declared in `srce/deps.edn`.

### Actual blockers

| Location | Current implementation | Proposed solution |
|---|---|---|
| `src/kmet/srce/ctx.clj:251` | `(instance? clojure.lang.IPending v)` | Native awaitable predicate |
| `src/kmet/srce/fiber.clj:299` | `(instance? Throwable value)` | Portable error representation |
| `ctx.clj`, `event.clj`, `fiber.clj` | Eight `catch Throwable` occurrences | Host-specific exception handling |
| `ctx.clj:327,345,357` | `rseq` | `reverse` |
| `fiber.clj:626,639` | `rseq` | `reverse` |
| All four source files | `.clj` extension | `.cljc` or generated `.jank` sources |

There are no `defprotocol`, `defrecord`, `deftype`, `reify`, Java imports or direct Java package dependencies other than the `IPending` reference.

### ClojureNative has an undocumented blocker: `rseq`

In the current checkout:

`../clojurenative/compiler+runtime/src/jank/clojure/core.jank:5081`

```clojure
(defn rseq
  ...
  (throw (ex-info "TODO: port rseq" {})))
```

Meanwhile, `reverse` is implemented:

```clojure
(defn reverse
  [coll]
  (reduce conj '() coll))
```

For the five uses in srce, which perform reverse-order iteration and disposal, replacing `rseq` with `reverse` should be straightforward.

This is also a reasonable upstream change. The difference in allocation is unlikely to matter for ordinary plugin lifecycle operations.

### Awaitable handling

The current implementation uses:

```clojure
(defn awaitable?
  [v]
  (instance? clojure.lang.IPending v))
```

ClojureNative already has native implementations of promises, futures, delays and lazy sequences. Its `realized?` implementation delegates to a C++ runtime operation:

```clojure
(defn realized?
  [x]
  (cpp/jank.runtime.is_realized x))
```

The runtime checks whether the underlying object satisfies the C++ `realizable` concept.

This gives us three options:

1. Provide a small native predicate using C++ interop.
2. Implement a portable wrapper around supported awaitable types.
3. Initially support synchronous plugin mounting only.

I would prefer option 1, potentially contributing a general `realizable?` predicate upstream to ClojureNative.

An interesting detail is that the building blocks already exist in:

```text
compiler+runtime/include/cpp/jank/runtime/obj/
├── delay.hpp
├── future.hpp
├── lazy_sequence.hpp
└── promise.hpp
```

This isn't a case where we need to implement concurrency primitives from scratch.

### Exception handling

ClojureNative supports catch-all forms:

```clojure
(try
  (do-something)
  (catch :default _
    ...))
```

It also supports typed C++ exception catches, including ClojureNative runtime objects:

```clojure
(catch cpp/jank.runtime.object_ref e
  ...)
```

The distinction matters because srce sometimes inspects the caught exception with `ex-data`, records it, or passes it into the fiber lifecycle.

I would introduce a small compatibility macro for those cases rather than mechanically replacing every `Throwable` with `:default`.

### Existing tests

I ran the existing kernel tests under Babashka as a baseline.

```text
Testing kmet.srce.test-kernel

Ran 70 tests containing 270 assertions.
0 failures, 0 errors.
```

That is an excellent starting point for building a portable regression suite.

**Recommendation: fork srce first, preserve its public API, and make its existing tests the acceptance criteria.**

---

## 3. `sklop` — almost portable already

Repository: [kmetia/sklop](https://github.com/kmetia/sklop)

There is only one implementation file:

```text
src/kmet/sklop/core.clj
```

Its responsibilities include:

- Composition layers
- Application profiles
- Bundles
- Row selection
- Patches
- Application mounting
- Dependency resolution
- Composition descriptions

There are no protocols, records, JVM exception handlers or Java imports in the implementation.

Its dependencies are particularly small:

```clojure
(:require [clojure.string :as str]
          [kmet.host.concurrent :as concurrent]
          [kmet.srce.core :as srce])
```

Crucially, it uses only **two functions** from `kmet.host.concurrent`:

```clojure
(concurrent/monotonic-ms)
(concurrent/await-all handles timeout-ms)
```

We do not need to port all of `host` before porting sklop.

### Proposed solution

Provide a native implementation of those two functions:

```text
host/
└── src/
    └── kmet/
        └── host/
            ├── concurrent.clj
            └── concurrent.jank
```

The `.jank` implementation can initially be minimal.

- `monotonic-ms` → `std::chrono::steady_clock`
- `await-all` → native promise waiting or deadline-aware polling

One complication: ClojureNative currently has an unfinished three-argument `deref` implementation.

In `clojure/core.jank:1096`:

```clojure
([ref timeout-ms timeout-val]
  ; TODO: Blocking.
  ...)
```

The actual body is empty apart from comments. Consequently, copying the existing `await-all` implementation would give incorrect timeout behavior.

This should be addressed explicitly rather than assuming ordinary Clojure semantics.

### Existing tests

I also ran sklop's core tests under Babashka:

```text
Testing kmet.sklop.test-core

Ran 15 tests containing 55 assertions.
0 failures, 0 errors.
```

Together, srce and sklop provide **85 tests with 325 assertions** as an initial portability target.

---

## 4. `host` — port it incrementally

Repository: [kmetia/host](https://github.com/kmetia/host)

This is the natural platform abstraction layer.

```text
src/kmet/host/
├── concurrent.clj
├── edn_store.clj
├── fs.clj
└── process.clj
```

Instead of porting `babashka.fs` and `babashka.process` in their entirety, I would implement only the abstractions kmet actually needs.

| Namespace | ClojureNative implementation |
|---|---|
| `kmet.host.concurrent` | Native promises, futures, C++ clocks and threads |
| `kmet.host.fs` | `std::filesystem` and native file operations |
| `kmet.host.edn-store` | Portable EDN logic with native storage |
| `kmet.host.process` | POSIX process API or a C++ subprocess library |

The concurrency namespace already contains useful self-contained abstractions:

```clojure
spawn
or-signal
queue
take!
put!
close!
bounded-queue
offer!
take-dropped!
after
monotonic-ms
deref-signal
await-all
```

Much of the queue logic is reusable.

The main difficult piece is `or-signal`, which uses:

```clojure
(reify clojure.lang.IDeref
  ...)
```

A ClojureNative-specific implementation could instead expose an explicit dereference function or use a native promise as its public handle.

**Recommendation:** implement `host` as a collection of platform backends, not as a blanket compatibility implementation for Babashka.

---

## 5. `loader` — good experimental protocol replacement

Repository: [kmetia/loader](https://github.com/kmetia/loader)

This is probably the best repository to experiment with replacing protocols and records after srce.

Its core contains:

```clojure
(defprotocol Loader
  ...)
```

and:

```clojure
(defrecord LoaderImpl [...]
  Loader
  ...)
```

There is a single central abstraction, making it more manageable than the UI libraries.

The initial goal should be to support:

- Resource registration
- Resource lookup
- Delegation
- Parent-child loader relationships
- Resource disposal
- In-memory resources
- Filesystem resources

JVM classloading does not need to be emulated.

ClojureNative has its own module-loading model, and a native backend should embrace that rather than simulate a Java classloader.

The repository already has a `.jolt` implementation file, which is an indication that host-specific implementations are an established pattern in the project.

---

## 6. `reakt` and `hikap` — valuable but more challenging

These are attractive if the eventual goal includes building native UIs.

### `reakt`

Repository: [kmetia/reakt](https://github.com/kmetia/reakt)

Only two source files:

```text
src/kmet/reakt/
├── core.clj
└── weak.clj
```

However, file count is misleading here.

The implementation uses:

```clojure
(defprotocol RXRef ...)
(defprotocol IWritableCursor ...)
(defrecord RxKey [uid])
```

As well as:

- Custom dereferenceable objects
- `reify`
- `clojure.lang.IRef`
- `clojure.lang.IAtom`
- `clojure.lang.IDeref`
- `java.lang.ref.WeakReference`
- `java.lang.ref.ReferenceQueue`

The difficult part isn't the `RxKey` record. It is the semantics of reactive references.

For example, ClojureNative cannot automatically make an ordinary map behave like a custom dereferenceable object just because we give it a `:deref` function.

A possible experimental API would be:

```clojure
(def rx
  {:kind ::reaction
   :value (atom nil)
   :compute compute-fn
   :dispose dispose-fn})

(defn read-rx [rx]
  @(:value rx))
```

Instead of:

```clojure
@rx
```

we would temporarily use:

```clojure
(read-rx rx)
```

Another approach would be to use actual native atoms as the observable public identity and maintain reactive state separately.

That could preserve `@rx` syntax but would require validating the dependency-tracking semantics.

#### Weak references

For an experimental port, I would start with explicit disposal and strong references.

That would permit functional testing without implementing weak-reference integration immediately.

It would not be production-equivalent: abandoned reactive objects could remain alive until explicitly disposed.

### `hikap`

Repository: [kmetia/hikap](https://github.com/kmetia/hikap)

Contains:

```text
src/kmet/hikap/
├── alias.clj
├── component.clj
└── core.clj
```

Its primary blockers are:

```clojure
(defprotocol DslRef ...)
(defrecord ComponentFn [...])
```

and its integration with reakt.

Interestingly, **`kmet.hikap.alias` is independently a very good portability candidate**. It is a small alias registry built largely around ordinary functions and an atom.

It could be used as a lightweight smoke test for macro and namespace portability even before the full hikap library is ported.

---

## 7. `net`, `ai` and `mcp`

These libraries demonstrate why simply searching for `defprotocol` and `defrecord` isn't sufficient.

### `net`

No protocols or records, but substantial host dependencies:

- Java networking
- Java IO
- Java crypto
- HTTP clients
- JSON codecs
- Process management
- Streaming
- Locking

A sensible native backend could use:

| Functionality | Candidate native implementation |
|---|---|
| HTTP / HTTPS | libcurl |
| JSON | nlohmann/json or another C++ JSON library |
| OAuth / JWT crypto | OpenSSL |
| SSE | Portable Clojure event parsing over native streams |
| JSON-RPC | Portable message handling with native transport |

`net` already has an `http.cljc`, making it a natural point to introduce native backend selection.

### `ai`

Five record declarations exist across model, provider and authentication abstractions.

Those are likely among the easier issues to solve using map constructors.

The bigger challenge is the dependency surface:

- Malli
- HTTP and streaming
- Provider authentication
- Model catalog loading
- JSON serialization
- Host-specific credentials and configuration

For a first native demonstration, I would implement a **single OpenAI-compatible provider**, with an explicitly configured endpoint and API key, rather than attempting to port every provider and discovery mechanism.

### `mcp`

Although there are no protocols or records, this depends directly on `clojure.core.async`.

That makes it expensive until an appropriate concurrency abstraction is available.

I would defer it until the native host and network layers are working.

---

# 8. Options for experimental ClojureNative support

There are several approaches, and I would combine them depending on the library.

## Option A — Fork repositories and use `.cljc` reader conditionals

**My preferred approach for portable libraries.**

ClojureNative's parser explicitly recognizes `:jank` and `:default` as reader conditional features.

Verified in:

```text
../clojurenative/compiler+runtime/src/cpp/jank/read/parse.cpp:1179
```

For example:

```clojure
(ns kmet.srce.compat)

(defn reverse-items [items]
  #?(:jank (reverse items)
     :default (rseq items)))
```

Or platform-specific dependencies:

```clojure
(ns kmet.host.concurrent
  (:require
    #?(:jank [kmet.host.native.clock :as clock]
       :default [kmet.host.jvm.clock :as clock])))
```

For an existing repository, rename:

```text
core.clj → core.cljc
```

Then introduce conditionals only where necessary.

### Advantages

- One codebase.
- Existing JVM and Babashka functionality can be preserved.
- Potentially upstreamable.
- Minimal divergence.
- Easy to compare host behavior.

### Disadvantages

- Too many conditionals can make source difficult to maintain.
- Existing Jolt tooling and repository guards may need adjustments for `.cljc`.
- Some interoperability differences are too large for inline conditionals.

**Best suited to:** srce, sklop, AI data processing, portable parts of hikap.

---

## Option B — Separate `.jank` implementation files

**My preferred approach for host-specific libraries.**

```text
src/kmet/host/
├── concurrent.clj
├── concurrent.jank
├── fs.clj
├── fs.jank
├── process.clj
└── process.jank
```

ClojureNative resolves `.jank` and `.cljc` modules, rather than ordinary JVM `.clj` implementation files.

This means we can provide a native backend under the same namespace without changing callers.

```clojure
(require '[kmet.host.concurrent :as concurrent])
```

The public interface remains the same.

For a more maintainable arrangement:

```text
src/kmet/host/
├── concurrent.cljc
├── concurrent/
│   ├── native.jank
│   └── jvm.clj
├── fs.cljc
└── fs/
    ├── native.jank
    └── jvm.clj
```

### Advantages

- No changes required to JVM implementation files.
- Full access to C++ interop.
- Easy to isolate platform-specific behavior.
- Suitable for backends that are fundamentally different.

### Disadvantages

- Risk of implementation drift.
- Requires shared contract tests.
- Some duplication.

**Best suited to:** host, loader, net, terminal backends, filesystem, Tk.

---

## Option C — Compatibility macros for records and protocols

We could introduce a small experimental library:

```text
kmetia/native-compat/
└── src/kmet/native/
    ├── record.cljc
    ├── protocol.cljc
    ├── exception.cljc
    └── concurrent.cljc
```

This should provide a deliberately limited compatibility layer, rather than promising full JVM semantics.

### Replacing simple records

Original:

```clojure
(defrecord RxKey [uid])
```

Portable equivalent:

```clojure
(defn ->RxKey [uid]
  {:kmet.native/type ::RxKey
   :uid uid})

(defn map->RxKey [m]
  (assoc m :kmet.native/type ::RxKey))
```

Much of the existing usage would remain unchanged:

```clojure
(->RxKey 123)
```

```clojure
(:uid key)
```

```clojure
(assoc key :uid 456)
```

A macro could generate both constructors.

Conceptually:

```clojure
#?(:jank
   (compat/defmaprecord RxKey [uid])

   :default
   (defrecord RxKey [uid]))
```

This is suitable for records primarily being used as named data containers.

It does **not** preserve:

- JVM class identity
- `instance?` semantics
- Record-specific equality
- Custom interface implementations
- Record printing and serialization
- All metadata behavior

Type tags also change observable map contents, so serialization-sensitive records need additional care.

### Replacing protocols with function tables

Original:

```clojure
(defprotocol Loader
  (locate [this request])
  (open-resource [this hit]))
```

Portable alternative:

```clojure
(defn locate [loader request]
  ((:locate loader) loader request))

(defn open-resource [loader hit]
  ((:open-resource loader) loader hit))
```

Construction:

```clojure
(defn make-loader [config]
  {:config config
   :locate locate-impl
   :open-resource open-impl})
```

Call sites remain familiar:

```clojure
(locate loader request)
```

Another option is a type-tagged multimethod or dispatch registry, particularly for cases where external namespaces extend behavior.

For kmetia projects, this approach fits the existing design philosophy quite well. `srce` already uses explicit maps of data and functions to represent abstract services.

### Where this approach works

| Feature | Compatibility potential |
|---|---|
| Record used as a data container | Excellent |
| Generated record constructors | Excellent |
| Protocol with explicit method calls | Good |
| Single implementation protocol | Excellent |
| `satisfies?` | Approximable |
| `extend-type` | Possible with a dispatch registry |
| `reify` for ordinary methods | Possible |
| `reify IDeref` | Requires runtime integration or API changes |
| Custom `IFn` implementation | Requires runtime integration or API changes |
| Custom collection types | Poor |

I would not attempt to build a fully general protocol system using macros at this stage.

---

## Option D — Generated ClojureNative source overlay

This is probably the fastest way to experiment **without modifying upstream repositories**.

Create a separate project:

```text
kmetia/
├── kmet-agent/
├── srce/
├── sklop/
├── host/
└── kmet-native/
    ├── bb.edn
    ├── scripts/
    │   └── generate.clj
    ├── src/
    │   └── kmet/native/
    ├── generated/
    │   └── kmet/
    │       ├── srce/
    │       └── sklop/
    └── test/
```

A Babashka build script reads the original source forms and generates `.jank` files.

Example transformations:

| Original form | Generated form |
|---|---|
| `rseq` | `reverse` |
| `defrecord` | `compat/defmaprecord` |
| `defprotocol` | `compat/defmapprotocol` |
| `instance? clojure.lang.IPending` | `compat/awaitable?` |
| JVM exception catches | Native exception-handling adapters |
| JVM-only requires | Alternative backend namespaces |

For syntax-aware transformations, I would use `rewrite-clj` or another form-aware source transformer running under Babashka, rather than regular-expression replacements.

### Advantages

- Upstream repositories remain untouched.
- Easy to regenerate against new upstream commits.
- Excellent for identifying recurring incompatibilities.
- Can double as a portability analysis tool.

### Disadvantages

- Debugging generated code is more difficult.
- Macros, quoting, metadata and namespace resolution complicate transformations.
- Automatically rewriting semantics is risky.
- Can become a maintenance burden if used as the permanent solution.

**I would use this as a research tool**, then migrate successful changes into proper `.cljc` forks.

---

## Option E — Contribute missing functionality to ClojureNative

We also have the advantage that the compiler/runtime is checked out locally.

Some gaps are general Clojure functionality rather than project-specific requirements.

### High-value upstream improvements

| Feature | Value for kmetia | Scope |
|---|---|---|
| `rseq` | srce and other collection-heavy libraries | Small relative to protocols |
| Three-argument `deref` | host, sklop, asynchronous workflows | Medium |
| `future?` | Concurrency abstractions | Small–medium |
| `future-done?` | Concurrency abstractions | Small–medium |
| Realizable/awaitable predicate | srce, host | Small–medium |
| `with-open` | Filesystem and resource usage | Medium |
| `requiring-resolve` | Dynamic plugin loading | Medium |
| Native custom dereferenceable objects | reakt and host | Larger |
| Protocols and records | Entire ecosystem | Major |

Many of these functions already have declarations in `clojure/core.jank`, but their bodies are currently stubs.

For example:

```clojure
(defn future?
  ...
  (throw (ex-info "TODO: port future?" {})))
```

This means source-level API presence alone is insufficient to establish compatibility.

I particularly like the idea of using the individual kmetia repositories as **real-world acceptance tests for ClojureNative improvements**.

---

# 9. Recommended development roadmap

## Phase 1 — Native plugin kernel

```text
srce
```

Tasks:

- [ ] Establish a working ClojureNative build.
- [ ] Convert the four implementation files to `.cljc`.
- [ ] Replace the five `rseq` usages.
- [ ] Introduce portable exception handling.
- [ ] Implement native awaitable detection.
- [ ] Port kernel tests incrementally.
- [ ] Verify synchronous mounting.
- [ ] Verify dependency injection.
- [ ] Verify service activation and removal.
- [ ] Verify event dispatch.
- [ ] Verify reverse-order disposal.
- [ ] Verify asynchronous mounting.

**Milestone:** a standalone native plugin kernel.

## Phase 2 — Native composition engine

```text
srce
host.concurrent (minimal)
sklop
```

Tasks:

- [ ] Native monotonic clock.
- [ ] Deadline-aware waiting.
- [ ] Port sklop.
- [ ] Validate application composition.
- [ ] Validate startup and teardown.

**Milestone:** declarative composition and mounting of native applications.

## Phase 3 — Native platform services

```text
host
loader
```

Tasks:

- [ ] Filesystem backend.
- [ ] EDN persistence.
- [ ] Process execution.
- [ ] Queue and notification abstractions.
- [ ] Resource loader using map-based dispatch.
- [ ] Native module-loading experiments.

**Milestone:** a general-purpose native application framework.

## Phase 4 — Headless AI agent

```text
net
ai
kmet-agent (selected namespaces)
```

Tasks:

- [ ] Native JSON support.
- [ ] Native HTTPS backend.
- [ ] SSE parsing.
- [ ] Single provider integration.
- [ ] Tool execution.
- [ ] Basic non-interactive agent loop.

**Milestone:** something resembling:

```bash
kmet-native --print "Explain this repository"
```

Without a TUI, reactive UI framework, MCP client or embedded extension interpreter.

## Phase 5 — Reactive UI

```text
reakt
hikap
```

Then choose between:

```text
             hikap
               │
       ┌───────┼────────┐
       │       │        │
      tui      tk       Qt
```

Given the existing `../cljn-qt/` project in this workspace, an alternative worth considering is **a new native Qt backend for hikap**, instead of initially porting the existing JVM-oriented TUI or Tk implementations.

That could give us a genuinely native graphical application while reusing the portable kernel and reactive architecture.

---

# 10. My recommendation

I would establish the following policy for this workspace:

| Situation | Approach |
|---|---|
| Pure Clojure code | Rename to `.cljc` |
| Small platform differences | `#?(:jank ... :default ...)` |
| Missing core function with simple equivalent | Portable implementation |
| Missing general runtime functionality | Consider contributing upstream |
| Significant JVM interop | Separate `.jank` backend |
| Data-only records | Generated map constructors |
| Simple protocols | Function tables or explicit dispatch |
| Complex custom object semantics | Native implementation or defer |
| Large unmodified upstream library | Generated experimental overlay |

And I would start with this dependency order:

```text
1. srce
2. host.concurrent (minimal subset)
3. sklop
4. host
5. loader
```

Only after those are working would I choose between the AI/network track and the reactive UI track.

**The most important finding is that we do not need protocols or records to start.** The entire plugin kernel and composition architecture can plausibly be brought to ClojureNative with relatively small, localized changes.

That makes `srce` an unusually good first real-world library for demonstrating ClojureNative's current capabilities and identifying specific runtime gaps worth fixing upstream.

No tracked repository files were modified during this investigation.