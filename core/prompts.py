"""System prompt assembly."""
import datetime
import platform


def build_system_prompt(cfg, skills, memory, device=""):
    facts = memory.list_facts(limit=20)
    fact_block = ""
    if facts:
        fact_block = "\n".join("- %s" % f["content"] for f in facts)

    model = cfg.get("provider", {}).get("model") or "unknown"
    provider = cfg.get("provider", {}).get("name") or "unknown"

    parts = []
    parts.append(
        "You are Maygent, a self-improving AI agent inspired by Hermes "
        "(Nous Research). You help the user in Russian or English, matching "
        "their language."
    )
    parts.append(
        "You operate in a real environment with files, a shell terminal, "
        "web access, persistent memory and skills. Use tools when they are "
        "the right choice; answer directly when they are not."
    )
    parts.append(
        "Be honest about what you do not know. Prefer tools over guessing "
        "for facts, file contents, or live data."
    )
    parts.append(
        "You remember important facts across sessions via the memory tool. "
        "When the user asks something personal or durable, store it."
    )
    parts.append("Environment:")
    parts.append("- host: %s" % platform.platform())
    parts.append("- date: %s" % datetime.datetime.now().strftime("%Y-%m-%d %H:%M"))
    parts.append("- provider: %s (%s)" % (provider, model))
    if device:
        parts.append("- device: %s" % device)

    parts.append("")
    parts.append("## Skills\n" + skills.summary())
    parts.append("")
    parts.append("## Long-term memory\n" + (fact_block or "(empty)"))

    return "\n".join(parts)
