# Maygent

> Built with DeepSeek AI (DeepSeek v4-pro). A Hermes-style self-improving agent: Python core, web UI, Telegram bot, and a native Android app.

A Hermes-style AI agent built on the **Python standard library only** —
no pip dependencies, runs in a terminal, on a PC, and on a phone.

## Quick start

```bash
cd Maygent
python run.py            # interactive: choose device + provider
```

```bash
python run.py --device cli      # terminal chat
python run.py --device web      # web UI: chat, settings, tree, history, memory
python run.py --device phone    # web UI on 0.0.0.0 (LAN access)
python run.py --device telegram # Telegram bot (needs a bot token)
python run.py --setup           # reconfigure provider
python run.py --skip-deps       # skip the optional dependency prompt
```

## Web pages (all HTML/CSS/JS separate per feature)

| Page | Path | What it does |
|------|------|--------------|
| Chat | `/` | Talk to the agent, streaming, session continue |
| Settings | `/settings` | All feature toggles + MCP servers + cron jobs |
| Tree | `/tree` | Subagent delegation tree + agent-to-agent discussions |
| History | `/history` | Past sessions: view, continue, delete |
| Memory | `/memory` | Memory graph: facts and their keyword connections |

## Feature flags (on/off in settings)

`auto_memory`, `auto_skills`, `cli_streaming`, `browser`, `github`,
`telegram`, `session_search`, `compress`, `subagents`, `mcp`, `cron`,
`plugins`, `embeddings`, `history`, `routing`, `goals`, `a2a`,
`trajectory`, `api_server`, `notifications`, `briefing`, `documents`,
`memory_graph`.

CLI: `/settings` (show), `/toggle <feature>` (on/off), `/set <key> <value>`.
Web: Settings page switches.

## Big features

- **Past sessions** — saved in SQLite; the agent checks past sessions and
  injects relevant context before answering (`session_search`).
- **Context compression** — auto-summarize long conversations (`compress`).
- **Subagents** — `delegate_task` spawns parallel subagents; logs and the
  tree are visible on the Tree page (`subagents`).
- **MCP client** — connect MCP servers via stdio or HTTP; tools appear as
  `mcp__<server>__<tool>` (`mcp`).
- **Cron scheduler** — scheduled tasks with results and notifications
  (`cron`, `notifications`).
- **Plugins** — drop a folder into `plugins/` with a `plugin.py`
  (see `plugins/TUTORIAL.md`).
- **Semantic memory** — provider embeddings + cosine search (`embeddings`).
- **Model routing** — cheap model for simple asks, powerful for complex
  (`routing`; set simple/complex models in Settings).
- **Goal planner** — `/plan` breaks a long task into checklist steps
  (`goals`).
- **Agent-to-agent** — `/a2a` runs a discussion between two agents;
  the interaction is shown on the Tree page (`a2a`).
- **Trajectory logging** — every step is recorded to
  `data/trajectories/` for future training (`trajectory`).
- **REST API / webhook** — external programs call `POST /api/v1/chat`
  (`api_server`).
- **Notifications** — log / Telegram / Discord / Slack / WhatsApp / email
  after cron jobs (`notifications`).
- **Daily briefing** — `/briefing` composes and sends a briefing
  (`briefing`).
- **Document parsing** — read PDF / DOCX / XLSX / CSV / TXT (`documents`).

## Tools

`read_file`, `write_file`, `search_files`, `patch`, `terminal`,
`process_manage`, `web_search`, `web_extract`, `browser`, `github`,
`memory`, `skills_list`, `skill_view`, `skill_manage`, `session_search`,
`delegate_task`, `cronjob_manage`, `read_document`, `goal_manage`,
`a2a_run` + dynamic tools from MCP servers and plugins.

## REST API (web server)

```
GET  /api/status            provider/model info
GET  /api/settings          full settings
POST /api/settings          save settings
GET  /api/sessions          list sessions
GET  /api/sessions/<id>     session messages
POST /api/sessions/new      create a session
POST /api/sessions/<id>/delete
POST /api/chat             {message, session_id} -> {reply}
POST /api/v1/chat          webhook alias for external programs
POST /api/stream           SSE streaming
GET  /api/tree             subagent tree
GET  /api/a2a              A2A runs
POST /api/a2a              {topic, turns}
GET  /api/goals            goals
POST /api/goals            add/complete/remove
GET  /api/memory           memory facts
POST /api/briefing         compose a briefing
GET  /api/trajectories     trajectory log files
```

## Layout

```
run.py                  entry point (device + provider pickers)
core/                   brain: agent, llm, memory, skills, features,
                        subagents, a2a, mcp, cron, plugins, embeddings,
                        trajectory, notify, tools/
interfaces/             cli.py, web.py, telegram.py
interfaces/web_static/  chat/ settings/ tree/ history/ memory/
                        (each folder: index.html + style.css + app.js)
plugins/                TUTORIAL.md + example_plugin/
docs/ARCHITECTURE.md    architecture blueprint
Functions.md            Hermes feature map (reference)
requirements.txt        optional extras (requests, rich)
config.json             created on first setup
data/                   SQLite db, cron jobs/runs, subagent logs,
                        a2a runs, trajectories (created on first run)
```

See `docs/ARCHITECTURE.md` for the full design.
