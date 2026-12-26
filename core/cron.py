"""Cron scheduler for Maygent.

Jobs are stored in data/cron_jobs.json:
  {id, task, every_minutes OR daily_at, enabled, last_run, created_at}

The scheduler thread checks jobs every 30 seconds and runs due tasks
through the agent, saving results to data/cron_runs/.
"""
import json
import os
import threading
import time
import uuid

from . import config

JOBS_PATH = os.path.join(config.DATA_DIR, "cron_jobs.json")
RUNS_DIR = os.path.join(config.DATA_DIR, "cron_runs")


def _load_jobs():
    try:
        with open(JOBS_PATH, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return []


def _save_jobs(jobs):
    os.makedirs(os.path.dirname(JOBS_PATH), exist_ok=True)
    with open(JOBS_PATH, "w", encoding="utf-8") as f:
        json.dump(jobs, f, indent=2, ensure_ascii=False)


def list_jobs():
    return _load_jobs()


def add_job(task, every_minutes=None, daily_at=None):
    jobs = _load_jobs()
    job = {
        "id": uuid.uuid4().hex[:10],
        "task": task,
        "every_minutes": every_minutes,
        "daily_at": daily_at,
        "enabled": True,
        "last_run": None,
        "created_at": time.time(),
    }
    jobs.append(job)
    _save_jobs(jobs)
    return job


def remove_job(job_id):
    jobs = [j for j in _load_jobs() if j["id"] != job_id]
    _save_jobs(jobs)
    return len(jobs)


def set_job_enabled(job_id, enabled):
    jobs = _load_jobs()
    for j in jobs:
        if j["id"] == job_id:
            j["enabled"] = bool(enabled)
    _save_jobs(jobs)


def _job_due(job):
    if not job.get("enabled", True):
        return False
    last = job.get("last_run")
    if job.get("every_minutes"):
        if not last:
            return True
        return (time.time() - last) >= job["every_minutes"] * 60
    if job.get("daily_at"):
        now = time.localtime()
        current_hm = "%02d:%02d" % (now.tm_hour, now.tm_min)
        last_day = time.strftime("%Y-%m-%d", time.localtime(last)) if last else None
        today = time.strftime("%Y-%m-%d", now)
        return current_hm >= job["daily_at"] and last_day != today
    return False


def _run_job(job, agent_factory, cfg=None):
    result = {"job_id": job["id"], "task": job["task"], "started": time.time()}
    try:
        agent = agent_factory()
        answer = agent.chat(job["task"])
        agent.close()
        result["answer"] = answer
        result["status"] = "done"
    except Exception as e:
        result["status"] = "error"
        result["answer"] = "Error: %s" % e
    if cfg and cfg.get("features", {}).get("notifications"):
        from . import notify
        notify.send_notification(cfg, "Cron job done: %s\n\n%s" % (job["task"], result["answer"][:1500]))
    result["finished"] = time.time()
    os.makedirs(RUNS_DIR, exist_ok=True)
    path = os.path.join(RUNS_DIR, "%s_%s.json" % (job["id"], int(time.time())))
    with open(path, "w", encoding="utf-8") as f:
        json.dump(result, f, indent=2, ensure_ascii=False)
    jobs = _load_jobs()
    for j in jobs:
        if j["id"] == job["id"]:
            j["last_run"] = time.time()
    _save_jobs(jobs)
    return result


def start_scheduler(cfg, agent_factory):
    """Start the background cron thread. Returns the thread."""
    stop = threading.Event()

    def loop():
        while not stop.is_set():
            if cfg.get("features", {}).get("cron", True):
                for job in _load_jobs():
                    if _job_due(job):
                        _run_job(job, agent_factory, cfg=cfg)
            stop.wait(30)

    thread = threading.Thread(target=loop, daemon=True)
    thread.start()
    return thread, stop
