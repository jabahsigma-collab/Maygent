# Maygent — Project Architecture (v3 — current)

> A Hermes-style AI agent built on **pure Python standard library**
> (no pip dependencies) so it runs identically in a terminal, on a PC,
> and on a phone — plus a native **Android app** (Kotlin + Jetpack Compose
> + Chaquopy) that bundles the full Python brain and builds to APK via
> GitHub Actions.
>
> Reference feature map: `../Functions.md` (based on NousResearch/hermes-agent).
> Status: **fully implemented and tested** — 33 Python modules, ~5,000 lines,
> 21 tools, 29 feature flags, 5 web pages, REST API, Android app.

---

## 1. Goals

- Connect to **any LLM provider** (OpenRouter, OpenAI, Anthropic, local Ollama, or custom endpoint) with retries and fallback providers.
- **Remember** across conversations: SQLite history + long-term facts + FTS5 search + semantic embeddings.
- Talk through a **terminal**, a **web UI**, **Telegram**, and the **Android app** — one shared core.
- **Self-improve**: auto-memory, auto-skills, subagents, agent-to-agent discussions.
- **Safety**: dangerous shell commands are blocked until explicitly confirmed.
- Zero external dependencies in the Python core; APK builds automatically on GitHub.

---

## 2. Repository layout

```
Maygent/
│
├─ run.py                      ← entry point: device + provider pickers
├─ README.md                   ← user guide
├─ Functions.md                ← Hermes feature map (reference)
├─ requirements.txt            ← optional extras only (requests, rich)
│
├─ .github/workflows/build.yml ← GitHub Actions: builds Android APKs
│
├─ core/                       ← THE BRAIN (interface-independent)
│  ├─ config.py                ← config.json, presets, feature helpers,
│  │                              env overrides for Android (MAYGENT_*)
│  ├─ llm.py                   ← provider adapters: OpenAI-compatible + Anthropic,
│  │                              retries, fallbacks, streaming with tool deltas
│  ├─ agent.py                 ← main loop: history → LLM → tools → answer,
│  │                              observers, streaming, routing, usage, retry/undo
│  ├─ memory.py                ← SQLite: sessions, messages, facts, embeddings, goals
│  ├─ skills.py                ← Markdown skills (procedural memory)
│  ├─ features.py              ← auto-memory + auto-skill extraction prompts
│  ├─ prompts.py               ← system prompt assembly
│  ├─ provider_setup.py        ← interactive provider menu (5 options) + tests
│  ├─ deps.py                  ← optional dependency check/install prompt
│  ├─ subagents.py             ← parallel subagents + logs + delegation tree
│  ├─ a2a.py                   ← agent-to-agent discussions + logs
│  ├─ mcp.py                   ← MCP client (stdio / http), tool registration
│  ├─ cron.py                  ← background scheduler + job storage + runs
│  ├─ plugins.py               ← plugin loader (plugins/*/plugin.py)
│  ├─ embeddings.py            ← provider embeddings + semantic search
│  ├─ trajectory.py            ← JSONL logging of every agent step
│  ├─ notify.py                ← notifications: log/telegram/discord/slack/whatsapp/email
│  └─ tools/                   ← tool registry + schemas + dispatcher
│     ├─ __init__.py           ← TOOL_DEFS, dynamic tools, execute_tool
│     ├─ files.py              ← read_file, write_file, patch, search_files,
│     │                           file_info, list_dir
│     ├─ terminal.py           ← terminal (danger guard), background tasks,
│     │                           process_manage
│     ├─ web.py                ← web_search, web_extract
│     ├─ browser.py            ← lightweight browser (open/links/text)
│     ├─ github.py             ← GitHub REST (repos, search, files, issues)
│     ├─ documents.py          ← PDF / DOCX / XLSX / CSV readers
│     ├─ memory_tool.py        ← memory (save/list/search)
│     └─ skill_tool.py         ← skills_list, skill_view, skill_manage
│
├─ interfaces/                 ← THE FACES (all over one core)
│  ├─ cli.py                   ← terminal chat, colors, slash commands,
│  │                              /retry /undo /plan /a2a /briefing ...
│  ├─ web.py                   ← http.server backend: static files + REST API + SSE
│  ├─ telegram.py              ← Telegram long-polling bot
│  └─ web_static/              ← frontend, one folder per feature
│     ├─ chat/                 ← index.html + style.css + app.js (hotkeys)
│     ├─ settings/             ← index.html + style.css + app.js
│     ├─ tree/                 ← index.html + style.css + app.js
│     ├─ history/              ← index.html + style.css + app.js
│     └─ memory/               ← index.html + style.css + app.js
│
├─ plugins/                    ← plugin system
│  ├─ TUTORIAL.md              ← how to write a plugin
│  └─ example_plugin/plugin.py ← hello_world example
│
├─ Android/AgentChat/          ← NATIVE ANDROID APP (Kotlin + Compose + Chaquopy)
│  ├─ build.gradle.kts         ← app v1.1-maygent, arm32 + arm64 flavors
│  ├─ settings.gradle.kts
│  ├─ gradlew, gradle/         ← Gradle wrapper
│  ├─ .github/workflows/build.yml ← APK build workflow (standalone repo)
│  └─ app/src/main/
│     ├─ java/com/agentchat/   ← Kotlin UI/engine
│     │  ├─ App.kt, ChatVM.kt, MainActivity.kt, ChatWidget.kt
│     │  ├─ core/              ← Agent.kt (loop with maxSteps), Api.kt,
│     │  │                       Terminal.kt, Safety.kt, Mcp*.kt, GitHub.kt,
│     │  │                       VoiceInput.kt, ScreenCapture.kt ...
│     │  └─ ui/                ← ChatScreen, SettingsScreen (max steps section),
│     │                          InputBar (live draft), Theme, Markdown ...
│     ├─ python/               ← full Maygent brain bundled (read-only APK)
│     │  ├─ maygent_bridge.py  ← setup/chat/retry/undo/memory/skills/status
│     │  ├─ runner.py          ← Chaquopy exec runner
│     │  ├─ run.py, core/, interfaces/, plugins/
│     └─ res/                  ← icons, themes, widget
│
├─ docs/
│  └─ ARCHITECTURE.md          ← this file
│
└─ data/                       ← runtime data (auto-created, writable)
   ├─ history.db               ← SQLite: sessions, messages, facts, embeddings, goals
   ├─ cron_jobs.json           ← scheduled tasks
   ├─ cron_runs/               ← cron execution results
   ├─ subagents/               ← subagent logs + tree.json
   ├─ a2a/                     ← agent-to-agent conversation logs
   ├─ trajectories/            ← JSONL step logs for training
   └─ logs/                    ← notifications + background task logs
```

---

## 3. How the layers are connected

```
   run.py
     │  device picker → provider picker (5 options) → config.json
     ▼
 ┌── interfaces/ ────────────┐          ┌──────── core/ ────────────┐
 │ cli.py      (terminal)    │ ───────► │ agent.py  (the loop)     │
 │ web.py      (web UI/API)  │          │   ├─ llm.py   (provider) │──► Internet / LLM
 │ telegram.py (bot)         │          │   ├─ tools/   (registry) │──► files / shell / web
 └───────────────────────────┘          │   ├─ memory.py (SQLite)  │──► data/history.db
                                        │   ├─ skills.py           │──► skills/
        Android app                     │   ├─ subagents.py        │──► data/subagents/
 ┌────────────────────────────┐          │   ├─ a2a.py              │──► data/a2a/
 │ Kotlin UI (Compose)        │          │   ├─ mcp.py              │──► MCP servers
 │ Agent.kt (Kotlin loop)     │ ───────► │   ├─ cron.py             │──► data/cron_*
 │ Chaquopy Python            │          │   ├─ plugins.py          │──► plugins/
 │  └─ maygent_bridge.py      │          │   ├─ embeddings.py       │──► provider /embeddings
 └────────────────────────────┘          │   ├─ trajectory.py       │──► data/trajectories/
                                         │   └─ notify.py           │──► messengers/email
                                         └───────────────────────────┘
```

**Key principle:** `core/agent.py` knows nothing about the interface. The terminal,
the web UI, Telegram, and the Android app simply pass a message in and receive
the answer back. One brain, many faces.

On Android the APK is read-only, so `core/config.py` redirects all writable
paths via environment variables (`MAYGENT_HOME`, `MAYGENT_CONFIG`,
`MAYGENT_DATA`, `MAYGENT_SKILLS`, `MAYGENT_PLUGINS`) set by `maygent_bridge.py`.

---

## 4. Agent loop (one turn)

```text
chat(user_message, session_id, on_step, stream_callback, add_user)
  1. ensure session, turn_count += 1, store user message
  2. model routing: simple/complex model by keyword (if features.routing)
  3. compress old history into a summary (if features.compress)
  4. inject relevant past-session context (if features.session_search)
  5. build system prompt + history + tool schemas
  6. loop up to max_iterations:
       a. llm.chat / llm.chat_stream  (retries + fallback providers)
       b. if tool_calls → execute each tool (danger guard for terminal),
          emit tool events, append results, continue
       c. else → final answer
  7. after the turn:
       - store assistant message, auto-title session
       - index user message + answer into embedding memory
       - auto-memory: extract durable facts every N turns
       - auto-skill: create a skill after tool-heavy turns
       - trajectory logging (JSONL)
       - emit final event, return answer
```

Extra entry points:
- `agent.retry(session_id)` — regenerate the last answer (no duplicate user message).
- `agent.undo(session_id)` — remove the last user+assistant exchange.

Observers (`agent.add_observer(fn)`) receive `{type: llm|tool|final|error, ...}`
events so any UI can show progress.

---

## 5. LLM layer (`core/llm.py`)

- **Transports**:
  - `openai-compatible` → `POST {base_url}/chat/completions` (OpenAI, OpenRouter, Ollama, custom)
  - `anthropic` → `POST {base_url}/v1/messages`
- **Retries**: exponential backoff on HTTP 429/5xx, timeouts, network errors.
- **Fallbacks**: `provider.fallbacks = [{...}, ...]` — the next provider is tried automatically.
- **Streaming**: `chat_stream()` streams text deltas **and** tool-call deltas.
- **Usage tracking**: prompt/completion/total tokens returned per call.
- **Sampling**: `temperature` / `top_p` via `cfg["agent"]`.
- **Connection test**: `test_connection()` used by the setup wizard.

---

## 6. Tools (21 built-in + dynamic)

| Tool | Description | Gate |
|------|-------------|------|
| `read_file` | numbered file read / directory list | — |
| `write_file` | write/overwrite a file | — |
| `patch` | exact find-and-replace edit | — |
| `search_files` | ranked name/content search | — |
| `file_info` | size / mtime / type | — |
| `list_dir` | directory listing with sizes | — |
| `terminal` | shell command (danger guard, cwd, env, timeout) | — |
| `process_manage` | list / poll / kill processes | — |
| `web_search` | DuckDuckGo search | — |
| `web_extract` | page text + title extraction | — |
| `browser` | lightweight browser open/links/text | `browser` |
| `github` | repos / search / files / issues | `github.enabled` |
| `read_document` | PDF / DOCX / XLSX / CSV | `documents` |
| `memory` | save / list / search facts | — |
| `skills_list` / `skill_view` / `skill_manage` | skill CRUD | — |
| `session_search` | search past messages | — |
| `delegate_task` | parallel subagents | `subagents` |
| `cronjob_manage` | scheduled tasks | `cron` |
| `goal_manage` | goal planner with steps | `goals` |
| `a2a_run` | agent-to-agent discussion | `a2a` |
| `mcp__<server>__<tool>` | dynamic MCP tools | `mcp` |
| plugin tools | registered by plugins | `plugins` |

**Danger guard:** `rm -rf`, `dd`, `mkfs`, `shutdown`, `reboot`,
`chmod -R 777`, `find -delete`, etc. are blocked unless the agent passes
`confirm='yes'` or `features.safety_confirm` is off.

---

## 7. Feature flags (all on/off, 29 total)

| Flag | Default | What it does |
|------|---------|--------------|
| `auto_memory` | true | extract durable facts from chats |
| `auto_memory_every` | 3 | run auto-memory every N turns |
| `auto_skills` | true | create skills after tool-heavy turns |
| `auto_skills_min_tools` | 2 | tool calls needed to trigger |
| `cli_streaming` | true | stream answers in the terminal |
| `browser` | true | browser tool |
| `github` | false | GitHub integration (token) |
| `telegram` | false | Telegram bot (token) |
| `session_search` | true | inject past-session context |
| `session_search_top` | 3 | how many past messages |
| `compress` | true | auto-summarize long histories |
| `compress_threshold` | 20 | messages before compressing |
| `subagents` | true | delegate_task |
| `subagents_max` | 4 | max parallel subagents |
| `mcp` | true | MCP client |
| `cron` | true | scheduler |
| `plugins` | true | plugin loader |
| `embeddings` | true | semantic memory |
| `history` | true | web history page |
| `routing` | false | model routing |
| `goals` | true | goal planner |
| `a2a` | true | agent-to-agent |
| `trajectory` | true | step logging |
| `api_server` | true | REST API / webhook |
| `notifications` | false | notify after cron runs |
| `briefing` | true | daily briefing |
| `documents` | true | document parsing |
| `memory_graph` | true | memory visualization |
| `safety_confirm` | true | block dangerous commands |

Where changed: CLI (`/settings`, `/toggle`, `/set`), web Settings page,
or directly in `config.json`.

---

## 8. Web UI (frontend separated from Python)

Each feature has its own folder with `index.html` + `style.css` + `app.js`
under `interfaces/web_static/<feature>/`. Unified **dark comfort theme**:
graphite background `#0e0e11`, warm amber accent `#d8a05e`, pill buttons,
soft borders, rounded bubbles.

| Page | Route | Purpose |
|------|-------|---------|
| Chat | `/` | talk, streaming, quick mode, New chat, session continue |
| Settings | `/settings` | all toggles, routing, notifications, MCP JSON, cron JSON |
| Tree | `/tree` | subagent delegation tree + A2A discussions |
| History | `/history` | past sessions: view, continue, delete |
| Memory | `/memory` | memory graph: facts + keyword connections |

Chat hotkeys: **Enter** — send, **Shift+Enter** — new line,
**Ctrl+↑ / Ctrl+↓** — previous/next sent message.

### REST API (web server, CORS enabled)

```
GET  /api/status            provider/model info
GET  /api/settings          full settings (features, routing, notifications, mcp, cron)
POST /api/settings          save settings
GET  /api/sessions          list sessions
GET  /api/sessions/<id>     session messages
POST /api/sessions/new      create session
POST /api/sessions/<id>/delete
POST /api/chat              {message, session_id} -> {reply}
POST /api/stream            SSE streaming
POST /api/v1/chat           webhook alias for external programs
GET  /api/tree              subagent tree
GET  /api/a2a               A2A runs
POST /api/a2a               {topic, turns}
GET  /api/goals             goals
POST /api/goals             add/complete/remove
GET  /api/memory            memory facts
POST /api/briefing          compose a briefing
GET  /api/trajectories      trajectory log files
GET  /api/usage             token usage + DB stats
```

---

## 9. CLI

Commands: `/help`, `/new`, `/resume <id>`, `/sessions`, `/model`, `/skills`,
`/memory`, `/search`, `/save`, `/stream`, `/retry`, `/undo`, `/plan <task>`,
`/goals`, `/a2a <topic>`, `/briefing`, `/cron`, `/plugins`, `/mcp`,
`/export [file]`, `/settings`, `/set <key> <value>`, `/toggle <feature>`,
`/usage`, `/setup`, `/exit`.

---

## 10. Android app (AgentChat + Maygent brain)

- **App**: Kotlin + Jetpack Compose, package `com.agentchat`, version 1.1-maygent,
  min SDK 24, arm32 + arm64 flavors, Chaquopy Python 3.11.
- **Python brain**: the entire Maygent project is bundled under
  `app/src/main/python/` (core/, interfaces/, plugins/, run.py,
  `maygent_bridge.py`). Writable data is redirected to the app's files dir.
- **Bridge** (`maygent_bridge.py`):
  ```python
  import maygent_bridge as mb
  mb.setup(base_url='https://api.openai.com/v1', api_key='sk-...', model='gpt-4o-mini')
  print(mb.chat('Hello!'))
  mb.retry() / mb.undo() / mb.memory() / mb.skills() / mb.status()
  ```
- **Agent step limit**: Settings → «Лимит шагов агента» — a positive number or
  `inf` (unlimited). `0` and other text are rejected (falls back to 25).
- **Draft saving**: the prompt is saved to `draft.txt` on every keystroke and
  restored after restart/crash.
- **Safety**: the app's own `Safety.kt` blocks dangerous commands; the Python
  brain also blocks them via `safety_confirm`.

### Build (GitHub Actions → APK)

```
Maygent/.github/workflows/build.yml                  ← builds Android/AgentChat
Android/AgentChat/.github/workflows/build.yml        ← standalone build
```

Artifacts: `AgentChat-32bit` (armeabi-v7a) and `AgentChat-64bit` (arm64-v8a).

---

## 11. Startup flows

### Device picker (Python)
```
[1] Terminal (CLI)  [2] PC / Desktop (web)  [3] Phone (mobile)
```
CLI flag: `python run.py --device cli|web|phone|telegram`.

### Provider picker (5 options)
```
[1] OpenRouter   [2] OpenAI   [3] Anthropic   [4] Ollama   [5] Custom (URL + key)
```
Option 5 asks for base URL, API key, model, tests the connection and saves.

### Optional dependency prompt (English)
At startup `run.py` checks `requirements.txt` (optional extras: `requests`,
`rich`) and asks whether to install them. Maygent works fully without them.

---

## 12. config.json (full structure)

```json
{
  "provider": {
    "name": "custom",
    "base_url": "https://my-server.uz/v1",
    "api_key": "sk-...",
    "model": "my-model",
    "api_type": "openai-compatible",
    "fallbacks": [{"base_url": "...", "api_key": "...", "model": "m2"}]
  },
  "device": "phone",
  "web": {"host": "0.0.0.0", "port": 8765},
  "memory": {"db": "data/history.db"},
  "agent": {"max_iterations": 8, "max_tokens": 2000, "temperature": null, "top_p": null},
  "features": { "...29 flags...": true },
  "routing": {"simple_model": "", "complex_model": "", "complex_keywords": ["code", "fix", "error"]},
  "notifications": {"channel": "log", "telegram_chat_id": "", "discord_webhook": "", "slack_webhook": "", "whatsapp_phone": "", "email": {"smtp_host": "", "smtp_port": 587, "user": "", "password": "", "to": ""}},
  "mcp_servers": {"github": {"command": "npx", "args": ["-y", "@modelcontextprotocol/server-github"]}},
  "cron_jobs": [{"task": "daily summary", "daily_at": "08:00"}]
}
```

---

## 13. Self-improvement systems

| System | Files | Behavior |
|--------|-------|----------|
| Auto-memory | `features.py`, `agent._run_auto_memory` | every N turns the LLM extracts durable facts → `memory` table |
| Auto-skills | `features.py`, `agent._run_auto_skill` | after 2+ tool turns the LLM writes a Markdown skill → `skills/` |
| Embeddings | `embeddings.py`, `memory.add_embedding/search_embeddings` | provider embeddings + cosine similarity |
| Subagents | `subagents.py` | parallel `delegate_task`, logs + tree |
| A2A | `a2a.py` | two agents discuss a topic, log + tree node |
| Trajectory | `trajectory.py` | JSONL of every LLM/tool step |
| Cron + notify | `cron.py`, `notify.py` | scheduled tasks, delivery via channel |
| Safety | `tools/terminal.py` | dangerous commands blocked until confirmed |

---

## 14. Plugins and MCP

- **Plugins**: drop a folder into `plugins/` with `plugin.py` exposing
  `def register(ctx)`; `ctx.register_tool(schema, handler)` adds tools.
  See `plugins/TUTORIAL.md`.
- **MCP**: `mcp_servers` in config; stdio (`command`/`args`) or HTTP (`url`).
  Tools appear as `mcp__<server>__<tool>` and are registered at agent startup.

---

## 15. Roadmap (next candidates)

| Stage | What |
|-------|------|
| RAG | answer questions over a folder of user documents |
| Voice | TTS / STT for voice conversations |
| More messengers | Discord/Slack/WhatsApp message *receiving* gateways |
| Browser JS | full JS-rendered browsing via a driver |
| Richer memory graph | real entity extraction + relation edges |
| Fine-tuning data | batch export of trajectories for training |

---

*Updated for the current codebase: 33 Python modules, 21 tools, 29 feature
flags, 5 web pages, REST API, plugins, MCP, cron, A2A, subagents, safety
guard, Android app with bundled Python brain, and GitHub Actions APK build.*
