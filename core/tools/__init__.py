"""Tool registry: JSON schemas for the LLM + dispatcher.

Each tool is registered with:
  * name, description, parameters (JSON schema)
  * a handler(ctx, **args) -> str
"""
import json

from . import files, terminal, web, browser, github, memory_tool, skill_tool, documents

MAX_OUTPUT = 6000


class ToolContext:
    """Holds shared services passed to tools."""

    def __init__(self, memory=None, skills=None, cfg=None):
        self.memory = memory
        self.skills = skills
        self.cfg = cfg


TOOL_DEFS = [
    {
        "name": "read_file",
        "description": "Read a numbered text file or list a directory. offset starts at 1; negative offset counts from the end.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "File path or directory path"},
                "offset": {"type": "integer", "description": "First line to show (default 1)"},
                "limit": {"type": "integer", "description": "Max lines (default 200)"},
            },
            "required": ["path"],
        },
    },
    {
        "name": "write_file",
        "description": "Write content to a file, replacing existing content. Creates parent directories.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "File path"},
                "content": {"type": "string", "description": "Full file content"},
            },
            "required": ["path", "content"],
        },
    },
    {
        "name": "search_files",
        "description": "Search file names and contents (case-insensitive).",
        "parameters": {
            "type": "object",
            "properties": {
                "query": {"type": "string", "description": "Search keyword"},
                "path": {"type": "string", "description": "Directory to search (default project root)"},
                "file_pattern": {"type": "string", "description": "e.g. '*.py' or '*'"},
            },
            "required": ["query"],
        },
    },
    {
        "name": "file_info",
        "description": "Show size, modified time and type of a file or directory.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "Path to inspect"},
            },
            "required": ["path"],
        },
    },
    {
        "name": "list_dir",
        "description": "List directory entries with sizes.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "Directory path"},
                "limit": {"type": "integer", "description": "Max entries (default 200)"},
            },
            "required": ["path"],
        },
    },
    {
        "name": "patch",
        "description": "Replace the first exact occurrence of `find` with `replace` in a file.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string"},
                "find": {"type": "string"},
                "replace": {"type": "string"},
            },
            "required": ["path", "find", "replace"],
        },
    },
    {
        "name": "terminal",
        "description": "Execute a shell command in the project root. Filesystem persists between calls. Dangerous commands (rm -rf, dd, mkfs...) require confirm='yes'.",
        "parameters": {
            "type": "object",
            "properties": {
                "command": {"type": "string", "description": "Shell command"},
                "timeout": {"type": "integer", "description": "Seconds (default 30)"},
                "confirm": {"type": "string", "description": "Set 'yes' to run a dangerous command the user approved"},
            },
            "required": ["command"],
        },
    },
    {
        "name": "process_manage",
        "description": "List or kill background processes.",
        "parameters": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "description": "'list' or 'kill'"},
                "pid": {"type": "integer", "description": "Process id to kill"},
            },
            "required": ["action"],
        },
    },
    {
        "name": "web_search",
        "description": "Search the web and return title, URL and snippet for each result.",
        "parameters": {
            "type": "object",
            "properties": {
                "query": {"type": "string"},
                "limit": {"type": "integer", "description": "Max results (default 5)"},
            },
            "required": ["query"],
        },
    },
    {
        "name": "web_extract",
        "description": "Fetch a web page URL and return cleaned text content.",
        "parameters": {
            "type": "object",
            "properties": {
                "url": {"type": "string", "description": "http/https URL"},
            },
            "required": ["url"],
        },
    },
    {
        "name": "browser",
        "description": "Lightweight browser: open a URL and return cleaned text plus links. Actions: open | links | text.",
        "parameters": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "enum": ["open", "links", "text"]},
                "url": {"type": "string", "description": "http/https URL"},
            },
            "required": ["url"],
        },
    },
    {
        "name": "github",
        "description": "GitHub integration: list_repos, search_repos, get_file, create_issue. Requires a GitHub token in settings.",
        "parameters": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "enum": ["list_repos", "search_repos", "get_file", "create_issue"]},
                "repo": {"type": "string", "description": "owner/name for get_file / create_issue"},
                "path": {"type": "string", "description": "file path for get_file"},
                "query": {"type": "string", "description": "search query for search_repos"},
                "title": {"type": "string", "description": "issue title"},
                "body": {"type": "string", "description": "issue body"},
            },
            "required": ["action"],
        },
    },
    {
        "name": "memory",
        "description": "Save important facts to persistent memory that survives across sessions. Use action 'save', 'list', or 'search'.",
        "parameters": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "enum": ["save", "list", "search"]},
                "content": {"type": "string", "description": "Fact to save (for action='save')"},
                "query": {"type": "string", "description": "Keyword (for action='search')"},
            },
            "required": ["action"],
        },
    },
    {
        "name": "skills_list",
        "description": "List available skills (name + description).",
        "parameters": {"type": "object", "properties": {}, "required": []},
    },
    {
        "name": "skill_view",
        "description": "Load a skill's full content by name.",
        "parameters": {
            "type": "object",
            "properties": {"name": {"type": "string"}},
            "required": ["name"],
        },
    },
    {
        "name": "skill_manage",
        "description": "Create, update or delete a skill (procedural memory).",
        "parameters": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "enum": ["create", "update", "delete"]},
                "name": {"type": "string"},
                "description": {"type": "string"},
                "body": {"type": "string"},
            },
            "required": ["action", "name"],
        },
    },
    {
        "name": "read_document",
        "description": "Read a document file: PDF, DOCX, XLSX, CSV, TXT, MD. Returns extracted text or table rows.",
        "parameters": {
            "type": "object",
            "properties": {
                "path": {"type": "string", "description": "Path to the document"},
                "limit": {"type": "integer", "description": "Max chars (default 4000)"},
            },
            "required": ["path"],
        },
    },
    {
        "name": "goal_manage",
        "description": "Goal planner for long tasks with checklist steps. action: add | list | complete | remove | progress.",
        "parameters": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "enum": ["add", "list", "complete", "remove", "progress"]},
                "title": {"type": "string", "description": "Goal title (for add)"},
                "steps": {"type": "array", "items": {"type": "string"}, "description": "Checklist steps (for add)"},
                "goal_id": {"type": "integer", "description": "Goal id (for complete/remove/progress)"},
                "step_index": {"type": "integer", "description": "Step index to mark done (for progress)"},
            },
            "required": ["action"],
        },
    },
    {
        "name": "a2a_run",
        "description": "Run a discussion between two agents about a topic. They exchange ideas and reach a conclusion. The interaction is logged and visible in the Tree page.",
        "parameters": {
            "type": "object",
            "properties": {
                "topic": {"type": "string", "description": "What the agents should discuss"},
                "turns": {"type": "integer", "description": "Number of exchanges (default 4)"},
            },
            "required": ["topic"],
        },
    },
    {
        "name": "session_search",
        "description": "Search past sessions/messages for relevant context.",
        "parameters": {
            "type": "object",
            "properties": {
                "query": {"type": "string", "description": "Search keywords"},
                "limit": {"type": "integer", "description": "Max results (default 5)"},
            },
            "required": ["query"],
        },
    },
    {
        "name": "delegate_task",
        "description": "Spawn isolated subagents to work on tasks in parallel. Returns each subagent's final answer. Use for independent multi-part work.",
        "parameters": {
            "type": "object",
            "properties": {
                "tasks": {
                    "type": "array",
                    "items": {"type": "string"},
                    "description": "Task strings, one per subagent",
                },
            },
            "required": ["tasks"],
        },
    },
    {
        "name": "cronjob_manage",
        "description": "Manage scheduled tasks. action: create | list | remove | pause | resume | run.",
        "parameters": {
            "type": "object",
            "properties": {
                "action": {"type": "string", "enum": ["create", "list", "remove", "pause", "resume", "run"]},
                "task": {"type": "string", "description": "Task text (for create)"},
                "every_minutes": {"type": "integer", "description": "Repeat every N minutes (for create)"},
                "daily_at": {"type": "string", "description": "Daily time 'HH:MM' (for create)"},
                "job_id": {"type": "string", "description": "Job id (for remove/pause/resume/run)"},
            },
            "required": ["action"],
        },
    },
]

# Dynamic tools registered at runtime (MCP servers, plugins).
DYNAMIC_HANDLERS = {}


def register_tool(schema, handler):
    """Register a dynamic tool at runtime (used by MCP + plugins)."""
    name = schema.get("name")
    TOOL_DEFS.append(schema)
    DYNAMIC_HANDLERS[name] = handler
    return name


# Tools that can be switched off in config.json -> features.
FEATURE_GATED = {
    "browser": "browser",
    "github": "github",
    "delegate_task": "subagents",
    "cronjob_manage": "cron",
    "read_document": "documents",
    "goal_manage": "goals",
    "a2a_run": "a2a",
}


def get_tool_schemas(cfg=None):
    """Return tool schemas, filtering feature-gated tools when cfg is given."""
    if not cfg:
        return TOOL_DEFS
    features_cfg = cfg.get("features", {})
    out = []
    for t in TOOL_DEFS:
        gate = FEATURE_GATED.get(t["name"])
        if gate:
            if gate == "github":
                gh = features_cfg.get("github", {}) or {}
                if not gh.get("enabled"):
                    continue
            elif gate == "browser":
                if not features_cfg.get("browser", True):
                    continue
            else:
                # boolean feature flag
                if not features_cfg.get(gate, True):
                    continue
        out.append(t)
    return out


def execute_tool(name, args, ctx):
    """Execute a tool by name. Returns a string result."""
    args = args or {}
    try:
        if name in DYNAMIC_HANDLERS:
            return DYNAMIC_HANDLERS[name](args)
        if name == "session_search":
            if ctx and ctx.memory:
                rows = ctx.memory.search_messages(
                    args.get("query", ""), args.get("limit", 5)
                )
                if not rows:
                    return "No past messages match."
                return "Past messages:\n" + "\n".join(
                    "[%s] %s: %s" % (r["session_id"], r["role"], r["content"][:200])
                    for r in rows
                )
            return "Memory unavailable."
        if name == "delegate_task":
            if ctx and ctx.cfg:
                from .. import subagents
                tasks = args.get("tasks") or []
                if not tasks:
                    return "No tasks provided."
                maxw = (ctx.cfg.get("features", {}) or {}).get("subagents_max", 4)
                results = subagents.delegate_tasks(ctx.cfg, tasks, max_workers=maxw)
                return "Subagents completed:\n" + "\n".join(
                    "- %s -> %s" % (r["name"], (r["result"] or "")[:300])
                    for r in results
                )
            return "Subagents unavailable."
        if name == "cronjob_manage":
            if ctx and ctx.cfg:
                from .. import cron
                return _cronjob_tool(cron, args)
            return "Cron unavailable."
        if name == "read_document":
            return documents.read_document(args.get("path", ""), args.get("limit", 4000))
        if name == "goal_manage":
            if ctx and ctx.memory:
                return _goal_tool(ctx.memory, args)
            return "Goals unavailable."
        if name == "a2a_run":
            if ctx and ctx.cfg:
                from .. import a2a
                topic = args.get("topic", "")
                if not topic:
                    return "Provide a topic for the agents to discuss."
                log = a2a.run_a2a(ctx.cfg, topic, turns=args.get("turns", 4))
                return "A2A run %s completed with %s messages.\nFinal exchange:\n%s" % (
                    log["id"], len(log["messages"]),
                    "\n".join("- %s: %s" % (m["agent"], m["text"][:200]) for m in log["messages"][-4:]),
                )
            return "A2A unavailable."
        if name == "read_file":
            return files.read_file(args.get("path", ""), args.get("offset"), args.get("limit"))
        if name == "write_file":
            return files.write_file(args.get("path", ""), args.get("content", ""))
        if name == "file_info":
            return files.file_info(args.get("path", ""))
        if name == "list_dir":
            return files.list_dir(args.get("path", ""), args.get("limit", 200))
        if name == "search_files":
            return files.search_files(
                args.get("query", ""), args.get("path", ""), args.get("file_pattern", "*")
            )
        if name == "patch":
            return files.patch(args.get("path", ""), args.get("find", ""), args.get("replace", ""))
        if name == "terminal":
            allow = False
            if ctx and ctx.cfg:
                allow = not (ctx.cfg.get("features", {}) or {}).get("safety_confirm", True)
            return terminal.terminal(
                args.get("command", ""), args.get("timeout", 30),
                confirm=args.get("confirm"), allow_dangerous=allow,
            )
        if name == "process_manage":
            return terminal.process_manage(args.get("action", "list"), args.get("pid"))
        if name == "web_search":
            return web.web_search(args.get("query", ""), args.get("limit", 5))
        if name == "web_extract":
            return web.web_extract(args.get("url", ""))
        if name == "browser":
            return browser.browser(args.get("action", "open"), args.get("url", ""))
        if name == "github":
            if ctx and ctx.cfg:
                return github.github(
                    ctx.cfg, args.get("action"), args.get("repo"), args.get("path"),
                    args.get("query"), args.get("title"), args.get("body"),
                )
            return "GitHub configuration unavailable."
        if name == "memory":
            if ctx and ctx.memory:
                return memory_tool.memory(ctx.memory, args.get("action"), args.get("content"), args.get("query"))
            return "Memory service unavailable."
        if name == "skills_list":
            if ctx and ctx.skills:
                return skill_tool.skills_list(ctx.skills)
            return "Skills service unavailable."
        if name == "skill_view":
            if ctx and ctx.skills:
                return skill_tool.skill_view(ctx.skills, args.get("name", ""))
            return "Skills service unavailable."
        if name == "skill_manage":
            if ctx and ctx.skills:
                return skill_tool.skill_manage(
                    ctx.skills,
                    args.get("action"),
                    args.get("name"),
                    args.get("description"),
                    args.get("body"),
                )
            return "Skills service unavailable."
        return "Unknown tool: %s" % name
    except Exception as e:
        return "Tool %s failed: %s" % (name, e)



def _cronjob_tool(cron, args):
    action = (args.get("action") or "").lower()
    if action == "create":
        if not args.get("task"):
            return "Usage: cronjob_manage(action='create', task='...', every_minutes=N | daily_at='HH:MM')"
        job = cron.add_job(
            args.get("task"),
            every_minutes=args.get("every_minutes"),
            daily_at=args.get("daily_at"),
        )
        return "Cron job created: %s" % job["id"]
    if action == "list":
        jobs = cron.list_jobs()
        if not jobs:
            return "No cron jobs."
        return "Cron jobs:\n" + "\n".join(
            "- [%s] enabled=%s every_minutes=%s daily_at=%s last_run=%s task=%s"
            % (j["id"], j.get("enabled"), j.get("every_minutes"), j.get("daily_at"),
               j.get("last_run"), j.get("task", "")[:80])
            for j in jobs
        )
    if action in ("remove", "pause", "resume", "run"):
        job_id = args.get("job_id")
        if not job_id:
            return "Usage: cronjob_manage(action='%s', job_id='...')" % action
        if action == "remove":
            cron.remove_job(job_id)
            return "Cron job removed: %s" % job_id
        if action == "pause":
            cron.set_job_enabled(job_id, False)
            return "Cron job paused: %s" % job_id
        if action == "resume":
            cron.set_job_enabled(job_id, True)
            return "Cron job resumed: %s" % job_id
        if action == "run":
            jobs = [j for j in cron.list_jobs() if j["id"] == job_id]
            if not jobs:
                return "Cron job not found: %s" % job_id
            # run synchronously without an agent (caller should provide one)
            return "Run requested for %s (run it from the scheduler)" % job_id
    return "Unknown cron action '%s'." % action



def _goal_tool(memory, args):
    action = (args.get("action") or "").lower()
    if action == "add":
        title = args.get("title", "")
        if not title:
            return "Usage: goal_manage(action='add', title='...', steps=[...])"
        gid = memory.add_goal(title, args.get("steps") or [])
        return "Goal #%s created: %s" % (gid, title)
    if action == "list":
        goals = memory.list_goals()
        if not goals:
            return "No goals."
        return "Goals:\n" + "\n".join(
            "[#%s %s] %s - %s steps" % (g["id"], g["status"], g["title"], len(g["steps"]))
            for g in goals
        )
    if action in ("complete", "remove", "progress"):
        gid = args.get("goal_id")
        if gid is None:
            return "Usage: goal_manage(action='%s', goal_id=...)" % action
        if action == "complete":
            memory.update_goal(gid, status="done")
            return "Goal #%s marked done." % gid
        if action == "remove":
            memory.remove_goal(gid)
            return "Goal #%s removed." % gid
        if action == "progress":
            goals = [g for g in memory.list_goals() if g["id"] == gid]
            if not goals:
                return "Goal not found: %s" % gid
            goal = goals[0]
            idx = args.get("step_index")
            if idx is None:
                return "Steps:\n" + "\n".join("- [%d] %s" % (i, st) for i, st in enumerate(goal["steps"]))
            if 0 <= idx < len(goal["steps"]):
                step = goal["steps"][idx]
                if step.startswith("[x] "):
                    return "Step already done."
                goal["steps"][idx] = "[x] " + step
                memory.update_goal(gid, steps=goal["steps"])
                return "Step %d marked done." % idx
            return "Invalid step_index."
    return "Unknown goal action '%s'." % action
