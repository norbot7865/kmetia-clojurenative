# ClojureNative port review: getting `kmet-agent` running

**The foundation is substantially ported, but the application itself is not.** We have demonstrated that ClojureNative can support the architecture. The next phase should concentrate on bringing up `kmet-agent` itself rather than independently porting more libraries.

I would target a usable, single-provider, headless coding agent first, followed by a Qt desktop interface. I would continue to defer Tk.

## 1. Where we actually are

I inspected the current sibling checkouts and tested both entry points with `/tmp/jk/jank`.

| Entry point | Result |
|---|---|
| `kmet.app.core` — actual application | ❌ `runtime/module-not-found` |
| `native_print.jank` — demonstration | ✅ `The command output was: native-round-trip` |
| Native dependency regression gate | ✅ 26 suites passed in the last full run |
| Native Qt backend | ✅ Previously demonstrated offscreen |

The distinction is important. The native demonstration proves the following path works:

```text
Hardcoded prompt
    ↓
Local fixture provider
    ↓
HTTP + SSE streaming
    ↓
Tool call
    ↓
Native tool execution
    ↓
Tool result
    ↓
Second model request
    ↓
Final answer
```

It does **not** yet provide a general-purpose agent loop, real provider configuration, user prompts, persistent sessions or an interactive application.

### Repository-level assessment

| Repository | Native status | Remaining work relevant to the agent |
|---|---|---|
| `srce` | 🟢 Ported | Integrate the application plugins |
| `sklop` | 🟢 Ported | Compose a native application profile |
| `host` | 🟢 Substantial | Fill filesystem and process API gaps as encountered |
| `loader` | 🟢 Substantial | Integrate native extension discovery and loading |
| `net` | 🟢 Core ported | Authentication-related services, additional HTTP behavior |
| `mcp` | 🟢 Substantial | OAuth and application-level integration |
| `ai` | 🟡 Partial | Provider API, model resolution, messages, authentication, usage |
| `reakt` | 🟢 Ported | Explicit reaction lifetime management |
| `hikap` | 🟢 Ported | Expand Qt widgets and application components |
| `kmet-agent` | 🔴 Demonstration only | Application runtime, loop, tools, configuration, sessions, CLI and UI |

The largest remaining dependency is **`ai`**, and the largest remaining body of work is **`kmet-agent/modules/app`**.

## 2. How much application code remains?

I counted the source files in each checkout:

| Repository | `.clj` | `.cljc` | `.jank` |
|---|---:|---:|---:|
| srce | 0 | 4 | 0 |
| sklop | 0 | 1 | 0 |
| host | 4 | 1 | 4 |
| loader | 1 | 2 | 2 |
| net | 5 | 2 | 4 |
| ai | 34 | 0 | 1 |
| mcp | 1 | 4 | 0 |
| reakt | 2 | 0 | 1 |
| hikap | 2 | 1 | 3 |
| **kmet-agent/modules/app** | **190** | **5** | **2** |

These are source-file counts, not compatibility percentages. Some `.clj` files have matching native implementations, and some `.cljc` files may still depend on unavailable libraries.

The two native application files are:

```text
kmet-agent/modules/app/src/kmet/app/
├── native_print.jank
└── native_tools/
    └── core.jank
```

Almost the entire production application remains on its original host.

### The dependency graph is the real problem

I also approximated the transitive namespace dependencies by statically following `:require` declarations.

| Starting namespace | Reachable kmet namespaces | Application namespaces | AI namespaces |
|---|---:|---:|---:|
| `kmet.app.core` | 78 | 44 | 16 |
| `kmet.app.modes.print` | 106 | 56 | 30 |
| `kmet.app.loop` | 119 | 69 | 30 |
| `kmet.app.loop.driver` | 139 | 89 | 30 |
| `kmet.app.loop.state` | 55 | 29 | 13 |
| `kmet.app.loop.message` | 3 | 2 | 1 |

These are approximate static counts, not runtime requirements. Dynamic loading and conditional dependencies may change the actual numbers.

Nevertheless, they explain why simply renaming `core.clj` to `core.cljc` will not get us particularly far.

Even the existing headless print mode depends on configuration, packages, sessions, invocation, events, front-end abstractions and a substantial part of the AI library.

**We need to reduce the dependency graph before porting it.**

---

## 3. What the existing demonstration is missing

The current `native_print.jank` is useful as a regression test but should not become the production implementation.

| Capability | Demonstration | Real agent requirement |
|---|---|---|
| Prompt | Hardcoded `"run it"` | Command-line arguments and stdin |
| Provider | Python fixture | Configurable OpenAI-compatible endpoint |
| Authentication | Hardcoded test key | Environment and configuration |
| Model | Hardcoded test model | User-selectable model |
| Agent loop | Exactly two model requests | Continue until completion or limit |
| Tool calls | Executes first call | Multiple calls and successive turns |
| Tool schemas | Empty parameter schemas | Actual JSON Schema declarations |
| Permissions | `allow-all` | Configurable, fail-safe permission policy |
| Tools | Echo and minimal Bash | Read, write, edit, search, Bash |
| History | Temporary vector | Conversation and session services |
| Configuration | None | Project and user settings |
| Cancellation | Limited | Propagated cancellation and deadlines |
| Composition | Direct plugin mounting | Application profiles through sklop |
| Output | Final text | Streaming, final text and eventually JSON |
| Extensions | None | Native-compatible extension loader |

In particular, **the current demonstration must not simply be pointed at a real provider**. It mounts an unrestricted Bash tool with an `allow-all` policy, and it advertises incomplete tool schemas.

That needs to change before using it as a coding agent.

---

# 4. Recommended architecture

I would preserve the existing `kmet-agent` architecture, but introduce a deliberately small native composition profile.

```text
                kmet-agent
                     │
          Native application entry
                     │
           CLI / invocation parsing
                     │
              sklop composition
                     │
                 srce root
                     │
       ┌─────────────┼──────────────┐
       │             │              │
    Services       Agent          Modes
       │             │              │
       │         Shared loop        ├── Print
       │             │              ├── RPC
       │             │              └── Qt
       │             │
       ├── Config    ├── Messages
       ├── Events    ├── Model turns
       ├── Tools     ├── Tool execution
       ├── Policy    └── Completion
       ├── Session
       └── Provider
```

The goal should be **one application with multiple host implementations**, not two independently maintained agents.

### Shared business logic

Use `.cljc` for:

- Agent state transitions
- Message construction
- Tool-call orchestration
- Completion handling
- Permission decisions
- Session representation
- Configuration merging
- Event definitions
- Composition data
- Retry policies

### Native host implementations

Use `.jank` for:

- Native application startup where necessary
- Filesystem and process operations
- Environment access
- HTTP and streaming adapters
- Native extension loading
- Qt integration
- C++ interop

### Keep the current demonstration

Retain `native_print.jank` as an integration test. Eventually, its fixture should exercise the production native entry point rather than implement its own loop.

## 5. The most important architectural change: a smaller profile

Currently, `kmet-agent/modules/app/src/kmet/app/profiles.edn` composes print mode using:

```clojure
{:bundles [[:bundle/minimal {}]
           [:bundle/headless {}]]}
```

However, `:bundle/minimal` is not particularly minimal from a ClojureNative porting perspective.

It already includes things such as:

- Application world
- Extension host
- Event services
- Tool registries
- Read, write, edit and Bash
- Codemode and eval
- Tool search
- Session recall
- Other application machinery

Some of those services introduce substantial transitive dependencies.

I would introduce a smaller foundational bundle, conceptually:

```clojure
:bundle/agent-core
{:rows [{:id :logger      :plugin ...}
        {:id :events      :plugin ...}
        {:id :config      :plugin ...}
        {:id :providers   :plugin ...}
        {:id :tools       :plugin ...}
        {:id :permissions :plugin ...}
        {:id :agent       :plugin ...}]}
```

Then compose an initial native profile:

```clojure
:native-print
{:bundles [[:bundle/agent-core {}]
           [:bundle/native-tools {}]]
 :rows [{:id :mode-print :plugin ...}]}
```

This is illustrative composition data, not an existing implementation.

The important design decision is that optional features should become **additional plugin rows**, not mandatory namespace dependencies of the core loop.

That would benefit the existing Babashka/JVM/Jolt application as well.

---

# 6. Proposed implementation roadmap

## Phase 6 — First usable native agent

**Priority: highest**

Target:

```sh
jank --module-path "$KMET_MODULE_PATH" \
     run-main kmet.app.native-main -- \
     --print "Explain what this repository does"
```

Using a real, configured OpenAI-compatible provider.

### 6.1 Native application entry point

Introduce an initial entry point that supports:

```text
--help
--version
--print
--model
--base-url
--cwd
--max-turns
--no-tools
```

Plus environment-based configuration:

```sh
export OPENAI_API_KEY=...
export OPENAI_BASE_URL=...
export KMET_MODEL=...
```

Extract reusable argument parsing from:

```text
kmet-agent/modules/app/src/kmet/app/core.clj
```

Avoid loading packages, maintenance commands, interactive modes and extension discovery just to parse a prompt.

### 6.2 Complete one AI provider

The current AI implementation is:

```text
ai/src/kmet/ai/native_sse.jank
```

That provides native OpenAI Chat Completions SSE parsing, not the complete `kmet.ai` provider stack.

Implement a narrow native provider contract covering:

- Configurable endpoint
- Model selection
- API-key authentication
- System and user messages
- Assistant messages
- Tool requests and results
- Streaming text
- Streaming tool-call argument assembly
- Finish reasons
- Provider errors
- Usage information
- Cancellation and timeouts

Initially support only the OpenAI-compatible Chat Completions API.

That gives us a practical route to testing with both local model servers and hosted providers without first porting every AI provider.

Defer:

- OAuth
- AWS SigV4
- Google ADC
- Image generation
- Full model catalogs
- Provider-specific advanced features
- Additional wire protocols

### 6.3 Port the actual agent loop

The production loop already has useful separation:

```text
kmet-agent/modules/app/src/kmet/app/loop/
├── completion.clj
├── driver.clj
├── message.clj
├── stages.clj
├── state.clj
└── tool_exec.clj
```

I would begin with `message.clj`, which has a particularly small dependency graph.

Then extract the portable state machine from the other namespaces.

The desired behavior:

```text
Construct initial state
        ↓
Send model request
        ↓
Consume streaming events
        ↓
Did the model request tools?
    ├── No → Return final answer
    └── Yes
          ↓
       Validate calls
          ↓
       Check permissions
          ↓
       Execute tools
          ↓
       Append tool results
          ↓
       Check cancellation and limits
          ↓
       Send next model request
```

Support:

- Zero tool calls
- Multiple tool calls
- Multiple consecutive tool rounds
- Tool failures returned to the model
- Malformed argument handling
- Maximum turn limits
- Cancellation
- Provider failures

Initially, sequential tool execution is sufficient.

The existing `loop/driver.clj` should be tackled later because it also coordinates packages, extensions, sandboxing, model resolution and session lifecycle.

### 6.4 Real native coding tools

Port the production tools incrementally.

| Tool | Priority | Native foundation |
|---|---|---|
| `read` | P0 | `host/fs` |
| `write` | P0 | `host/fs` |
| `edit` | P0 | `host/fs` |
| `bash` | P0 | `host/process` |
| `search` | P1 | `host/process` + ripgrep |
| File discovery | P1 | `host/fs` |
| MCP tools | P1 | Native MCP client |
| `session_recall` | P2 | Session implementation |
| `eval` | P3 | Native loader/runtime decisions |
| `codemode` | P3 | Evaluation and sandbox architecture |

Each tool needs:

- Actual input schema
- Input validation
- Correct working-directory handling
- Permission checks
- Structured errors
- Bounded output
- Cancellation where applicable

Start with read-only permissions. Enable writes and shell execution through explicit user configuration.

### 6.5 Acceptance criteria

Phase 6 is complete when these examples work against an actual provider:

```sh
kmet-native --print "What is 2 + 2?"
```

```sh
kmet-native --print "Read README.md and summarize the project."
```

```sh
kmet-native --print "Find where the application entry point is defined."
```

```sh
kmet-native --print "Create a small example.clj file."
```

The last example should work only when the configured permission policy permits writing.

This would be the first genuinely usable ClojureNative `kmet-agent`.

---

## Phase 7 — Application compatibility

Once the agent can perform useful work, bring it closer to the existing application.

### Configuration and application world

Port the necessary portions of:

```text
app/config.clj
app/config_schema.clj
app/world.clj
app/model_resolver.clj
app/invocation.clj
app/project_context.clj
app/system_prompt.clj
app/prompts.clj
app/skills.clj
```

Support:

- User settings
- Project settings
- `AGENTS.md` discovery
- Model configuration
- System prompts
- Skills
- Environment overrides

### Sessions

Port the session services incrementally:

```text
app/session/
app/sessions.clj
```

Start with:

1. In-memory sessions
2. Persistent session files
3. Continue an existing session
4. Session selection
5. Compaction
6. Session recall

Preserve the existing session format wherever practical, so sessions can be shared across hosts.

### MCP integration

The transport work is largely completed.

What remains is connecting it to the application:

```text
MCP configuration
       ↓
Server lifecycle
       ↓
Initialize connection
       ↓
Discover tools
       ↓
Register tools
       ↓
Permission gate
       ↓
Invoke and return result
```

Begin with local stdio servers and static HTTP credentials. Defer authenticated OAuth discovery.

### Extensions

Use the native loader already implemented, initially allowing native-compatible `.cljc` and `.jank` extensions.

Do not attempt to make arbitrary existing Babashka/JVM extensions work immediately.

### RPC mode

Port `app/modes/rpc.clj` before building a comprehensive GUI.

A working RPC mode is valuable because it:

- Provides a machine-testable agent interface.
- Decouples the UI from the runtime.
- Enables integration with other front ends.
- Makes session and cancellation behavior easier to validate.

---

## Phase 8 — Qt desktop agent

We already have an advantage here:

```text
srce
  ↓
reakt
  ↓
hikap
  ↓
hikap Qt backend
  ↓
cljn-qt
  ↓
Qt Widgets
```

I would build an original Qt front end on these components instead of porting Tk or attempting to reproduce the terminal UI widget by widget.

### Initial Qt application

```text
┌─────────────────────────────────────────────────────────┐
│ kmet-agent           Model ▾          Settings          │
├──────────────┬──────────────────────────────────────────┤
│ Sessions     │                                          │
│              │ User                                     │
│ New session  │ Explain this repository                  │
│              │                                          │
│ Project A    │ Assistant                                │
│ Project B    │ This repository contains ...             │
│              │                                          │
│              │ ▼ read README.md                         │
│              │   Completed                              │
│              │                                          │
│              │ ▼ search entry point                     │
│              │   Completed                              │
│              │                                          │
├──────────────┼──────────────────────────────────────────┤
│              │ Enter a prompt...                        │
│              │                              [Send]      │
├──────────────┴──────────────────────────────────────────┤
│ Ready                         Context: 12%               │
└─────────────────────────────────────────────────────────┘
```

First implement:

- Conversation transcript
- Streaming assistant messages
- Prompt editor
- Send and cancel
- Tool execution display
- Permission dialogs
- Model selection
- Session list

The critical engineering task is the boundary between the agent worker and the Qt GUI thread.

```text
Agent worker
    ↓
Event queue
    ↓
Qt event-loop dispatch
    ↓
reakt state
    ↓
hikap rendering
```

The agent must never block the GUI thread, and worker threads must not manipulate Qt widgets directly.

### Qt infrastructure still needed

The existing backend demonstrates widget construction, reactive updates and lifecycle behavior. A usable application will also need:

- Multiline editors
- Scrollable transcripts
- Rich text or Markdown rendering
- Selection and clipboard handling
- Keyboard shortcuts
- Dialogs
- Menus
- Styling and themes
- Efficient rendering of long conversations
- Reliable Qt/runtime distribution

The previous Qt investigation also exposed a dependency on the system-Qt-compatible jank wrapper. That needs to become a reproducible build process rather than a `/tmp` installation detail.

---

# 7. Remaining ClojureNative-specific challenges

ClojureNative is capable enough for the project, but some differences still require deliberate engineering.

| Challenge | Recommended approach |
|---|---|
| `.clj` files not available as native modules | Convert portable namespaces to `.cljc` |
| Java filesystem and process APIs | Use `kmet.host` |
| Babashka-specific libraries | Replace with narrow portable host services |
| Records | Tagged maps or native handles |
| Protocols | Function tables or service maps |
| `core.async` | Host queues, promises and explicit concurrency |
| `locking` | Existing native serialization primitives or host mutex |
| Java exception classes | Portable error data and native exception boundaries |
| UTF-8 byte-oriented strings | Explicit Unicode-aware text operations |
| Weak references | Explicit disposal and ownership |
| SCI-based evaluation | Separate native evaluation design |
| JVM resource discovery | Native filesystem/module-path discovery |
| Runtime teardown | Explicit process, worker and resource cleanup |
| JIT startup cost | Measure and optimize once the application runs |

The lack of native records and protocols is no longer the largest obstacle. We have already established viable alternatives in several sibling projects.

The greater concern is the accumulated reliance on JVM and Babashka libraries throughout the application.

### Special attention: evaluation and sandboxing

The existing application includes evaluation, scripting, extensions and codemode facilities.

These should not automatically be translated into unrestricted native evaluation. ClojureNative's ability to interoperate directly with C++ makes the distinction between trusted extension execution and restricted model-authored code especially important.

I would defer those features until the execution and permission boundaries are explicitly designed.

---

# 8. Suggested development milestones

These are rough engineering estimates, not measured commitments. They assume the current ported dependencies remain usable and exclude time waiting for upstream runtime changes.

| Milestone | Deliverable | Estimated effort |
|---|---|---:|
| M1 | Native CLI and real provider, text only | 2–5 days |
| M2 | General agent loop and tool-call handling | 3–7 days |
| M3 | Coding tools, permissions and integration tests | 4–8 days |
| M4 | Configuration, prompts, project context | 4–8 days |
| M5 | Persistent sessions and resume | 5–10 days |
| M6 | MCP application integration | 2–5 days |
| M7 | RPC mode | 3–6 days |
| M8 | Initial usable Qt desktop application | 7–15 days |
| M9 | Packaging, startup and lifecycle hardening | 5–10 days |

Approximate cumulative targets for one experienced developer:

| Target | Estimate |
|---|---:|
| Real provider answering prompts | Within a week |
| Useful headless coding agent | 2–4 weeks |
| Practical application with sessions and MCP | 4–9 weeks |
| Usable Qt desktop coding agent | 7–15 weeks |
| Broad parity with existing kmet-agent | Several additional months, depending on scope |

Full parity is substantially more work than a useful native application, particularly where multiple providers, OAuth, sandboxing, packages and existing extensions are concerned.

---

# 9. Testing strategy

I would extend the current native gate with a dedicated application-level suite.

```text
bb native
    Existing dependency and integration contracts

bb native-agent
    Native application CLI
    Real application composition
    Provider requests
    Agent state machine
    Tool execution
    Permissions
    Session persistence
    Cancellation
    Error handling

bb native-agent-live
    Optional real-provider integration
    Requires explicit credentials

bb native-qt
    Existing Qt backend and future application tests
```

The local fixture provider should grow beyond the existing two-turn demonstration.

It should cover:

- Plain answer without tools
- Multiple tool calls
- Multiple model turns
- Invalid tool arguments
- Unknown tools
- Denied permissions
- Tool execution failure
- HTTP 401, 429 and 500
- Interrupted SSE streams
- Cancellation during streaming
- Turn-limit exhaustion
- Resource cleanup

The production native entry point should be exercised in separate processes with realistic arguments, temporary project directories and isolated configuration.

---

# 10. What I would not do yet

To keep the effort focused, I would explicitly postpone:

- Porting Tk.
- Porting the entire TUI.
- Supporting every existing AI provider.
- Full OAuth support.
- Porting all 190 application namespaces indiscriminately.
- Implementing general-purpose `core.async` compatibility.
- Building a JVM compatibility layer.
- Restoring automatic weak-reference cleanup.
- Full package management.
- Arbitrary existing extension compatibility.
- AOT packaging and aggressive startup optimization before the application works.

None is necessary for the first useful agent.

---

# 11. Recommended next epic

I would make the next epic:

> **Phase 6 — Run a real headless kmet-agent on ClojureNative**

With this dependency structure:

```text
Native application entry ─────────────┐
                                      │
Portable message representation ─────┤
                                      ├── Native text-only agent
Real OpenAI-compatible provider ──────┘            │
                                                   │
Portable loop state machine ───────────────────────┤
                                                   │
Tool registry and schemas ────────────┐            │
                                     ├─────────────┤
Permission policy ───────────────────┘             │
                                                   │
Read/write/edit/bash tools ────────────────────────┤
                                                   ▼
                                     Real native coding agent
                                                   │
                                     Application regression gate
```

**Definition of done:** A user can launch `kmet-agent` under ClojureNative, supply their own prompt, use a real configured model, have it inspect and modify a repository under an explicit permission policy, and receive a final answer. No fixture server, no hardcoded prompt, no JVM or Babashka runtime required for application execution.

That is the milestone I would prioritize now. The earlier phases have established enough of the platform to pursue it directly.

---

*This was a read-only review. I verified the actual application entry-point failure and the successful native demonstration. I did not modify any repositories, create Beads issues or rerun the entire regression suite.*