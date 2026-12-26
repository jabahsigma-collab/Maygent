"""SQLite memory: session history, long-term facts, and full-text search.

Uses only the Python standard library (sqlite3). FTS5 is used when the
bundled SQLite provides it; otherwise a LIKE-based fallback is used.
"""
import os
import sqlite3
import time

from . import config


class Memory:
    def __init__(self, db_path=None):
        self.db_path = db_path or config.db_path(config.load_config())
        os.makedirs(os.path.dirname(self.db_path), exist_ok=True)
        self.conn = sqlite3.connect(self.db_path, check_same_thread=False)
        self.conn.row_factory = sqlite3.Row
        self.conn.execute("PRAGMA journal_mode=WAL")
        self._create_tables()
        self._fts = self._init_fts()

    # ------------------------------------------------------------------
    # Schema
    # ------------------------------------------------------------------
    def _create_tables(self):
        c = self.conn
        c.execute(
            """CREATE TABLE IF NOT EXISTS sessions(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT DEFAULT 'New chat',
                created_at REAL
            )"""
        )
        c.execute(
            """CREATE TABLE IF NOT EXISTS messages(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id INTEGER NOT NULL,
                role TEXT NOT NULL,
                content TEXT,
                created_at REAL
            )"""
        )
        c.execute(
            """CREATE TABLE IF NOT EXISTS memory(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                content TEXT NOT NULL,
                created_at REAL
            )"""
        )
        c.execute(
            """CREATE TABLE IF NOT EXISTS goals(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                steps TEXT,
                status TEXT DEFAULT 'active',
                created_at REAL
            )"""
        )
        c.execute(
            """CREATE TABLE IF NOT EXISTS memory_vec(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                content TEXT NOT NULL,
                vector TEXT,
                created_at REAL
            )"""
        )
        c.commit()

    def _init_fts(self):
        try:
            self.conn.execute(
                """CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts
                   USING fts5(content, content_rowid)"""
            )
            # Keep FTS roughly in sync for existing rows.
            self.conn.execute(
                """INSERT INTO messages_fts(messages_fts)
                   VALUES('rebuild')"""
            )
            self.conn.commit()
            return "fts5"
        except sqlite3.OperationalError:
            return "like"

    # ------------------------------------------------------------------
    # Sessions
    # ------------------------------------------------------------------
    def new_session(self, title=None):
        title = title or "New chat"
        cur = self.conn.execute(
            "INSERT INTO sessions(title, created_at) VALUES(?, ?)",
            (title, time.time()),
        )
        self.conn.commit()
        return cur.lastrowid

    def list_sessions(self, limit=20):
        rows = self.conn.execute(
            "SELECT id, title, created_at FROM sessions ORDER BY id DESC LIMIT ?",
            (limit,),
        ).fetchall()
        return [dict(r) for r in rows]

    def set_title(self, session_id, title):
        self.conn.execute(
            "UPDATE sessions SET title=? WHERE id=?", (title, session_id)
        )
        self.conn.commit()

    # ------------------------------------------------------------------
    # Messages
    # ------------------------------------------------------------------
    def add_message(self, session_id, role, content):
        content = content or ""
        cur = self.conn.execute(
            "INSERT INTO messages(session_id, role, content, created_at) "
            "VALUES(?, ?, ?, ?)",
            (session_id, role, content, time.time()),
        )
        self.conn.commit()
        if self._fts == "fts5":
            try:
                self.conn.execute(
                    "INSERT INTO messages_fts(content, content_rowid) VALUES(?, ?)",
                    (content, cur.lastrowid),
                )
                self.conn.commit()
            except sqlite3.Error:
                pass
        return cur.lastrowid

    def get_messages(self, session_id, limit=40):
        """Return OpenAI-style history [{role, content}, ...]."""
        rows = self.conn.execute(
            """SELECT role, content FROM messages
               WHERE session_id=? ORDER BY id DESC LIMIT ?""",
            (session_id, limit),
        ).fetchall()
        out = []
        for r in reversed(rows):
            out.append({"role": r["role"], "content": r["content"]})
        return out

    def remove_last_message(self, session_id, role=None):
        """Delete the last message of a session (optionally only of a role).

        Returns the removed message dict or None.
        """
        if role:
            row = self.conn.execute(
                """SELECT id, role, content FROM messages WHERE session_id=?
                   AND role=? ORDER BY id DESC LIMIT 1""",
                (session_id, role),
            ).fetchone()
        else:
            row = self.conn.execute(
                """SELECT id, role, content FROM messages WHERE session_id=?
                   ORDER BY id DESC LIMIT 1""",
                (session_id,),
            ).fetchone()
        if not row:
            return None
        self.conn.execute("DELETE FROM messages WHERE id=?", (row["id"],))
        self.conn.commit()
        return dict(row)

    def remove_last_exchange(self, session_id):
        """Remove the last user+assistant pair. Returns removed count."""
        removed = 0
        if self.remove_last_message(session_id, role="assistant"):
            removed += 1
        if self.remove_last_message(session_id, role="user"):
            removed += 1
        return removed

    def last_user_message(self, session_id):
        """Return the most recent user message content or None."""
        row = self.conn.execute(
            """SELECT content FROM messages WHERE session_id=? AND role='user'
               ORDER BY id DESC LIMIT 1""",
            (session_id,),
        ).fetchone()
        return row["content"] if row else None

    def clear_session(self, session_id):
        self.conn.execute(
            "DELETE FROM messages WHERE session_id=?", (session_id,)
        )
        self.conn.commit()

    # ------------------------------------------------------------------
    # Long-term memory (facts)
    # ------------------------------------------------------------------
    def add_fact(self, content):
        cur = self.conn.execute(
            "INSERT INTO memory(content, created_at) VALUES(?, ?)",
            (content, time.time()),
        )
        self.conn.commit()
        return cur.lastrowid

    def list_facts(self, limit=50):
        rows = self.conn.execute(
            "SELECT id, content FROM memory ORDER BY id DESC LIMIT ?", (limit,)
        ).fetchall()
        return [dict(r) for r in rows]

    def search_facts(self, query, limit=10):
        if self._fts == "fts5":
            rows = self.conn.execute(
                """SELECT m.id, m.content FROM memory m
                   JOIN messages_fts f ON f.content_rowid = m.id
                   WHERE messages_fts MATCH ? LIMIT ?""",
                (query, limit),
            ).fetchall()
            if rows:
                return [dict(r) for r in rows]
        like = "%" + query + "%"
        rows = self.conn.execute(
            "SELECT id, content FROM memory WHERE content LIKE ? LIMIT ?",
            (like, limit),
        ).fetchall()
        return [dict(r) for r in rows]

    # ------------------------------------------------------------------
    # Cross-session search (like Hermes session_search)
    # ------------------------------------------------------------------
    def search_messages(self, query, limit=10):
        """Search all stored messages by keyword."""
        if self._fts == "fts5":
            try:
                rows = self.conn.execute(
                    """SELECT m.id, m.role, m.content, m.session_id
                       FROM messages m
                       JOIN messages_fts f ON f.content_rowid = m.id
                       WHERE messages_fts MATCH ?
                       ORDER BY m.id DESC LIMIT ?""",
                    (query, limit),
                ).fetchall()
                if rows:
                    return [dict(r) for r in rows]
            except sqlite3.OperationalError:
                pass
        like = "%" + query + "%"
        rows = self.conn.execute(
            """SELECT id, role, content, session_id FROM messages
               WHERE content LIKE ? ORDER BY id DESC LIMIT ?""",
            (like, limit),
        ).fetchall()
        return [dict(r) for r in rows]

    # ------------------------------------------------------------------
    # Embedding memory (semantic search)
    # ------------------------------------------------------------------
    def add_embedding(self, content, vector):
        """Store a text chunk with its embedding vector (JSON list)."""
        import json as _json
        cur = self.conn.execute(
            "INSERT INTO memory_vec(content, vector, created_at) VALUES(?, ?, ?)",
            (content, _json.dumps(vector), time.time()),
        )
        self.conn.commit()
        return cur.lastrowid

    def search_embeddings(self, vector, limit=5):
        """Return most similar stored chunks by cosine similarity."""
        import json as _json
        import math
        if not vector:
            return []
        rows = self.conn.execute(
            "SELECT id, content, vector FROM memory_vec ORDER BY id DESC LIMIT 500"
        ).fetchall()
        results = []
        for r in rows:
            try:
                v = _json.loads(r["vector"])
            except Exception:
                continue
            if not v or len(v) != len(vector):
                continue
            dot = sum(a * b for a, b in zip(v, vector))
            na = math.sqrt(sum(a * a for a in v))
            nb = math.sqrt(sum(b * b for b in vector))
            if na == 0 or nb == 0:
                continue
            results.append((dot / (na * nb), r["content"]))
        results.sort(reverse=True)
        return [{"score": s, "content": c} for s, c in results[:limit]]

    # ------------------------------------------------------------------
    # Goals (planner)
    # ------------------------------------------------------------------
    def add_goal(self, title, steps):
        import json as _json
        cur = self.conn.execute(
            "INSERT INTO goals(title, steps, status, created_at) VALUES(?, ?, 'active', ?)",
            (title, _json.dumps(steps or []), time.time()),
        )
        self.conn.commit()
        return cur.lastrowid

    def list_goals(self, status=None):
        import json as _json
        if status:
            rows = self.conn.execute(
                "SELECT * FROM goals WHERE status=? ORDER BY id DESC", (status,)
            ).fetchall()
        else:
            rows = self.conn.execute("SELECT * FROM goals ORDER BY id DESC").fetchall()
        out = []
        for r in rows:
            d = dict(r)
            try:
                d["steps"] = _json.loads(d["steps"])
            except Exception:
                d["steps"] = []
            out.append(d)
        return out

    def update_goal(self, goal_id, **fields):
        import json as _json
        allowed = {"title", "steps", "status"}
        for key, value in fields.items():
            if key not in allowed:
                continue
            if key == "steps":
                value = _json.dumps(value or [])
            self.conn.execute(
                "UPDATE goals SET %s=? WHERE id=?" % key, (value, goal_id)
            )
        self.conn.commit()
        return True

    def remove_goal(self, goal_id):
        self.conn.execute("DELETE FROM goals WHERE id=?", (goal_id,))
        self.conn.commit()
        return True

    # ------------------------------------------------------------------
    # Advanced helpers
    # ------------------------------------------------------------------
    def get_messages_page(self, session_id, offset=0, limit=40):
        """Paginated history: returns (rows, total)."""
        total = self.conn.execute(
            "SELECT COUNT(*) AS n FROM messages WHERE session_id=?", (session_id,)
        ).fetchone()["n"]
        rows = self.conn.execute(
            """SELECT role, content FROM messages
               WHERE session_id=? ORDER BY id ASC LIMIT ? OFFSET ?""",
            (session_id, limit, offset),
        ).fetchall()
        return [dict(r) for r in rows], total

    def recent_messages(self, session_id, n=10):
        rows = self.conn.execute(
            """SELECT role, content FROM messages
               WHERE session_id=? ORDER BY id DESC LIMIT ?""",
            (session_id, n),
        ).fetchall()
        return [dict(r) for r in reversed(rows)]

    def stats(self):
        """Database-wide counters."""
        out = {}
        for table in ("sessions", "messages", "memory", "memory_vec", "goals"):
            out[table] = self.conn.execute(
                "SELECT COUNT(*) AS n FROM %s" % table
            ).fetchone()["n"]
        return out

    def dedupe_facts(self):
        """Remove duplicate long-term facts. Returns removed count."""
        rows = self.conn.execute("SELECT id, content FROM memory ORDER BY id").fetchall()
        seen = set()
        removed = 0
        for r in rows:
            key = r["content"].strip().lower()
            if key in seen:
                self.conn.execute("DELETE FROM memory WHERE id=?", (r["id"],))
                removed += 1
            else:
                seen.add(key)
        self.conn.commit()
        return removed

    def export_all(self):
        """Export sessions, messages, facts and goals as JSON."""
        import json as _json
        sessions = [dict(r) for r in self.conn.execute("SELECT * FROM sessions").fetchall()]
        messages = [dict(r) for r in self.conn.execute("SELECT * FROM messages").fetchall()]
        memory = [dict(r) for r in self.conn.execute("SELECT * FROM memory").fetchall()]
        goals = [dict(r) for r in self.conn.execute("SELECT * FROM goals").fetchall()]
        return _json.dumps({
            "sessions": sessions,
            "messages": messages,
            "memory": memory,
            "goals": goals,
        }, ensure_ascii=False, indent=2)

    def import_all(self, payload):
        """Import a JSON export (created by export_all)."""
        import json as _json
        data = _json.loads(payload) if isinstance(payload, str) else payload
        for row in data.get("sessions", []):
            self.conn.execute(
                "INSERT OR IGNORE INTO sessions(id, title, created_at) VALUES(?,?,?)",
                (row.get("id"), row.get("title", "New chat"), row.get("created_at", time.time())),
            )
        for row in data.get("messages", []):
            self.conn.execute(
                "INSERT OR IGNORE INTO messages(id, session_id, role, content, created_at) VALUES(?,?,?,?,?)",
                (row.get("id"), row.get("session_id"), row.get("role"), row.get("content"), row.get("created_at", time.time())),
            )
        for row in data.get("memory", []):
            self.conn.execute(
                "INSERT OR IGNORE INTO memory(id, content, created_at) VALUES(?,?,?)",
                (row.get("id"), row.get("content"), row.get("created_at", time.time())),
            )
        for row in data.get("goals", []):
            self.conn.execute(
                "INSERT OR IGNORE INTO goals(id, title, steps, status, created_at) VALUES(?,?,?,?,?)",
                (row.get("id"), row.get("title"), row.get("steps"), row.get("status", "active"), row.get("created_at", time.time())),
            )
        self.conn.commit()
        return True

    def close(self):
        try:
            self.conn.close()
        except Exception:
            pass
