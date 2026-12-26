"""Self-improvement features: automatic memory and automatic skills.

Auto-memory: periodically (every N user turns, configurable) ask the LLM to
extract durable facts from the recent conversation and store them.

Auto-skills: after a turn that used several tools, ask the LLM to write a
reusable skill (Markdown) describing how the task was solved.
"""
import json

from . import llm


def _call_llm_text(cfg, system, user, max_tokens=500):
    """Small helper: one-shot LLM call returning plain text."""
    messages = [
        {"role": "system", "content": system},
        {"role": "user", "content": user},
    ]
    try:
        result = llm.chat(cfg, messages, tools=None, max_tokens=max_tokens)
        return (result.get("text") or "").strip()
    except llm.LLMError:
        return ""


def extract_facts(cfg, conversation_text):
    """Ask the LLM to extract durable facts about the user/context.

    Returns a list of fact strings (or empty list on failure).
    """
    system = (
        "You extract durable, useful facts from a conversation. "
        "Focus on personal details, preferences, projects, decisions. "
        "Ignore chit-chat, greetings and one-off requests. "
        "Return ONLY a JSON array of strings, nothing else. "
        'Example: ["User name is Alex", "User prefers Python"]'
    )
    user = "Conversation:\n" + conversation_text[-4000:]
    raw = _call_llm_text(cfg, system, user, max_tokens=400)

    # Try to parse JSON; be tolerant of prose around it.
    try:
        data = json.loads(raw)
    except json.JSONDecodeError:
        start = raw.find("[")
        end = raw.rfind("]")
        if start != -1 and end != -1 and end > start:
            try:
                data = json.loads(raw[start:end + 1])
            except json.JSONDecodeError:
                return []
        else:
            return []

    if isinstance(data, list):
        return [str(x).strip() for x in data if str(x).strip()]
    return []


def create_skill_from_turn(cfg, conversation_text, tool_trace):
    """Ask the LLM to write a reusable skill from a completed task.

    Returns (name, description, body) or None.
    """
    system = (
        "You convert a solved task into a reusable Markdown skill. "
        "Return ONLY JSON with keys: name, description, body. "
        "name: short snake_case identifier. "
        "description: one line saying WHEN to use it. "
        "body: the steps to reproduce the solution."
    )
    user = (
        "Task conversation:\n" + conversation_text[-3000:] +
        "\n\nTools used:\n" + tool_trace[-2000:]
    )
    raw = _call_llm_text(cfg, system, user, max_tokens=600)
    try:
        data = json.loads(raw)
    except json.JSONDecodeError:
        start = raw.find("{")
        end = raw.rfind("}")
        if start != -1 and end != -1 and end > start:
            try:
                data = json.loads(raw[start:end + 1])
            except json.JSONDecodeError:
                return None
        else:
            return None

    name = str(data.get("name", "")).strip()
    description = str(data.get("description", "")).strip()
    body = str(data.get("body", "")).strip()
    if not name or not body:
        return None
    return name, description, body
