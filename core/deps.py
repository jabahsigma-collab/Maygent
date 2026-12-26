"""Dependency check and optional install helper (English prompts).

Maygent runs on the Python standard library, so nothing is strictly required.
This module:
  * checks which OPTIONAL packages from requirements.txt are already installed,
  * asks (in English) whether to install the missing ones via pip,
  * imports them if they become available.
"""
import importlib
import os
import subprocess
import sys

REQUIREMENTS_PATH = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "requirements.txt",
)

# Optional packages -> their import name (for detection).
OPTIONAL = {
    "requests": "requests",
    "rich": "rich",
}


def parse_requirements():
    """Return list of package names from requirements.txt."""
    names = []
    if not os.path.exists(REQUIREMENTS_PATH):
        return names
    with open(REQUIREMENTS_PATH, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            # take the part before any version specifier
            name = line.split(">=")[0].split("==")[0].split("<")[0].split(">")[0]
            name = name.split("[")[0].strip()
            if name:
                names.append(name)
    return names


def installed(name):
    """True if a package can be imported."""
    mod = OPTIONAL.get(name, name)
    try:
        importlib.import_module(mod)
        return True
    except ImportError:
        return False


def missing():
    return [n for n in parse_requirements() if not installed(n)]


def ask_install():
    """Ask (in English) whether to install missing optional packages.

    Returns True if the user chose to install and installation finished
    (success or failure), False if they skipped.
    """
    miss = missing()
    if not miss:
        return True  # nothing to do

    print()
    print("=" * 55)
    print("Optional dependencies are not installed:")
    for name in miss:
        print("   - %s" % name)
    print()
    print("Maygent works fine WITHOUT them (uses stdlib only).")
    print("=" * 55)

    while True:
        try:
            ans = input("Install them now with pip? [y/N]: ").strip().lower()
        except (EOFError, KeyboardInterrupt):
            print()
            return False
        if ans in ("", "n", "no"):
            return False
        if ans in ("y", "yes"):
            return run_pip_install(miss)

    return False


def run_pip_install(names):
    """Install packages via pip. Returns True on full success."""
    print("\nInstalling: %s ..." % ", ".join(names))
    try:
        r = subprocess.run(
            [sys.executable, "-m", "pip", "install", *names],
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
        )
    except Exception as e:
        print("pip failed: %s" % e)
        return False

    tail = (r.stdout or "")[-800:]
    if r.returncode == 0:
        print("Installation complete.")
        return True
    print("pip exited with code %s:" % r.returncode)
    print(tail)
    print("(Continuing without the optional packages.)")
    return False
