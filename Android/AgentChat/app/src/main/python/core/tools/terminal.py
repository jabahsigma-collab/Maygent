"""Terminal tools: execute shell commands, manage background processes."""
import os
import re
import subprocess
import time

from .. import config

MAX_OUTPUT = 6000
BG_LOG_DIR = os.path.join(config.DATA_DIR, "logs", "bg")

# Commands that can delete/damage data — blocked until the caller confirms.
DANGEROUS_PATTERNS = [
    r"\brm\s+(-[a-zA-Z]*r[a-zA-Z]*|-[a-zA-Z]*f[a-zA-Z]*)",
    r"\brm\s+-rf\b",
    r"\brm\s+/",
    r"\bdd\s+.*\bof=",
    r"\bmkfs(\.[a-z0-9]+)?\b",
    r"\bformat\s+[a-z]:",
    r"\bshutdown\b",
    r"\breboot\b",
    r">\s*/dev/sd[a-z]",
    r"\bchmod\s+-R\s+777\b",
    r"\bfind\b.*-delete",
    r"\bchown\s+-R\b",
]


def is_dangerous(command):
    """True if the command matches a dangerous pattern."""
    return any(re.search(p, command or "") for p in DANGEROUS_PATTERNS)


def _env():
    env = dict(os.environ)
    env.setdefault("PATH", "/system/bin:/usr/bin:/bin")
    env.setdefault("HOME", config.PROJECT_ROOT)
    return env


def terminal(command, timeout=30, cwd=None, env=None, confirm=None, allow_dangerous=False):
    """Run a shell command and return stdout/stderr.

    Working directory defaults to the project root; extra environment
    variables can be passed as a dict.

    Dangerous commands (rm -rf, dd, mkfs, shutdown, ...) are blocked
    unless allow_dangerous=True or confirm='yes' is passed.
    """
    if not command or not command.strip():
        return "Empty command."

    if is_dangerous(command) and not allow_dangerous and (confirm or "") != "yes":
        return (
            "DANGEROUS COMMAND BLOCKED: %s\n"
            "This can delete or damage data. If the user explicitly approved it, "
            "call terminal again with confirm='yes'." % command.strip()
        )

    cwd = cwd or config.PROJECT_ROOT
    full_env = _env()
    if env:
        full_env.update(env)

    try:
        proc = subprocess.run(
            ["sh", "-c", command],
            capture_output=True,
            text=True,
            timeout=int(timeout) if timeout else 30,
            cwd=cwd,
            env=full_env,
        )
    except subprocess.TimeoutExpired:
        return "Command timed out after %ss." % timeout
    except OSError as e:
        return "Failed to run command: %s" % e

    out = ""
    if proc.stdout:
        out += proc.stdout
    if proc.stderr:
        out += ("\n[stderr]\n" + proc.stderr) if proc.stdout else proc.stderr
    if not out:
        out = "(no output)"
    if proc.returncode != 0:
        out += "\n[exit code: %s]" % proc.returncode
    return out[:MAX_OUTPUT]


def terminal_background(command, label=""):
    """Start a background command. Returns a handle string with a log path."""
    os.makedirs(BG_LOG_DIR, exist_ok=True)
    stamp = time.strftime("%Y%m%d-%H%M%S")
    log_path = os.path.join(BG_LOG_DIR, "bg_%s_%s.log" % (stamp, label or "task"))
    with open(log_path, "a", encoding="utf-8") as f:
        f.write("[started %s] %s\n" % (time.ctime(), command))
    proc = subprocess.Popen(
        ["sh", "-c", command],
        stdout=open(log_path, "a", encoding="utf-8"),
        stderr=subprocess.STDOUT,
        cwd=config.PROJECT_ROOT,
        env=_env(),
    )
    return "Background process pid=%s. Log: %s" % (proc.pid, log_path)


def process_manage(action="list", pid=None):
    """Minimal process management (ps-based)."""
    if action == "list":
        out = terminal(
            "ps -eo pid,ppid,comm,args 2>/dev/null | head -60 || ps aux 2>/dev/null | head -60",
            timeout=15,
        )
        return out
    if action == "poll" and pid:
        return terminal("ps -p %s -o pid,state,comm 2>/dev/null || echo 'not running'" % int(pid), timeout=10)
    if action == "kill" and pid:
        return terminal("kill %s 2>&1" % int(pid), timeout=10)
    if action == "killall" and pid:
        return terminal("kill -9 %s 2>&1" % int(pid), timeout=10)
    return "Usage: process_manage(action='list'|'poll'|'kill'|'killall', pid=...)"
