# Functions.md — Hermes Agent Feature Map (Nous Research)

> Source: https://github.com/NousResearch/hermes-agent (README, tools-reference, toolsets-reference, slash-commands, skills-catalog, agent-loop docs).
> Purpose of this file: capture **all key features** of the reference Hermes agent so we can build our own agent that does the same and runs in a **terminal, on a PC, and on a phone** (device version selected at startup).

---

## 1. What is Hermes Agent (overview)

- A **self-improving AI agent** by Nous Research, written in **Python**.
- Works with **any model**: Nous Portal, OpenRouter, OpenAI, Anthropic, xAI, Google Gemini/Vertex, AWS Bedrock, local Ollama/custom endpoint, and more. Switch with `hermes model` — no code changes.
- **One gateway process** serves many platforms: CLI, Telegram, Discord, Slack, WhatsApp, Signal, Matrix, Mattermost, Email, SMS, and others.
- **A closed learning loop**: memory + auto-creation of skills + search across past sessions.
- MIT license. Available as Desktop (macOS/Windows/Linux), CLI (terminal), Mobile (iOS/Android).

### Key features from README
| Feature | What it does |
|---------|--------------|
| A real terminal interface (TUI) | Multiline input, slash-command autocomplete, history, interrupt-and-redirect, streaming tool output |
| "Lives where you do" | Telegram, Discord, Slack, WhatsApp, Signal, CLI — one gateway process; voice memo transcription; cross-platform conversation continuity |
| A closed learning loop | Agent-curated memory with periodic nudges; auto creation of skills after complex tasks; self-improving skills; FTS5 session search with LLM summarization; Honcho user modeling |
| Scheduled automations | Built-in cron scheduler with delivery to any platform |
| Delegates and parallelizes | Isolated subagents for parallel work; Python scripts calling tools via RPC |
| Runs anywhere | 6 terminal backends: local, Docker, SSH, Modal, Daytona, Vercel Sandbox (+ Singularity/Apptainer plugins) |
| Research-ready | Batch trajectory generation, trajectory compression for training tool-calling models |

---

## 2. Tools — the core of the agent's abilities

Every tool belongs to exactly one **toolset**. Below are the main tools.

### 2.1 Files — `file` toolset
| Tool | Function |
|------|----------|
| `read_file` | Read a numbered text file or list a directory; `offset`/`limit`/`next_offset` for pagination |
| `write_file` | Write/overwrite a file completely; creates parent directories automatically |
| `patch` | Precise find-and-replace edits (9 fuzzy-matching strategies), replaces sed/awk |
| `search_files` | Search file contents or names (ripgrep-backed), replaces grep/rg/find/ls |

### 2.2 Terminal — `terminal` toolset
| Tool | Function |
|------|----------|
| `terminal` | Execute shell commands in a Linux environment; persistent filesystem; `background=true`, `notify_on_complete` |
| `process_manage` | Manage background processes: `list`, `poll`, `log`, `kill`, etc. |

### 2.3 Web — `web`, `search`, `x_search` toolsets
| Tool | Function |
|------|----------|
| `web_search` | Search the web (up to 5 results by default, `limit` 1–100) |
| `web_extract` | Extract clean page content to markdown/text; also works with PDF URLs |
| `x_search` | Search X (Twitter) posts/profiles/threads via xAI |

### 2.4 Browser — `browser` toolset
| Tool | Function |
|------|----------|
| `browser_exec` | Drive a real browser via Python helpers (`new_tab`, `goto_url`, `click_ref`, `fill_ref`, …) |
| `browser_cdp` | Send a raw Chrome DevTools Protocol command |
| `browser_dialog` | Respond to a native JS dialog (alert/confirm/prompt) |
| `browser_vault` | Use saved logins/passwords/cards without exposing secrets in chat |

### 2.5 Memory and sessions — `memory`, `session_search` toolsets
| Tool | Function |
|------|----------|
| `memory` | Save important info to persistent memory (survives sessions, injected into the system prompt) |
| `session_search` | Search past sessions in a local SQLite DB (FTS5), returns real messages |

### 2.6 Skills (procedural memory) — `skills` toolset
| Tool | Function |
|------|----------|
| `skills_list` | List available skills (name + description) |
| `skill_view` | Load a skill's full content or its linked files |
| `skill_manage` | Create/update/delete skills (in `~/.hermes/skills/`) |

### 2.7 Code — `code_execution` toolset
| Tool | Function |
|------|----------|
| `execute_code` | Run Python scripts that call Hermes tools programmatically (collapses multi-step pipelines) |

### 2.8 Delegation — `delegation` toolset
| Tool | Function |
|------|----------|
| `delegate_task` | Spawn isolated subagents (own conversation, terminal, toolset); only the final summary is returned |

### 2.9 Scheduler — `cronjob` toolset
| Tool | Function |
|------|----------|
| `cronjob_manage` | Unified task manager: `create`/`list`/`update`/`pause`/`resume`/`run`/`remove`; platform delivery |

### 2.10 Multimedia and perception
| Tool | Function |
|------|----------|
| `vision_analyze` | Analyze images with vision models (`vision` toolset) |
| `video_analyze` | Analyze video: captions, scenes, timestamps (`video` toolset) |
| `image_generate` | Generate/edit images (FAL.ai, OpenAI, xAI) — `image_gen` |
| `video_generate`, `xai_video_edit`, `xai_video_extend` | Generate/edit/extend video — `video_gen` |
| `text_to_speech` | Convert text to speech, returns a `MEDIA:` path (voice in Telegram etc.) — `tts` |

### 2.11 Coordination and clarifications
| Tool | Function |
|------|----------|
| `clarify` | Ask the user 1–5 questions when clarification/decision is needed |
| `todo_list` | Task list for the current session (for complex 3+ step tasks) |
| `kanban_*` | 15 multi-agent board tools (create/complete/block/comment/link/attach/…) |
| `manage_connections` | Connect apps/accounts and MCP servers (install/enable/disable/authorize) |

### 2.12 Agent-to-agent (A2A)
| Tool | Function |
|------|----------|
| `a2a_discover` | Read a remote agent's Agent Card |
| `a2a_list` | Show known peers and conversations |
| `a2a_history` | Recall a saved conversation by context ID |
| `a2a_call` | Send a message to one peer |
| `a2a_orchestrate` | Route a request by advertised capability |

### 2.13 Desktop UI (Hermes Desktop app only) — `desktop_ui` toolset
`read_terminal`, `close_terminal`, `desktop_preview`, `drive_preview`, `annotate_preview`, `read_window_below`, `focus_pane`, `react_to_message`, `gui_tour`, `show_tip`, `set_theme`.

### 2.14 Discord — `discord`, `discord_admin` toolsets
- `discord` — read/participate: `search_members`, `fetch_messages`, `send_message`, `react`, `list_channels`, etc.
- `discord_admin` — moderation: guilds/channels/roles, create/delete, timeouts, kicks, bans.

### 2.15 Mobile device (Hermes Mobile plugin) — `mobile_device` toolset
16 tools to reach a paired phone (per-grant): `mobile_devices`, `mobile_calendar_*`, `mobile_reminder_*`, `mobile_health_*`, `mobile_location`, `mobile_contacts_search`, `mobile_alarm_*`, `mobile_timer_start`. *(Especially relevant for our mobile version.)*

---

## 3. Toolsets

- **Core** — one logical group (e.g. `file`).
- **Composite** — combination of core toolsets: `debugging` (= file + terminal + web), `coding` (file + terminal + search + web + skills + browser + todo + memory + session_search + clarify + code_execution + delegation + vision), `safe` (read-only: web + vision + image_gen).
- **Platform** — a complete tool configuration for an environment: `hermes-cli`, `hermes-telegram`, `hermes-discord`, `hermes-slack`, `hermes-whatsapp`, `hermes-signal`, `hermes-api-server`, `hermes-cron`, `hermes-webhook` (restricted safe subset), etc.
- **Dynamic** — generated at runtime:
  - **MCP servers**: each server → `mcp-<server>` toolset (e.g. `mcp-github`).
  - **Plugins**: register their own toolsets via `ctx.register_tool()`.
- **Wildcards**: `all` / `*` — everything registered (except capability-/workflow-gated tools, e.g. `kanban` must be enabled explicitly).

Management:
```bash
hermes chat --toolsets web,file,terminal
hermes chat --toolsets debugging      # composite
hermes tools                           # curses UI to enable/disable tools
# in session: /tools list | /tools enable browser | /tools disable discord
```

---

## 4. Slash commands (shared by CLI and messengers)

**Session:** `/new` (`/reset`), `/clear`, `/history`, `/save <json|md|html>`, `/prompt` (`/compose`), `/retry`, `/undo`, `/rewind [N|fork N]`, `/title`, `/compress`, `/rollback`, `/diff`.
**Model/settings:** `/model [provider:model]`, `/personality [name]`, `/usage`, `/insights [--days N]`, `/platforms`, `/status`, `/sethome`.
**Skills/tools:** `/skills`, `/<skill-name>`, `/skill <name>`, `/tools`.
**Other:** `/help`, `/whoami`, `/stop`, `/reload mcp`, `/reload skills`.

Permissions: two-tier access (admins — all commands; regular users — per `user_allowed_commands`) via `allow_admin_from` in `config.yaml`.

---

## 5. Major subsystems (features from docs)

| Subsystem | What it is |
|-----------|-----------|
| **Skills System** | Procedural memory, Skills Hub (agentskills.io), skill creation |
| **Memory** | Persistent memory, user profiles, memory providers (Honcho) |
| **MCP Integration** | Connect any MCP server, OAuth, discovery/elicitation |
| **Cron Scheduling** | Scheduled tasks with platform delivery |
| **Delegation** | Subagents, parallel workstreams |
| **Gateway** | Telegram/Discord/Slack/WhatsApp/Signal/Matrix/Email/SMS |
| **Terminal backends** | local, Docker, SSH, Modal, Daytona, Vercel Sandbox |
| **Browser** | CDP, login vault, cloud browser (Browser Use) |
| **Computer Use** | Background desktop control (cua-driver) |
| **Image/Video/TTS** | Media generation and speech |
| **API Server / ACP** | Programmatic access, IDE integration |
| **Context Files / Compression** | Project context files, context compression |
| **Loops / Goals / Heartbeat / Curator** | Autonomous cycles, goals, self-maintenance |
| **Hooks / Plugins / SDK** | Extending via plugins and hooks |
| **Providers** | Many LLM providers + fallback |
| **Subagents** | Subagent lifecycle |

---

## 6. CLI commands (install and management)

```bash
hermes              # interactive CLI, start chatting
hermes model        # choose provider and model
hermes tools        # configure enabled tools
hermes config set   # set a config value
hermes config get   # read a config value
hermes gateway      # start the messaging gateway
hermes setup        # full setup wizard (everything at once)
hermes setup --portal  # sign in via Nous Portal (OAuth) + Tool Gateway
hermes update       # update to the latest version
hermes doctor       # diagnose issues
```
Install: Linux/macOS/WSL2 — `curl -fsSL https://hermesagent.com/install.sh | bash`; Windows — `iex (irm https://hermesagent.com/install.ps1)`; Android/Termux — a dedicated APT repository (aarch64, `stable`/`canary` channels).

---

## 7. Agent loop architecture (how it works — for our implementation)

The core is the **`AIAgent`** class. `run_agent.py` is a thin facade; the loop itself lives in `agent/conversation_loop.py`, turn phases in `agent/turn_*.py`.

**AIAgent responsibilities:**
- Build the system prompt and tool schemas (`prompt_builder.py`)
- Select API mode: `chat_completions`, `codex_responses`, `anthropic_messages`, `bedrock_converse`, `codex_app_server`
- Make interruptible model calls with cancellation support
- Execute tool calls — sequentially or concurrently (thread pool)
- Keep conversation history in OpenAI message format
- Handle compression, retries, fallback model switching
- Track iteration budgets (parent + children)
- Flush memory before context loss

**Two entry points:**
```python
response = agent.chat("Fix the bug in main.py")      # simple string
result   = agent.run_conversation(                   # full result
    user_message="...", system_message=None,
    conversation_history=None, task_id="task_abc123")
```

**Turn cycle (simplified):**
1. Generate `task_id`, append the user message.
2. Build/reuse the system prompt.
3. Check for preflight compression (if context > 50%).
4. Build API messages from history.
5. Call the model (streaming, cancellation).
6. Execute tool calls.
7. Update history, memory, usage; repeat until the final answer.

---

## 8. How to replicate this in our project (plan)

Goal: **our own agent, like Hermes**, with the ability to:
- connect any AI (LLM providers),
- learn/remember across all messages (memory + history),
- talk in a **terminal** and via a **web page**,
- load **skills** and connect **MCP servers**,
- run in terminal / PC / phone — **with the device version selected at startup**.

### Minimal core (MVP)
1. **`core/agent.py`** — loop: history → LLM call → parse tool calls → execute → answer.
2. **`core/llm.py`** — provider adapters (OpenAI-compatible, Anthropic, local Ollama) + switching.
3. **`core/tools/`** — a starter set of analogues: `read_file`, `write_file`, `terminal`, `web_search`, `memory`, `skills_manage`.
4. **`core/memory.py`** — SQLite (FTS5) for messages + long-term memory, auto-summarization.
5. **`core/skills.py`** — Markdown skills with description/body, auto-loading by topic; auto-creating a skill after a complex task.
6. **`core/mcp.py`** — MCP client (stdio/SSE), registering `mcp-<server>` tools.
7. **`interfaces/`** — three fronts:
   - `cli.py` (terminal, slash commands),
   - `web/` (FastAPI/Flask + chat page with streaming),
   - `mobile` (same logic for Android/Termux; device version selected at startup).

### Device version selection at startup
At launch, ask/detect the target:
```
[1] Terminal (CLI)     [2] PC / Desktop (web UI)     [3] Phone (Termux/Mobile)
```
— and load the appropriate interface/tool set (analogue of platform toolsets).

### Roadmap
- **Stage 1 (MVP):** CLI + web chat + 1 provider + basic tools + SQLite history.
- **Stage 2:** memory (long-term + FTS5 search), skills (create/load), MCP client.
- **Stage 3:** device selection at startup, multi-provider, streaming, slash commands.
- **Stage 4:** cron, subagent delegation, bots (Telegram), browser/vision.

---

*File created by the agent at `/storage/emulated/0/AgentChat/Maygent/Functions.md`. Data from the official NousResearch/hermes-agent repository (`main` branch).*
