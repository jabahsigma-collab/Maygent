"""Configuration handling for Maygent.

config.json lives in the project root (one directory above core/).
"""
import json
import os

def _env(name, default):
    """Environment override (used on Android where the APK is read-only)."""
    return os.environ.get(name) or default

CORE_DIR = os.path.dirname(os.path.abspath(__file__))
PROJECT_ROOT = _env("MAYGENT_HOME", os.path.dirname(CORE_DIR))
CONFIG_PATH = _env("MAYGENT_CONFIG", os.path.join(PROJECT_ROOT, "config.json"))
DATA_DIR = _env("MAYGENT_DATA", os.path.join(PROJECT_ROOT, "data"))
SKILLS_DIR = _env("MAYGENT_SKILLS", os.path.join(PROJECT_ROOT, "skills"))

DEFAULT_CONFIG = {
    "provider": {
        "name": "",
        "base_url": "",
        "api_key": "",
        "model": "",
        "api_type": "openai-compatible",  # or "anthropic"
    },
    "device": "",  # "terminal" | "pc" | "phone" | "telegram"
    "web": {"host": "127.0.0.1", "port": 8765},
    "memory": {"db": os.path.join("data", "history.db")},
    "agent": {"max_iterations": 8, "max_tokens": 2000},
    "features": {
        "auto_memory": True,       # automatically extract & store facts from chats
        "auto_memory_every": 3,    # run auto-memory every N user turns (not every time)
        "auto_skills": True,       # automatically create a skill after complex tasks
        "auto_skills_min_tools": 2,  # min tool calls in a turn to trigger skill creation
        "cli_streaming": True,     # stream answers token-by-token in the terminal
        "browser": True,           # enable the browser tool
        "github": {"enabled": False, "token": ""},
        "telegram": {"enabled": False, "token": ""},
        "session_search": True,    # search past sessions and inject relevant context
        "session_search_top": 3,   # how many past messages to inject
        "compress": True,          # auto-summarize long conversations
        "compress_threshold": 20,  # messages in history before compressing
        "subagents": True,         # allow delegate_task (spawn subagents)
        "subagents_max": 4,        # max parallel subagents per turn
        "mcp": True,               # enable MCP client (connect MCP servers)
        "cron": True,              # enable the cron scheduler
        "plugins": True,           # load plugins from the plugins/ folder
        "embeddings": True,        # semantic memory search (uses provider embeddings)
        "history": True,           # web history page (past sessions)
        "routing": False,          # model routing: cheap model for simple asks, powerful for complex
        "goals": True,             # goal planner (long tasks with checklist steps)
        "a2a": True,               # agent-to-agent conversations
        "trajectory": True,        # log every agent step for future training
        "api_server": True,        # REST API /api/v1/* for external programs
        "notifications": False,    # notify after cron jobs run
        "briefing": True,          # daily briefing composer
        "documents": True,         # read PDF / DOCX / CSV / XLSX files
        "memory_graph": True,      # visualize memory facts and their connections
        "safety_confirm": True,    # ask confirmation before dangerous shell commands
    },
    "routing": {
        "simple_model": "",        # cheap model for simple questions
        "complex_model": "",       # powerful model for complex tasks
        "complex_keywords": ["code", "fix", "error", "analyze", "refactor", "optimize", "debug", "database", "security", "review", "design", "plan"],
    },
    "notifications": {
        "channel": "log",          # log | telegram | discord | slack | whatsapp | email
        "telegram_chat_id": "",
        "discord_webhook": "",
        "slack_webhook": "",
        "whatsapp_phone": "",      # phone number for callmebot (WhatsApp)
        "email": {"smtp_host": "", "smtp_port": 587, "user": "", "password": "", "to": ""},
    },
    "mcp_servers": {},   # name -> {command, args} (stdio) or {url} (SSE)
    "cron_jobs": [],     # list of cron job dicts
}

PRESETS = {
    "1": {
        "name": "openrouter",
        "label": "OpenRouter",
        "base_url": "https://openrouter.ai/api/v1",
        "api_type": "openai-compatible",
        "default_model": "meta-llama/llama-3.1-8b-instruct",
    },
    "2": {
        "name": "openai",
        "label": "OpenAI",
        "base_url": "https://api.openai.com/v1",
        "api_type": "openai-compatible",
        "default_model": "gpt-4o-mini",
    },
    "3": {
        "name": "anthropic",
        "label": "Anthropic",
        "base_url": "https://api.anthropic.com",
        "api_type": "anthropic",
        "default_model": "claude-3-5-haiku-latest",
    },
    "4": {
        "name": "ollama",
        "label": "Ollama (local)",
        "base_url": "http://localhost:11434/v1",
        "api_type": "openai-compatible",
        "default_model": "llama3.2",
    },
    "5": {
        "name": "custom",
        "label": "Custom (enter your own URL + API key)",
        "base_url": "",
        "api_type": "openai-compatible",
        "default_model": "",
    },
}


def ensure_dirs():
    """Create runtime directories if they do not exist."""
    os.makedirs(DATA_DIR, exist_ok=True)
    os.makedirs(os.path.join(DATA_DIR, "logs"), exist_ok=True)
    os.makedirs(SKILLS_DIR, exist_ok=True)


def load_config():
    """Load config.json, merging with defaults. Returns a dict."""
    cfg = json.loads(json.dumps(DEFAULT_CONFIG))  # deep copy of defaults
    if os.path.exists(CONFIG_PATH):
        try:
            with open(CONFIG_PATH, "r", encoding="utf-8") as f:
                user_cfg = json.load(f)
            _deep_merge(cfg, user_cfg)
        except Exception as e:
            print(f"[config] warning: could not read config.json: {e}")
    return cfg


def save_config(cfg):
    """Save config dict to config.json."""
    ensure_dirs()
    with open(CONFIG_PATH, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2, ensure_ascii=False)
    return CONFIG_PATH


def _deep_merge(base, override):
    """Recursively merge override dict into base dict (in place)."""
    for key, value in override.items():
        if isinstance(value, dict) and isinstance(base.get(key), dict):
            _deep_merge(base[key], value)
        else:
            base[key] = value


def provider_configured(cfg):
    """True when a provider base_url and model are set."""
    p = cfg.get("provider", {})
    return bool(p.get("base_url") and p.get("model"))


def db_path(cfg):
    """Absolute path to the SQLite database."""
    rel = cfg.get("memory", {}).get("db") or DEFAULT_CONFIG["memory"]["db"]
    if os.path.isabs(rel):
        return rel
    return os.path.join(PROJECT_ROOT, rel)


def feature(cfg, name, default=None):
    """Read a feature flag from config."""
    return cfg.get("features", {}).get(name, default)


def get_dotted(cfg, key):
    """Read a value using dot notation, e.g. 'features.auto_memory'."""
    node = cfg
    for part in key.split("."):
        if not isinstance(node, dict) or part not in node:
            return None
        node = node[part]
    return node


def set_feature(cfg, name, value):
    """Set a feature flag in features."""
    cfg.setdefault("features", {})[name] = value
    return cfg


def toggle_feature(cfg, name):
    """Flip a boolean feature. Returns the new value."""
    features_cfg = cfg.setdefault("features", {})
    new_value = not bool(features_cfg.get(name))
    features_cfg[name] = new_value
    save_config(cfg)
    return new_value


def list_features(cfg):
    """Return sorted feature names."""
    return sorted(cfg.get("features", {}).keys())


def set_dotted(cfg, key, value):
    """Set a value using dot notation, creating dicts as needed."""
    parts = key.split(".")
    node = cfg
    for part in parts[:-1]:
        if part not in node or not isinstance(node[part], dict):
            node[part] = {}
        node = node[part]
    node[parts[-1]] = value
    return cfg
