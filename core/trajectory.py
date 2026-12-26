"""Trajectory logging: record every agent step for future training.

Each turn is appended as one JSON line to data/trajectories/<session_id>.jsonl:
  {ts, session_id, user, model, steps: [{type: llm|tool, ...}], final_answer}
"""
import json
import os
import time

from . import config


def _dir():
    d = os.path.join(config.DATA_DIR, "trajectories")
    os.makedirs(d, exist_ok=True)
    return d


def _path(session_id):
    return os.path.join(_dir(), "session_%s.jsonl" % session_id)


def log_turn(cfg, session_id, user_message, model, steps, final_answer):
    if not cfg.get("features", {}).get("trajectory"):
        return
    try:
        with open(_path(session_id), "a", encoding="utf-8") as f:
            f.write(json.dumps({
                "ts": time.time(),
                "session_id": session_id,
                "user": user_message,
                "model": model,
                "steps": steps,
                "final_answer": final_answer,
            }, ensure_ascii=False) + "\n")
    except OSError:
        pass


def list_files():
    try:
        return sorted(os.listdir(_dir()))
    except OSError:
        return []
