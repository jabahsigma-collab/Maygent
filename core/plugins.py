"""Plugin system.

A plugin is a folder inside plugins/ with a plugin.py file that exposes:

    def register(ctx):
        ctx.register_tool(schema, handler)

ctx also carries cfg, memory and skills.

Example: plugins/example_plugin/plugin.py
"""
import importlib.util
import os
import sys

from . import config

PLUGINS_DIR = os.environ.get("MAYGENT_PLUGINS") or os.path.join(config.PROJECT_ROOT, "plugins")


class PluginContext:
    def __init__(self, cfg, register_tool, memory=None, skills=None):
        self.cfg = cfg
        self.memory = memory
        self.skills = skills
        self._register_tool = register_tool

    def register_tool(self, schema, handler):
        self._register_tool(schema, handler)


def list_plugins():
    """List plugin folders containing plugin.py."""
    out = []
    if not os.path.isdir(PLUGINS_DIR):
        return out
    for name in sorted(os.listdir(PLUGINS_DIR)):
        path = os.path.join(PLUGINS_DIR, name, "plugin.py")
        if os.path.isfile(path):
            out.append(name)
    return out


def load_plugins(cfg, register_tool, memory=None, skills=None):
    """Load all plugins and call their register(ctx). Returns count."""
    count = 0
    ctx = PluginContext(cfg, register_tool, memory, skills)
    for name in list_plugins():
        try:
            spec = importlib.util.spec_from_file_location(
                "maygent_plugin_%s" % name,
                os.path.join(PLUGINS_DIR, name, "plugin.py"),
            )
            mod = importlib.util.module_from_spec(spec)
            sys.modules[spec.name] = mod
            spec.loader.exec_module(mod)
            if hasattr(mod, "register"):
                mod.register(ctx)
                count += 1
        except Exception as e:
            print("[plugins] failed to load %s: %s" % (name, e))
    return count
