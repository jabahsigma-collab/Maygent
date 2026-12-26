"""Skill tools: list, view, create, delete."""
MAX_OUTPUT = 6000


def skills_list(skills_manager):
    skills = skills_manager.list_skills()
    if not skills:
        return "No skills installed."
    return "Skills:\n" + "\n".join(
        "- %s: %s" % (s["name"], s["description"] or s["title"]) for s in skills
    )


def skill_view(skills_manager, name):
    skill = skills_manager.view_skill(name or "")
    if not skill:
        return "Skill not found: %s" % name
    return (
        "Skill: %s\nDescription: %s\n\n%s"
        % (skill["name"], skill["description"] or skill["title"], skill["body"])
    )


def skill_manage(skills_manager, action, name, description=None, body=None):
    """Create, update or delete a skill."""
    action = (action or "").lower()
    if action == "create":
        if not name or not body:
            return "Usage: skill_manage(action='create', name=..., description=..., body=...)"
        path = skills_manager.create_skill(name, description or "", body)
        return "Skill created: %s" % path
    if action == "update":
        if not name:
            return "Usage: skill_manage(action='update', name=..., description=..., body=...)"
        existing = skills_manager.view_skill(name)
        if not existing:
            return "Skill not found: %s" % name
        skills_manager.create_skill(
            name,
            description if description is not None else existing["description"],
            body if body is not None else existing["body"],
        )
        return "Skill updated: %s" % name
    if action == "delete":
        if not name:
            return "Usage: skill_manage(action='delete', name=...)"
        if skills_manager.delete_skill(name):
            return "Skill deleted: %s" % name
        return "Skill not found: %s" % name
    return "Unknown action '%s'. Use create | update | delete." % action
