"""Memory tool: persistent cross-session facts."""
MAX_OUTPUT = 4000


def memory(memory_manager, action="save", content=None, query=None):
    """Perform memory actions.

    action: save | list | search | clear
    """
    action = (action or "").lower()
    if action == "save":
        if not content:
            return "Usage: memory(action='save', content='fact to remember')"
        memory_manager.add_fact(content)
        return "Saved to memory: %s" % content
    if action == "list":
        facts = memory_manager.list_facts(limit=50)
        if not facts:
            return "Memory is empty."
        return "Memory:\n" + "\n".join("- %s" % f["content"] for f in facts)
    if action == "search":
        if not query:
            return "Usage: memory(action='search', query='keyword')"
        facts = memory_manager.search_facts(query)
        if not facts:
            return "No memory matches '%s'." % query
        return "Memory matches:\n" + "\n".join("- %s" % f["content"] for f in facts)
    if action == "clear":
        return "clear is not implemented for safety. Delete individual facts manually."
    return "Unknown action '%s'. Use save | list | search." % action
