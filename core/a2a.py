"""Agent-to-agent (A2A): run a conversation between two Maygent agents.

The conversation is logged to data/a2a/<run_id>.json and a node is added
to the subagent tree so interactions are visible in the Tree page.
"""
import json
import os
import time
import uuid

from . import config
from .agent import Agent


def _dir():
    d = os.path.join(config.DATA_DIR, "a2a")
    os.makedirs(d, exist_ok=True)
    return d


def _tree_path():
    return os.path.join(config.DATA_DIR, "subagents", "tree.json")


def _add_tree_node(run_id, title):
    try:
        os.makedirs(os.path.dirname(_tree_path()), exist_ok=True)
        try:
            with open(_tree_path(), "r", encoding="utf-8") as f:
                tree = json.load(f)
        except Exception:
            tree = []
        tree.append({"id": run_id, "parent_id": None, "task": "A2A: " + title, "kind": "a2a"})
        with open(_tree_path(), "w", encoding="utf-8") as f:
            json.dump(tree, f, indent=2, ensure_ascii=False)
    except OSError:
        pass


def run_a2a(cfg, topic, turns=4, agent_a_name="Alpha", agent_b_name="Beta"):
    """Two agents discuss a topic, alternating messages.

    Returns the full log dict {id, topic, agents, messages: [...]}.
    """
    run_id = uuid.uuid4().hex[:10]
    agent_a = Agent(cfg)
    agent_b = Agent(cfg)

    log = {
        "id": run_id,
        "topic": topic,
        "agents": [agent_a_name, agent_b_name],
        "messages": [],
        "created_at": time.time(),
    }

    prompt_a = ("You are agent %s in a multi-agent discussion. Respond to the "
                "other agent. Goal topic: %s. Keep replies focused, at most "
                "150 words." % (agent_a_name, topic))
    prompt_b = ("You are agent %s in a multi-agent discussion. Respond to the "
                "other agent. Goal topic: %s. Keep replies focused, at most "
                "150 words." % (agent_b_name, topic))

    transcript = [{"role": "user", "content": "Discuss this goal and reach an agreement: " + topic}]

    def say(agent, name, transcript):
        messages = [{"role": "system", "content": prompt_a if name == agent_a_name else prompt_b}]
        messages.extend(transcript)
        result = _llm(agent, messages)
        transcript.append({"role": "assistant", "content": "%s: %s" % (name, result)})
        log["messages"].append({"agent": name, "text": result, "ts": time.time()})
        return result

    for i in range(int(turns)):
        say(agent_a, agent_a_name, transcript)
        say(agent_b, agent_b_name, transcript)

    agent_a.close()
    agent_b.close()

    path = os.path.join(_dir(), run_id + ".json")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(log, f, indent=2, ensure_ascii=False)
    _add_tree_node(run_id, topic)
    return log


def _llm(agent, messages):
    from . import llm
    try:
        result = llm.chat(agent.cfg, messages, tools=None, max_tokens=400)
        return (result.get("text") or "").strip()
    except llm.LLMError as e:
        return "(error: %s)" % e


def list_runs():
    out = []
    try:
        for fn in sorted(os.listdir(_dir())):
            if fn.endswith(".json"):
                with open(os.path.join(_dir(), fn), "r", encoding="utf-8") as f:
                    out.append(json.load(f))
    except OSError:
        pass
    return out
