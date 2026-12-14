# Porting kmet-agent to ClojureNative

This project pins the [kmetia](https://github.com/kmetia) application and library ports to ClojureNative (jank). It contains the porting plans, cross-repository tests and upstream issue reproductions. The implementation lives in ten Git submodules on the `clojurenative` branches of [norbot7865's forks](https://github.com/norbot7865).

**Status:** the native agent demo runs a tool round trip against a local fixture. It is not yet a replacement for the production `kmet-agent` CLI. See the [application roadmap](porting-kmet-agent-plan.md), [platform plan](porting-plan.md) and [Qt backend notes](docs/native-ui-backend.md).

## Checkout

```sh
git clone --recurse-submodules https://github.com/norbot7865/kmetia-clojurenative.git
cd kmetia-clojurenative
```

For an existing clone, run `git submodule update --init --recursive` after checking out a new project revision. Use `git submodule status` to see the exact pins. Do not use `--remote` to reproduce a build: it follows branch tips instead of the recorded commits.

## Run the checks

Use Babashka 1.13.231 or later, Python 3, curl and a working `jank` on PATH (or set `JANK` to its executable path). The tested Linux Nix build's compiler/runtime `src` tree matches ClojureNative revision `15a4be957ebe655fd2ef1b9cc1c8221798c94fdd`.

```sh
bb smoke      # native module discovery and reader selection
bb baseline   # Babashka srce and sklop regression suites
bb native     # native regression suites, including the agent demo
```

`bb native` runs separate processes with a 120-second timeout per suite. It covers the kernel, host services, loader, networking, MCP transports, OpenAI streaming, native tools and print demo, reactive UI contracts and composition. `bb native-qt` is separate and requires Qt 6 Widgets and a sibling `../cljn-qt` checkout.

## Develop a port

Submodules start at detached commits. To work on one, switch to its `clojurenative` branch, review any differences from the pin, and commit and push to the fork before updating the parent project. For example:

```sh
git -C ai switch clojurenative
# Edit, test and commit inside ai, then:
git -C ai push origin clojurenative
git add ai
git commit -m 'Update native AI port'
```

Keep the upstream dependency pins in `kmet-agent/deps.edn` unchanged. The workspace tests use sibling source trees. The fork URLs and tracked branches are in [.gitmodules](.gitmodules).

[Upstream issue drafts](docs/upstream-issues/README.md) include reproductions and duplicate-search notes. They have not been filed.
