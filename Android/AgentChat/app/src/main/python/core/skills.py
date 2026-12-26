"""Skill manager.

A skill is a Markdown file inside skills/<name>.md with this shape:

    # Skill Name
    A one-line description of when to use it.
    ---
    The skill body: steps, scripts, or guidance.

The agent lists skills in its system prompt and can load full skill bodies
with the skill_view tool.
"""
import os
import re

from . import config


class Skills:
    def __init__(self, skills_dir=None):
        self.skills_dir = skills_dir or config.SKILLS_DIR
        os.makedirs(self.skills_dir, exist_ok=True)

    def _path(self, name):
        safe = re.sub(r"[^a-zA-Z0-9_-]", "_", name.strip())
        return os.path.join(self.skills_dir, safe + ".md")

    def list_skills(self):
        out = []
        for fn in sorted(os.listdir(self.skills_dir)):
            if not fn.endswith(".md"):
                continue
            name = fn[:-3]
            title, desc, _ = self._parse(self._path(name))
            out.append({"name": name, "title": title or name, "description": desc or ""})
        return out

    def _parse(self, path):
        try:
            with open(path, "r", encoding="utf-8") as f:
                text = f.read()
        except OSError:
            return "", "", ""
        lines = text.splitlines()
        title = ""
        desc_lines = []
        body_lines = []
        in_body = False
        for line in lines:
            if not in_body:
                if line.startswith("# "):
                    title = line[2:].strip()
                elif line.strip() == "---":
                    in_body = True
                elif line.strip() and not title:
                    title = line.strip()
                elif line.strip():
                    desc_lines.append(line.strip())
            else:
                body_lines.append(line)
        return title, " ".join(desc_lines), "\n".join(body_lines)

    def view_skill(self, name):
        path = self._path(name)
        if not os.path.exists(path):
            return None
        title, desc, body = self._parse(path)
        return {"name": name, "title": title, "description": desc, "body": body}

    def create_skill(self, name, description, body):
        path = self._path(name)
        safe_name = re.sub(r"[^a-zA-Z0-9_-]", "_", name.strip())
        content = "# %s\n%s\n---\n%s\n" % (safe_name, description.strip(), body.strip())
        with open(path, "w", encoding="utf-8") as f:
            f.write(content)
        return path

    def delete_skill(self, name):
        path = self._path(name)
        if os.path.exists(path):
            os.remove(path)
            return True
        return False

    def summary(self, limit=20):
        """Short text for the system prompt."""
        skills = self.list_skills()
        if not skills:
            return "No skills installed."
        lines = ["Available skills:"]
        for s in skills[:limit]:
            lines.append("- %s: %s" % (s["name"], s["description"] or s["title"]))
        return "\n".join(lines)
