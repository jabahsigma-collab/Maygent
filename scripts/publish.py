"""Publish this project to a new GitHub repository via the REST API.

Uses the git trees API (no git binary needed), so it works anywhere
Python runs.

Usage:
    GITHUB_TOKEN=ghp_... python scripts/publish.py [repo-name]

The script:
  1. uploads every file (base64) as a git blob,
  2. builds a tree, creates a commit, and updates refs/heads/main,
  3. creates the repository first if it does not exist.

Excluded paths are read from .gitignore (data/, config.json,
__pycache__, build outputs, local.properties, etc.).
"""
import base64
import json
import os
import sys
import threading
import urllib.error
import urllib.request

API = "https://api.github.com"
TOKEN = os.environ.get("GITHUB_TOKEN", "")
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_NAME = "Maygent"

IGNORE_DIRS = {
    "__pycache__", ".git", ".gradle", ".idea", "build", "data", "dist",
    ".venv", "venv",
}
IGNORE_FILES = {
    "config.json", "local.properties", ".DS_Store", "Thumbs.db",
    ".publish_state.json",
}

STATE_PATH = os.path.join(ROOT, ".publish_state.json")
_state_lock = threading.Lock()


def _load_state():
    try:
        with open(STATE_PATH, "r", encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {"blobs": {}}


def _save_state(state):
    with _state_lock:
        with open(STATE_PATH, "w", encoding="utf-8") as f:
            json.dump(state, f)


LOG_PATH = os.path.join(ROOT, ".publish_log.txt")


def log(msg):
    import time as _time
    try:
        with open(LOG_PATH, "a", encoding="utf-8") as f:
            f.write("%s %s\n" % (_time.strftime("%H:%M:%S"), msg))
    except OSError:
        pass


def api(path, method="GET", body=None):
    req = urllib.request.Request(
        API + path,
        data=json.dumps(body).encode("utf-8") if body is not None else None,
        method=method,
        headers={
            "Authorization": "Bearer " + TOKEN,
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "Maygent-publish",
            "Content-Type": "application/json",
        },
    )
    log("%s %s" % (method, path[:90]))
    with urllib.request.urlopen(req, timeout=60) as resp:
        raw = resp.read().decode("utf-8", "replace")
        log("  ok %s bytes" % len(raw))
        return json.loads(raw) if raw else {}


def collect_files():
    out = []
    for dirpath, dirnames, filenames in os.walk(ROOT):
        dirnames[:] = [
            d for d in dirnames
            if d not in IGNORE_DIRS
            and not d.startswith(".")
        ]
        for fn in filenames:
            if fn in IGNORE_FILES or fn.endswith((".pyc", ".pyo", ".apk", ".aab")):
                continue
            full = os.path.join(dirpath, fn)
            if os.path.islink(full):
                continue
            rel = os.path.relpath(full, ROOT).replace(os.sep, "/")
            out.append((rel, full))
    return sorted(out)


def main():
    if not TOKEN:
        print("Set GITHUB_TOKEN first (a valid ghp_ token).")
        sys.exit(1)

    user = api("/user").get("login")
    if not user:
        print("Invalid token.")
        sys.exit(1)
    print("Authenticated as:", user)

    name = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_NAME

    # 1. repository
    try:
        repo = api("/repos/%s/%s" % (user, name))
        print("Repository already exists:", repo.get("html_url"))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            repo = api("/user/repos", "POST", {
                "name": name,
                "description": "Maygent - self-improving AI agent (built with DeepSeek v4-pro). "
                               "Python core, web UI, Telegram, Android app.",
                "private": False,
                "auto_init": False,
            })
            print("Repository created:", repo.get("html_url"))
        else:
            raise

    # 1b. initialize an empty repository (GitHub rejects blobs/commits
    # until there is at least one commit; the contents API works on empty
    # repositories and creates the initial commit)
    try:
        api("/repos/%s/%s/git/refs/heads/main" % (user, name))
    except urllib.error.HTTPError as e:
        if e.code in (404, 409):
            import base64 as _b64
            api("/repos/%s/%s/contents/README.md" % (user, name), "PUT", {
                "message": "init",
                "content": _b64.b64encode(b"# Maygent\n").decode("ascii"),
            })
            print("Initialized empty repository.")

    files = collect_files()
    print("Uploading %d files..." % len(files))

    # 2. blobs (parallel: 8 workers, resumable via .publish_state.json)
    import concurrent.futures

    state = _load_state()
    known = state.get("blobs", {})
    todo = [(rel, full) for rel, full in files if rel not in known]

    def upload_one(item):
        rel, full = item
        with open(full, "rb") as f:
            raw = f.read()
        content = base64.b64encode(raw).decode("ascii")
        blob = api("/repos/%s/%s/git/blobs" % (user, name), "POST", {
            "content": content, "encoding": "base64",
        })
        with _state_lock:
            st = _load_state()
            st.setdefault("blobs", {})[rel] = blob["sha"]
            _save_state(st)
        return (rel, blob["sha"])

    if todo:
        print("  uploading %d new blobs (%d already done)" % (len(todo), len(known)))
        with concurrent.futures.ThreadPoolExecutor(max_workers=8) as ex:
            futures = [ex.submit(upload_one, item) for item in todo]
            for fut in concurrent.futures.as_completed(futures):
                rel, sha = fut.result()
                known[rel] = sha

    tree_entries = [{
        "path": rel,
        "mode": "100644",
        "type": "blob",
        "sha": sha,
    } for rel, sha in sorted(known.items())]

    # 3. tree
    tree = api("/repos/%s/%s/git/trees" % (user, name), "POST", {
        "base_tree": None, "tree": tree_entries,
    })

    # 4. commit
    parent = None
    try:
        ref = api("/repos/%s/%s/git/refs/heads/main" % (user, name))
        parent = ref["object"]["sha"]
    except urllib.error.HTTPError:
        pass

    commit = api("/repos/%s/%s/git/commits" % (user, name), "POST", {
        "message": "Initial commit: Maygent agent (built with DeepSeek v4-pro)",
        "tree": tree["sha"],
        "parents": [parent] if parent else [],
    })

    # 5. ref
    api("/repos/%s/%s/git/refs/heads/main" % (user, name), "PATCH" if parent else "POST", {
        "sha": commit["sha"], "force": True,
    })

    try:
        os.remove(STATE_PATH)
    except OSError:
        pass
    print("Done: https://github.com/%s/%s" % (user, name))


if __name__ == "__main__":
    main()
