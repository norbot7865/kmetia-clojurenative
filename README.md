# kmetia ClojureNative experiments

Run commands from this directory. The libraries are independent Git checkouts, not submodules. To reproduce the starting point in a fresh workspace:

```sh
git clone https://github.com/kmetia/kmet-agent.git
git -C kmet-agent checkout --detach 2720d56cb58dbe58f74c59a98047ce38dde73f69
for pair in srce:b3e78d4a70385d71237a517421345cc01ba09c27 host:60fe289c5a8323ad82bebd0581d713b4e56f0dcb loader:051a65af66a2657006730250417b78f55d9355ff sklop:83aa45fcdae75b2b6546878aaf2e2bbeb55a554c net:0add4ca3f8e245376167d0df3d18a086d3be062f; do
  repo=${pair%:*}
  git clone "https://github.com/kmetia/$repo.git" "$repo" && git -C "$repo" switch -c clojurenative "${pair#*:}"
done
bb baseline
```

These revisions match `kmet-agent/deps.edn`. Develop on the library branches, not in the agent pins. To publish changes add your own `fork` remote in the affected library. `bb baseline` uses the working trees (including local edits) and originally passed 70 srce tests / 270 assertions and 15 sklop tests / 55 assertions on Babashka 1.13.229.

## Native smoke test

Use `jank` on PATH or set `JANK` to the executable path. The tested Linux Nix build was `/nix/store/hm5i5irvlvxb81n32wfzn53k9n6hhgfh-jank-git/bin/jank`. Its compiler/runtime `src` tree matches `../clojurenative` revision `15a4be957ebe655fd2ef1b9cc1c8221798c94fdd`.

```sh
"${JANK:-jank}" check-health
bb smoke  # equivalent to jank --module-path smoke run-main kmetia.smoke
```

Expected: `ClojureNative smoke passed: :native`. This checks module discovery and reader selection, not kernel compatibility.

## Native regression tests

`bb native` runs the kernel suite, five host suites (deadlines, fs, edn_store, concurrent and process), the loader conformance, code-backend and fresh-load suites, the net JSON, local HTTP/TLS, SSE and JSON-RPC contracts, the mcp stdio transport against a real child process, the mcp client and streamable-HTTP/SSE transports against a loopback server, the host Base64 codec, the ai OpenAI SSE parse and provider contracts, and the native --print agent round trip, the reakt reaction/cursor contract, the hikap alias, engine, component runtime and lifecycle contracts, and the composition suite (26 suites in all). Each runs in its own process and repository directory, with a 120-second timeout. It needs the **ported** sibling branches, not the upstream starting points above. Tested local `clojurenative` commits: `srce` f9eabfc, `host` b6dc59f, `loader` 9457baf, `net` 7d92bbb, `ai` af1a70e, `mcp` 6eb5e38, `reakt` e65b2f9, `hikap` e32531c and `kmet-agent` (branch clojurenative), and `sklop` 87cff7c. These commits live in their respective repositories; fetching this workspace alone does not fetch them.

## Upstream issues

[docs/upstream-issues](docs/upstream-issues/README.md) contains ClojureNative bug reports and feature requests found during the port. They are drafts and have not been filed. Each has a reproduction and notes on duplicate searches.

See [the porting plan](porting-plan.md) and `bd ready -t task` for next steps.
