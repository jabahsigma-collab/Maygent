"""Maygent bridge for the AgentChat Android app.

The full Maygent agent (core/, interfaces/, plugins/) is bundled next to
this file. The APK is read-only, so all writable data is redirected to a
folder provided by the app (filesDir).

Usage from the app's Python tool:

    import maygent_bridge as mb
    mb.setup(base_url='https://api.openai.com/v1', api_key='sk-...', model='gpt-4o-mini')
    print(mb.chat('Hello!'))
"""
import os
import sys

# Redirect writable paths BEFORE importing core.config.
# The Kotlin side can override MAYGENT_HOME; default to the app's files dir
# when it is available on sys.path or in the environment.
_AGENT = None
_SESSION_ID = None


def _default_home():
    if os.environ.get("MAYGENT_HOME"):
        return os.environ["MAYGENT_HOME"]
    candidates = [
        os.environ.get("ANDROID_DATA"),
        os.environ.get("HOME"),
    ]
    for c in candidates:
        if c:
            base = os.path.join(c, "maygent")
            try:
                os.makedirs(base, exist_ok=True)
                return base
            except OSError:
                continue
    return os.path.join(os.path.dirname(os.path.abspath(__file__)), "maygent_home")


def _prepare_env(home=None):
    home = home or _default_home()
    os.makedirs(home, exist_ok=True)
    os.environ["MAYGENT_HOME"] = home
    os.environ["MAYGENT_CONFIG"] = os.path.join(home, "config.json")
    os.environ["MAYGENT_DATA"] = os.path.join(home, "data")
    os.environ["MAYGENT_SKILLS"] = os.path.join(home, "skills")
    os.environ["MAYGENT_PLUGINS"] = os.path.join(home, "plugins")
    return home


def setup(base_url, api_key, model, api_type="openai-compatible",
          name="custom", home=None):
    """Configure the provider, create the agent. Returns a status string."""
    global _AGENT, _SESSION_ID
    _prepare_env(home)

    from core import config
    from core.agent import Agent

    cfg = config.load_config()
    cfg["provider"] = {
        "name": name,
        "base_url": (base_url or "").rstrip("/"),
        "api_key": api_key or "",
        "model": model or "",
        "api_type": api_type,
    }
    cfg["device"] = "phone"
    config.save_config(cfg)

    _AGENT = Agent(cfg)
    _SESSION_ID = _AGENT._ensure_session()
    return "Maygent ready: %s (%s)" % (model, base_url)


def chat(text, session_id=None):
    """Run one agent turn. Returns the final answer string."""
    global _AGENT
    if _AGENT is None:
        return "Maygent is not configured. Call setup(...) first."
    return _AGENT.chat(text, session_id=session_id or _SESSION_ID)


def retry():
    if _AGENT is None:
        return "Not configured."
    return _AGENT.retry(_SESSION_ID)


def undo():
    if _AGENT is None:
        return "Not configured."
    return _AGENT.undo(_SESSION_ID)


def memory():
    """List long-term memory facts."""
    if _AGENT is None:
        return []
    return _AGENT.memory.list_facts()


def skills():
    """List installed skills."""
    if _AGENT is None:
        return []
    return _AGENT.skills.list_skills()


def status():
    if _AGENT is None:
        return {"configured": False}
    p = _AGENT.cfg.get("provider", {})
    return {
        "configured": True,
        "provider": p.get("name"),
        "model": p.get("model"),
        "base_url": p.get("base_url"),
        "usage": _AGENT.get_usage(),
        "stats": _AGENT.memory.stats(),
    }


def home_dir():
    return _prepare_env()
