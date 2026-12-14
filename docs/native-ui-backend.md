# First native UI backend: Qt through cljn-qt

Decision (2026-12-14, kmetia-rfa.5): the first native hikap backend is **Qt
Widgets via `../cljn-qt`**. The Tk backend is **not ported for now**; the TUI
stays a later, separate option.

## Options compared

| | TUI (JLine replacement) | Tcl/Tk interop | Qt via cljn-qt |
|---|---|---|---|
| Starting point | 54 files / ~19.9k lines under `kmet.ui.tui`, JVM terminal layer (JLine) | `kmet.tk.*` package not in this workspace; `tcl.md` lists open gaps | cljn-qt exists, tested, ~5.8k lines |
| Native dependencies | a terminal layer written from scratch: raw mode, resize, key decoding, width tables | Tcl/Tk 9.1 libraries and a C binding; **no tclsh/wish/Tk headers on this host** | Qt 6.11.2 present (`pkg-config Qt6Widgets`), C++ toolchain |
| Object model | components are records/protocols (9 sites) plus the IComponent protocol: needs map-handle rewrite throughout | Tcl command strings, widget paths, variable traces | integer handles, kebab-case props, keyword signals: already data |
| Declarative layer | hikap renders lines of text | hikap tags map to widgets (the JVM backend does this) | `cljn-qt.ui` has its own `[:Class props & children]` mount/reconcile (keys, `:on`) |
| Headless testing | fake tty | needs Tk + a display or Xvfb | `QT_QPA_PLATFORM=offscreen`, runs here now |
| Interaction scenario | simulated keys | `event generate` | `t/click!` and `qt/set!`/`qt/get` |
| Risk | largest port surface; no native terminal library chosen | most new unknowns (no Tk here) | Qt-in-jank crash classes (GUI thread, `catch :default`), documented in cljn-qt gotchas |

## Evidence

- `cljn-qt/target/smoke-test` ran offscreen: `{:pass 98, :fail 0}`.
- Reakt drives a real widget natively (`smoke/qt_reakt_probe.jank`): a
  `derive` over an atom, a `watch-ref` writing `qt/set! label :text`, a
  button `:clicked` handler doing `swap!`. Before `Count: 0`, after one
  change and `r/flush!` `Count: 1`, exit 0. Reakt and hikap load with the
  `src:` module paths alongside cljn-qt.
- Building needs a patched copy of the Nix jank for the system Qt
  (`cljn-qt/build.sh` does this; its cached `target/jank-sys` was stale, so
  the probe used `/tmp/jank-sys` built the same way).

## Shape of the backend

Two layers, in this order, so the first needs nothing new from hikap:

1. **Reakt over cljn-qt directly** (works today): reactions and cursors
   own state, `watch-ref` pushes changes into `qt/set!`, signals call
   `swap!`. Optionally `cljn-qt.ui/mount!` with `:watch` atoms.
2. **A hikap backend** (`kmet.hikap.qt`, `:name :qt`): the closed tag table
   maps `:QLabel`, `:QPushButton`, `:QWidget`... to `:ctor`/`:apply`/`:lens`;
   hikap's keyed diff then reconciles widgets. Requirements found in the
   port: a Qt component must be a **map** (`{:qt/id 12}`, stamped by hikap
   with `:dsl/meta`), because hikap stores per-instance facts on it, and the
   backend must supply `:component?`. `:dispose!` calls `qt/destroy!`
   (`deleteLater`), `:render-items` is a no-op (widgets paint themselves),
   `:bind-context` can bind the GUI thread. `:apply` patches props with
   `qt/set!` so state (text, focus) survives. All widget calls must run on
   the GUI thread (`qt/gui`).

Implemented as `hikap/src/kmet/hikap/qt.jank` (kmetia-rfa.6): it reuses
cljn-qt's `create!`/`update-props!` and hikap's diff, so there is one
reconciler per tree. Test: `bb native-qt` (offscreen; not in `bb native`).

Original open question for layer 2: cljn-qt already has a reconciler
(`ui/mount!`). The hikap backend either delegates to it (fewer lines, two
reconcilers) or implements `:lens` and `:apply` itself (one engine, shared
refs/with-let/track semantics). The demo (kmetia-rfa.6) decides.

## Minimal interaction scenario (acceptance for the demo)

Counter with a list, headless:
1. mount `[:QWidget {:layout :vbox} [:QLabel] [:QPushButton] [:QListWidget]]`
2. click the button three times -> label says `Count: 3`, list has 3 items
3. toggle a branch that removes the list: its widget is destroyed, its ref
   clears, no handler fires after
4. unmount: zero reakt watches, zero live reactions, no widget handles left
Run with `QT_QPA_PLATFORM=offscreen`; assert on `qt/get`, `t/click!`, and
`live-reaction-count`.

## Tk and TUI

Tk: deferred. It adds a second C binding and a toolkit not installed here
for no capability Qt lacks; revisit if a Tk-only deployment appears.
TUI: still the right target for `kmet-agent`'s terminal UI, but a separate
phase: it needs a native terminal layer and a rewrite of ~20k lines off
records and protocols. Not on the critical path for the first backend.
