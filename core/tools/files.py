"""File tools: read_file, write_file, patch, search_files, file_info, list_dir."""
import os
import re
import time

from .. import config

MAX_OUTPUT = 6000

EXCLUDED_DIRS = {".git", "node_modules", "__pycache__", "data", ".venv", "venv", "build", "dist"}
TEXT_EXTS = {
    ".py", ".md", ".txt", ".json", ".yaml", ".yml", ".toml", ".ini", ".cfg",
    ".html", ".css", ".js", ".ts", ".jsx", ".tsx", ".csv", ".log", ".sh",
    ".bat", ".xml", ".sql", ".go", ".rs", ".java", ".c", ".h", ".cpp",
}


def _resolve(path):
    """Resolve a user-supplied path. Relative paths start at the project root."""
    if not path:
        return config.PROJECT_ROOT
    if os.path.isabs(path):
        return path
    return os.path.join(config.PROJECT_ROOT, path)


def _truncate(s, n=MAX_OUTPUT):
    s = s or ""
    if len(s) > n:
        return s[:n] + "\n... [truncated]"
    return s


def read_file(path, offset=1, limit=200):
    """Read a text file with line numbers, or list a directory."""
    p = _resolve(path)
    if os.path.isdir(p):
        return list_dir(path, limit)

    if not os.path.exists(p):
        return "File not found: %s" % path

    try:
        with open(p, "r", encoding="utf-8", errors="replace") as f:
            lines = f.readlines()
    except OSError as e:
        return "Error reading file: %s" % e

    total = len(lines)
    offset = int(offset or 1)
    limit = int(limit or 200)
    if offset < 0:
        offset = max(1, total + offset + 1)
    start = max(1, offset)
    end = min(total, start + limit - 1)

    out = []
    for i in range(start - 1, end):
        out.append("%6d  %s" % (i + 1, lines[i].rstrip("\n")))
    header = "File: %s (lines %d-%d of %d)\n" % (path, start, end, total)
    return header + "\n".join(out)


def write_file(path, content):
    """Write content to a file, replacing existing content."""
    p = _resolve(path)
    try:
        os.makedirs(os.path.dirname(p) or ".", exist_ok=True)
        with open(p, "w", encoding="utf-8") as f:
            f.write(content)
        return "Wrote %d chars to %s" % (len(content), path)
    except OSError as e:
        return "Error writing file: %s" % e


def patch(path, find, replace):
    """Replace the first exact occurrence of `find` with `replace` in a file."""
    p = _resolve(path)
    if not os.path.exists(p):
        return "File not found: %s" % path
    try:
        with open(p, "r", encoding="utf-8") as f:
            text = f.read()
    except OSError as e:
        return "Error reading file: %s" % e

    if find not in text:
        return "Patch target not found (exact match required)."

    count = text.count(find)
    new_text = text.replace(find, replace, 1)
    try:
        with open(p, "w", encoding="utf-8") as f:
            f.write(new_text)
        return "Patched %s (1 of %d occurrences replaced)." % (path, count)
    except OSError as e:
        return "Error writing file: %s" % e


def file_info(path):
    """Return size, modified time and type for a file or directory."""
    p = _resolve(path)
    if not os.path.exists(p):
        return "Path not found: %s" % path
    st = os.stat(p)
    if os.path.isdir(p):
        return "Directory: %s\nModified: %s" % (
            path, time.strftime("%Y-%m-%d %H:%M", time.localtime(st.st_mtime)),
        )
    return (
        "File: %s\nSize: %d bytes\nModified: %s\nType: %s"
        % (path, st.st_size,
           time.strftime("%Y-%m-%d %H:%M", time.localtime(st.st_mtime)),
           os.path.splitext(p)[1] or "unknown")
    )


def list_dir(path, limit=200):
    """List directory entries with sizes."""
    p = _resolve(path)
    if not os.path.isdir(p):
        return "Not a directory: %s" % path
    entries = []
    try:
        for name in sorted(os.listdir(p)):
            full = os.path.join(p, name)
            try:
                st = os.stat(full)
            except OSError:
                continue
            if os.path.isdir(full):
                entries.append("%s/" % name)
            else:
                entries.append("%s (%d B)" % (name, st.st_size))
    except OSError as e:
        return "Error listing directory: %s" % e
    return "Directory %s (%d entries):\n%s" % (
        path, len(entries), "\n".join(entries[:limit])
    )


def search_files(query, path="", file_pattern="*", limit=20):
    """Search file names and contents with ranked results.

    Name matches are ranked first; content matches include a snippet.
    """
    root = _resolve(path) if path else config.PROJECT_ROOT
    q = (query or "").lower()
    if not q:
        return list_dir(root, limit)

    results = []  # (score, text)
    try:
        for dirpath, dirnames, filenames in os.walk(root):
            dirnames[:] = [d for d in dirnames if d not in EXCLUDED_DIRS]
            for fn in filenames:
                if file_pattern != "*" and not fn.endswith(file_pattern.lstrip("*")):
                    continue
                full = os.path.join(dirpath, fn)
                rel = os.path.relpath(full, config.PROJECT_ROOT)

                if q in fn.lower():
                    results.append((100, rel + "  (name match)"))
                    continue

                ext = os.path.splitext(fn)[1].lower()
                if ext not in TEXT_EXTS:
                    continue
                try:
                    if os.path.getsize(full) > 500_000:
                        continue
                    with open(full, "r", encoding="utf-8", errors="ignore") as f:
                        content = f.read()
                except OSError:
                    continue

                hits = content.lower().count(q)
                if hits:
                    idx = content.lower().find(q)
                    line_no = content.count("\n", 0, idx) + 1
                    snippet = " ".join(content[idx:idx + 80].split())[:80]
                    results.append((50 + min(hits, 20), "%s  (line ~%d, %d hits): %s..." % (
                        rel, line_no, hits, snippet,
                    )))

                if len(results) >= limit * 3:
                    break
            if len(results) >= limit * 3:
                break
    except OSError as e:
        return "Search error: %s" % e

    results.sort(key=lambda x: -x[0])
    if not results:
        return "No matches for '%s'" % query
    return "Matches:\n" + "\n".join(text for _, text in results[:limit])
