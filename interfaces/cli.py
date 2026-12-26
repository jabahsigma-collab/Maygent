"""Terminal chat interface with slash commands."""
import json
import os
import sys
import time

from core import config, provider_setup, cron
from core.agent import Agent

BANNER = r"""
  __  __
 |  \/  | __ _  __ _  ___ _ __ | |_
 | |\/| |/ _` |/ _` |/ _ \ '_ \| __|
 | |  | | (_| | (_| |  __/ | | | |_
 |_|  |_|\__,_|\__, |\___|_| |_|\__|
               |___/
 Maygent - your Hermes-style agent
"""

HELP = """
Commands:
  /help              show this help
  /new [title]       start a new session
  /model             show current provider and model
  /skills            list installed skills
  /memory            show long-term memory
  /search <q>        search past messages
  /save [md|html|json] [file]   export current session
  /stream            toggle token-by-token streaming
  /retry             regenerate the answer for the last message
  /undo              remove the last user+assistant exchange
  /sessions          list past sessions
  /resume <id>       continue a past session by id
  /export [file]     export whole memory database (JSON backup)
  /settings          show feature flags and integrations
  /set <key> <value> set a config value (e.g. /set auto_memory false)
  /toggle <feature>  toggle a boolean feature on/off
  /cron              list cron jobs
  /plugins           list plugins
  /mcp               list MCP servers
  /plan <task>       break a long task into a checklist goal
  /goals             list goals
  /a2a <topic>       run a discussion between two agents
  /briefing          compose and send the daily briefing
  /setup             reconfigure provider / device
  /usage             show quick stats
  /exit, /quit       leave
"""


C = {
    "cyan": "\033[1;36m", "yellow": "\033[1;33m", "green": "\033[1;32m",
    "red": "\033[1;31m", "dim": "\033[2m", "reset": "\033[0m",
}


def _c(color, text):
    return "%s%s%s" % (C.get(color, ""), text, C["reset"])


def run_cli(cfg):
    config.ensure_dirs()
    agent = Agent(cfg)
    session_id = agent._ensure_session()
    stream_mode = bool(cfg.get("features", {}).get("cli_streaming", True))

    print(BANNER)
    print(_c("cyan", "Provider: %s (%s) | Device: %s | Session #%s" % (
        cfg["provider"].get("name") or "none",
        cfg["provider"].get("model") or "none",
        cfg.get("device") or "?",
        session_id,
    )))
    print("Type /help for commands. Empty line + Enter sends nothing.")
    print("-" * 60)

    cron_thread, cron_stop = cron.start_scheduler(cfg, lambda: Agent(cfg))

    while True:
        try:
            line = input(_c("cyan", "You>") + " ").strip()
        except (KeyboardInterrupt, EOFError):
            print("\nBye!")
            cron_stop.set()
            agent.close()
            return

        if not line:
            continue

        if line.startswith("/"):
            handled = _handle_command(agent, session_id, line)
            if handled == "EXIT":
                agent.close()
                return
            if isinstance(handled, tuple):
                if handled[0] == "NEW_SESSION":
                    session_id = handled[1]
                    continue
                if handled[0] == "TOGGLE_STREAM":
                    stream_mode = not stream_mode
                    print("Streaming:", "ON" if stream_mode else "OFF")
                    continue
            continue

        print(_c("yellow", "Maygent>"))
        try:
            if stream_mode:
                _stream_answer(agent, line)
            else:
                answer = agent.chat(line, session_id=session_id)
                print(answer)
        except Exception as e:
            print("Error: %s" % e)
        print("-" * 60)


def _stream_answer(agent, user_message):
    """Print a token-by-token streaming completion (quick mode, no tools)."""
    started = False
    def on_token(tok):
        nonlocal started
        if not started:
            started = True
        sys.stdout.write(tok)
        sys.stdout.flush()
    agent.stream(user_message, on_token)
    if not started:
        print("(no reply)")
    else:
        print()


def _handle_command(agent, session_id, line):
    parts = line.split(None, 1)
    cmd = parts[0].lower()
    arg = parts[1] if len(parts) > 1 else ""

    if cmd in ("/exit", "/quit", "/q"):
        return "EXIT"
    if cmd == "/help":
        print(HELP)
    elif cmd == "/new":
        sid = agent.new_session(arg or None)
        print("New session #%s started." % sid)
        return ("NEW_SESSION", sid)
    elif cmd == "/model":
        p = agent.cfg.get("provider", {})
        print("Provider: %s\nBase URL: %s\nModel: %s\nAPI type: %s" % (
            p.get("name"), p.get("base_url"), p.get("model"), p.get("api_type"),
        ))
    elif cmd == "/skills":
        skills = agent.skills.list_skills()
        for s in skills:
            print("- %s: %s" % (s["name"], s["description"] or s["title"]))
        if not skills:
            print("No skills installed.")
    elif cmd == "/memory":
        facts = agent.memory.list_facts()
        if facts:
            for f in facts:
                print("- %s" % f["content"])
        else:
            print("Memory is empty.")
    elif cmd == "/search":
        if not arg:
            print("Usage: /search <query>")
        else:
            rows = agent.memory.search_messages(arg)
            for r in rows:
                print("[%s] %s: %s" % (r["session_id"], r["role"], r["content"][:120]))
            if not rows:
                print("No matches.")
    elif cmd == "/save":
        _export_session(agent, session_id, arg)
    elif cmd == "/stream":
        # toggles runtime streaming for this CLI session
        return ("TOGGLE_STREAM", None)
    elif cmd == "/settings":
        _print_settings(agent.cfg)
    elif cmd == "/set":
        _set_config(agent, arg)
    elif cmd == "/toggle":
        _toggle_config(agent, arg)
    elif cmd == "/usage":
        msgs = agent.memory.conn.execute("SELECT COUNT(*) AS n FROM messages").fetchone()
        sessions = agent.memory.conn.execute("SELECT COUNT(*) AS n FROM sessions").fetchone()
        facts = agent.memory.conn.execute("SELECT COUNT(*) AS n FROM memory").fetchone()
        u = agent.get_usage()
        print("Sessions: %s | Messages: %s | Facts: %s" % (
            sessions["n"], msgs["n"], facts["n"],
        ))
        print("Tokens used: %s prompt | %s completion | %s total" % (
            u["prompt_tokens"], u["completion_tokens"], u["total_tokens"],
        ))
    elif cmd == "/sessions":
        for sess in agent.memory.list_sessions(limit=20):
            marker = " <-- current" if sess["id"] == session_id else ""
            print("#%s  %s%s" % (sess["id"], sess.get("title") or "New chat", marker))
    elif cmd == "/retry":
        print(_c("yellow", "Maygent>"))
        try:
            answer = agent.retry(session_id)
            print(answer)
        except Exception as e:
            print("Error: %s" % e)
        print("-" * 60)
    elif cmd == "/undo":
        print(agent.undo(session_id))
    elif cmd == "/resume":
        if not arg:
            print("Usage: /resume <id>")
        else:
            try:
                sid = int(arg)
                sessions = {x["id"] for x in agent.memory.list_sessions(limit=200)}
                if sid not in sessions:
                    print("Session #%s not found." % sid)
                else:
                    print("Switched to session #%s" % sid)
                    return ("NEW_SESSION", sid)
            except ValueError:
                print("Invalid id: %s" % arg)
    elif cmd == "/export":
        filename = arg or ("maygent-backup-%s.json" % __import__("time").strftime("%Y%m%d-%H%M%S"))
        try:
            with open(filename, "w", encoding="utf-8") as f:
                f.write(agent.memory.export_all())
            print("Backup saved to %s" % os.path.abspath(filename))
        except OSError as e:
            print("Export failed: %s" % e)
    elif cmd == "/cron":
        from core import cron
        jobs = cron.list_jobs()
        if not jobs:
            print("No cron jobs.")
        for j in jobs:
            print("- [%s] enabled=%s every=%s daily_at=%s task=%s"
                  % (j["id"], j.get("enabled"), j.get("every_minutes"), j.get("daily_at"), j.get("task", "")[:60]))
    elif cmd == "/plugins":
        from core import plugins
        names = plugins.list_plugins()
        print("Plugins: " + (", ".join(names) if names else "none"))
        print("Create plugins in: %s" % plugins.PLUGINS_DIR)
    elif cmd == "/mcp":
        servers = agent.cfg.get("mcp_servers", {}) or {}
        if not servers:
            print("No MCP servers configured. Add them in config.json -> mcp_servers.")
        for name, sc in servers.items():
            kind = "stdio" if "command" in sc else "http"
            target = sc.get("command") or sc.get("url")
            print("- %s (%s): %s" % (name, kind, target))
    elif cmd == "/plan":
        _plan_goal(agent, arg)
    elif cmd == "/goals":
        _list_goals(agent)
    elif cmd == "/a2a":
        _run_a2a(agent, arg)
    elif cmd == "/briefing":
        _run_briefing(agent)
    elif cmd == "/setup":
        if provider_setup.setup_provider(agent.cfg):
            print("Provider updated. Restart the chat or use /model to verify.")
    else:
        print("Unknown command: %s" % cmd)
        print("Type /help for the command list.")
    return None


def _print_settings(cfg):
    f = cfg.get("features", {})
    print("Feature flags:")
    print("  auto_memory          : %s (every %s turns)" % (f.get("auto_memory"), f.get("auto_memory_every")))
    print("  auto_skills          : %s (min tools: %s)" % (f.get("auto_skills"), f.get("auto_skills_min_tools")))
    print("  cli_streaming        : %s" % f.get("cli_streaming"))
    print("  browser              : %s" % f.get("browser"))
    print("  github.enabled       : %s" % (f.get("github", {}) or {}).get("enabled"))
    print("  telegram.enabled     : %s" % (f.get("telegram", {}) or {}).get("enabled"))
    print("  session_search       : %s (top %s)" % (f.get("session_search"), f.get("session_search_top")))
    print("  compress             : %s (threshold %s)" % (f.get("compress"), f.get("compress_threshold")))
    print("  subagents            : %s (max %s)" % (f.get("subagents"), f.get("subagents_max")))
    print("  mcp                  : %s" % f.get("mcp"))
    print("  cron                 : %s" % f.get("cron"))
    print("  plugins              : %s" % f.get("plugins"))
    print("  embeddings           : %s" % f.get("embeddings"))
    print("  history              : %s" % f.get("history"))
    print("  routing              : %s" % f.get("routing"))
    print("  goals                : %s" % f.get("goals"))
    print("  a2a                  : %s" % f.get("a2a"))
    print("  trajectory           : %s" % f.get("trajectory"))
    print("  api_server           : %s" % f.get("api_server"))
    print("  notifications        : %s (%s)" % (f.get("notifications"), (cfg.get("notifications", {}) or {}).get("channel")))
    print("  briefing             : %s" % f.get("briefing"))
    print("  documents            : %s" % f.get("documents"))
    print("  memory_graph         : %s" % f.get("memory_graph"))
    print("Config file:", config.CONFIG_PATH)


def _set_config(agent, arg):
    parts = arg.split(None, 1)
    if len(parts) < 2:
        print("Usage: /set <key> <value>  (e.g. /set auto_memory false, /set github.token ghp_xxx)")
        return
    key, value = parts
    # bare feature names and integrations go under "features"
    feat_keys = {"auto_memory", "auto_skills", "auto_memory_every", "auto_skills_min_tools",
                 "cli_streaming", "browser"}
    if key in feat_keys:
        key = "features." + key
    elif key.startswith("github.") or key.startswith("telegram."):
        key = "features." + key
    try:
        _set_dotted(agent.cfg, key, _parse_value(value))
        config.save_config(agent.cfg)
        print("Set %s = %s" % (key, value))
    except Exception as e:
        print("Failed to set: %s" % e)


def _toggle_config(agent, arg):
    if not arg:
        print("Usage: /toggle <feature>  (e.g. /toggle auto_memory)")
        return
    feat = agent.cfg.get("features", {})
    if arg in feat and isinstance(feat[arg], bool):
        feat[arg] = not feat[arg]
        config.save_config(agent.cfg)
        print("%s is now %s" % (arg, feat[arg]))
    else:
        print("Unknown boolean feature: %s" % arg)
        print("Available: auto_memory, auto_skills, cli_streaming, browser")


def _parse_value(s):
    s = s.strip()
    if s.lower() in ("true", "yes", "on"):
        return True
    if s.lower() in ("false", "no", "off"):
        return False
    try:
        return int(s)
    except ValueError:
        pass
    return s


def _set_dotted(cfg, key, value):
    parts = key.split(".")
    node = cfg
    for p in parts[:-1]:
        if p not in node:
            node[p] = {}
        node = node[p]
    node[parts[-1]] = value


def _export_session(agent, session_id, arg):
    fmt = "md"
    filename = None
    if arg:
        pieces = arg.split()
        if pieces[0] in ("md", "html", "json"):
            fmt = pieces[0]
            if len(pieces) > 1:
                filename = pieces[1]
        else:
            filename = pieces[0]

    history = agent.memory.get_messages(session_id, limit=10000)
    if not filename:
        stamp = time.strftime("%Y%m%d-%H%M%S")
        filename = "session-%s.%s" % (stamp, fmt if fmt != "json" else "json")

    try:
        os.makedirs(os.path.dirname(os.path.abspath(filename)) or ".", exist_ok=True)
        if fmt == "json":
            with open(filename, "w", encoding="utf-8") as f:
                json.dump(history, f, indent=2, ensure_ascii=False)
        elif fmt == "html":
            html = "<html><head><meta charset='utf-8'><title>Session</title></head><body>\n"
            for m in history:
                role = m["role"]
                content = (m["content"] or "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                html += "<p><b>%s:</b></p><pre>%s</pre>\n" % (role, content)
            html += "</body></html>"
            with open(filename, "w", encoding="utf-8") as f:
                f.write(html)
        else:
            with open(filename, "w", encoding="utf-8") as f:
                for m in history:
                    f.write("## %s\n\n%s\n\n" % (m["role"], m["content"] or ""))
        print("Session exported to %s" % os.path.abspath(filename))
    except OSError as e:
        print("Export failed: %s" % e)



def _plan_goal(agent, arg):
    if not arg:
        print("Usage: /plan <task>")
        return
    import json as _json
    from core import llm
    try:
        result = llm.chat(
            agent.cfg,
            [
                {"role": "system", "content": "Break the task into a JSON list of 3-8 checklist steps. Return ONLY a JSON array of strings."},
                {"role": "user", "content": arg},
            ],
            tools=None, max_tokens=400,
        )
        raw = (result.get("text") or "").strip()
        start, end = raw.find("["), raw.rfind("]")
        steps = _json.loads(raw[start:end + 1]) if start != -1 and end > start else []
    except Exception as e:
        print("Plan failed: %s" % e)
        return
    if not steps:
        print("Could not build a plan.")
        return
    gid = agent.memory.add_goal(arg, steps)
    print("Goal #%s created:" % gid)
    for i, st in enumerate(steps):
        print("  [%d] %s" % (i, st))


def _list_goals(agent):
    goals = agent.memory.list_goals()
    if not goals:
        print("No goals.")
        return
    for g in goals:
        done = sum(1 for st in g["steps"] if st.startswith("[x] "))
        print("#%s [%s] %s (%d/%d)" % (g["id"], g["status"], g["title"], done, len(g["steps"])))
        for i, st in enumerate(g["steps"]):
            print("    [%d] %s" % (i, st))


def _run_a2a(agent, arg):
    if not arg:
        print("Usage: /a2a <topic> [turns]")
        return
    parts = arg.rsplit(" ", 1)
    topic = arg
    turns = 4
    if len(parts) == 2 and parts[1].isdigit():
        topic = parts[0]
        turns = int(parts[1])
    print("Running A2A discussion...")
    from core import a2a
    log = a2a.run_a2a(agent.cfg, topic, turns=turns)
    print("A2A run %s" % log["id"])
    for m in log["messages"]:
        print("[%s] %s" % (m["agent"], m["text"][:160]))


def _run_briefing(agent):
    print("Composing briefing...")
    from core import llm, notify
    today = __import__("time").strftime("%Y-%m-%d")
    try:
        result = llm.chat(
            agent.cfg,
            [
                {"role": "system", "content": "Compose a short daily briefing: priorities, ideas, and one piece of advice. Plain text, under 150 words."},
                {"role": "user", "content": "Today is " + today},
            ],
            tools=None, max_tokens=400,
        )
        text = (result.get("text") or "").strip()
    except llm.LLMError as e:
        print("Briefing failed: %s" % e)
        return
    print(text)
    status = notify.send_notification(agent.cfg, "Daily briefing %s:\n\n%s" % (today, text))
    print("(delivered: %s)" % status)
