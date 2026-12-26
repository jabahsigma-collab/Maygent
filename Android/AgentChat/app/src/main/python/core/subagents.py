"""Subagents (delegation) with persistent logs.

A subagent is a fresh Agent run in a thread with its own session. Results
and tool traces are logged to data/subagents/<id>.json, and a tree of runs
(parent -> child) is kept in data/subagents_tree.json.
"""
import json
import os
import threading
import time
import uuid

from . import config
from .agent import Agent


def _subagent_dir():
    d = os.path.join(config.DATA_DIR, "subagents")
    os.makedirs(d, exist_ok=True)
    return d


def _tree_path():
    return os.path.join(_subagent_dir(), "tree.json")


def load_tree():
    try:
        with open(_tree_path(), "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return []


def _save_tree(tree):
    with open(_tree_path(), "w", encoding="utf-8") as f:
        json.dump(tree, f, indent=2, ensure_ascii=False)


def _save_log(run_id, entry):
    with open(os.path.join(_subagent_dir(), run_id + ".json"), "w", encoding="utf-8") as f:
        json.dump(entry, f, indent=2, ensure_ascii=False)


def run_subagent(cfg, task, parent_id=None):
    """Run one subagent. Returns (run_id, result)."""
    run_id = uuid.uuid4().hex[:12]
    agent = Agent(cfg)
    session_id = agent.new_session("subagent %s" % run_id)

    entry = {
        "id": run_id,
        "parent_id": parent_id,
        "task": task,
        "session_id": session_id,
        "status": "running",
        "started_at": time.time(),
        "result": "",
    }
    tree = load_tree()
    tree.append({"id": run_id, "parent_id": parent_id, "task": task})
    _save_tree(tree)
    _save_log(run_id, entry)

    try:
        result = agent.chat(task, session_id=session_id)
        entry["status"] = "done"
        entry["result"] = result
        entry["finished_at"] = time.time()
    except Exception as e:
        entry["status"] = "error"
        entry["result"] = "Error: %s" % e
        entry["finished_at"] = time.time()
    finally:
        _save_log(run_id, entry)
        agent.close()

    return run_id, entry["result"]


def delegate_tasks(cfg, tasks, parent_id=None, max_workers=4):
    """Run multiple subagent tasks in parallel.

    tasks: list of strings (or dicts with 'task' and optional 'name').
    Returns a list of result dicts.
    """
    results = []
    threads = []
    lock = threading.Lock()

    def worker(task):
        if isinstance(task, dict):
            text = task.get("task", "")
            name = task.get("name", "")
        else:
            text = str(task)
            name = ""
        run_id, result = run_subagent(cfg, text, parent_id=parent_id)
        with lock:
            results.append({
                "id": run_id,
                "name": name or text[:60],
                "task": text,
                "result": result,
            })

    for task in tasks[:max_workers]:
        t = threading.Thread(target=worker, args=(task,), daemon=True)
        threads.append(t)
        t.start()
    for t in threads:
        t.join(timeout=600)

    return results
