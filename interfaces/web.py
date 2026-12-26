"""Web chat interface built on http.server (no Flask).

HTML, CSS and JS live separately under interfaces/web_static/<feature>/:
  chat/     -> chat page (index.html, style.css, app.js)
  settings/ -> settings page (index.html, style.css, app.js)

Endpoints:
  GET  /                    chat page
  GET  /settings            settings page
  GET  /chat/<file>         static files (style.css, app.js)
  GET  /settings/<file>     static files
  GET  /api/status          provider/model info
  POST /api/chat            full agent turn (tools enabled) -> JSON {reply}
  POST /api/stream          direct streaming completion (quick mode) -> SSE
  GET  /api/settings        current feature flags
  POST /api/settings        update feature flags -> JSON {ok}
"""
import json
import os
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from core import config, llm, cron, plugins, subagents, a2a, trajectory
from core.agent import Agent

STATIC_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "web_static")

MIME = {
    ".html": "text/html; charset=utf-8",
    ".css": "text/css; charset=utf-8",
    ".js": "application/javascript; charset=utf-8",
    ".json": "application/json; charset=utf-8",
    ".svg": "image/svg+xml",
    ".png": "image/png",
}


class WebChat:
    def __init__(self, cfg):
        self.cfg = cfg
        self.agent = Agent(cfg)
        self.lock = threading.Lock()

    def run(self):
        host = self.cfg.get("web", {}).get("host", "127.0.0.1")
        port = int(self.cfg.get("web", {}).get("port", 8765))
        server = ThreadingHTTPServer((host, port), self._handler())
        print("Maygent web chat: http://%s:%s" % (host, port))
        cron_thread, cron_stop = cron.start_scheduler(self.cfg, lambda: Agent(self.cfg))
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            print("\nStopping web server...")
            cron_stop.set()
            self.agent.close()
            server.shutdown()

    def _handler(self):
        outer = self

        class Handler(BaseHTTPRequestHandler):
            # ----------------------------------------------------------
            # Routing
            # ----------------------------------------------------------
            def do_OPTIONS(self):
                self.send_response(204)
                self._cors_headers()
                self.end_headers()

            def do_GET(self):
                path = self.path.split("?")[0]

                if path in ("/", "/chat"):
                    self._serve_page("chat", "index.html")
                elif path == "/settings":
                    self._serve_page("settings", "index.html")
                elif path == "/tree":
                    self._serve_page("tree", "index.html")
                elif path == "/history":
                    self._serve_page("history", "index.html")
                elif path == "/memory":
                    self._serve_page("memory", "index.html")
                elif path in ("/chat/style.css", "/chat/app.js",
                              "/settings/style.css", "/settings/app.js",
                              "/tree/style.css", "/tree/app.js",
                              "/history/style.css", "/history/app.js",
                              "/memory/style.css", "/memory/app.js"):
                    self._serve_static(path)
                elif path in ("/api/status", "/status"):
                    self._api_status()
                elif path == "/api/settings":
                    self._api_get_settings()
                elif path == "/api/sessions":
                    self._api_sessions()
                elif path == "/api/cron":
                    self._send_json({"jobs": cron.list_jobs()})
                elif path == "/api/mcp":
                    self._send_json({"servers": outer.cfg.get("mcp_servers", {})})
                elif path == "/api/plugins":
                    self._send_json({"plugins": plugins.list_plugins()})
                elif path == "/api/tree":
                    self._send_json({"tree": subagents.load_tree()})
                elif path == "/api/memory":
                    self._send_json({"facts": outer.agent.memory.list_facts(limit=100)})
                elif path == "/api/goals":
                    self._send_json({"goals": outer.agent.memory.list_goals()})
                elif path == "/api/a2a":
                    self._send_json({"runs": a2a.list_runs()})
                elif path == "/api/trajectories":
                    self._send_json({"files": trajectory.list_files()})
                elif path == "/api/usage":
                    self._send_json({
                        "usage": outer.agent.get_usage(),
                        "stats": outer.agent.memory.stats(),
                    })
                elif path.startswith("/api/sessions/"):
                    self._api_session_detail(path)
                else:
                    self._send(404, "text/plain; charset=utf-8", b"Not found")

            def do_POST(self):
                path = self.path.split("?")[0]
                try:
                    length = int(self.headers.get("Content-Length") or 0)
                    body = self.rfile.read(length) if length else b"{}"
                    data = json.loads(body.decode("utf-8", "replace"))
                except Exception:
                    data = {}

                if path in ("/api/chat", "/chat", "/api/v1/chat", "/api/webhook"):
                    self._api_chat(data)
                elif path in ("/api/stream", "/stream", "/api/v1/stream"):
                    self._api_stream(data)
                elif path == "/api/settings":
                    self._api_save_settings(data)
                elif path == "/api/sessions/new":
                    self._api_new_session(data)
                elif path.startswith("/api/sessions/") and path.endswith("/delete"):
                    self._api_delete_session(path)
                elif path == "/api/a2a":
                    self._api_run_a2a(data)
                elif path == "/api/goals":
                    self._api_goals(data)
                elif path == "/api/briefing":
                    self._api_briefing(data)
                else:
                    self._send(404, "text/plain; charset=utf-8", b"Not found")

            # ----------------------------------------------------------
            # Static pages
            # ----------------------------------------------------------
            def _serve_page(self, feature, filename):
                self._serve_static("/%s/%s" % (feature, filename))

            def _serve_static(self, path):
                # path like /chat/app.js -> web_static/chat/app.js
                rel = path.lstrip("/")
                full = os.path.abspath(os.path.join(STATIC_DIR, rel))
                if not full.startswith(os.path.abspath(STATIC_DIR)):
                    self._send(403, "text/plain; charset=utf-8", b"Forbidden")
                    return
                if not os.path.isfile(full):
                    self._send(404, "text/plain; charset=utf-8", b"Not found")
                    return
                ext = os.path.splitext(full)[1].lower()
                ctype = MIME.get(ext, "application/octet-stream")
                try:
                    with open(full, "rb") as f:
                        payload = f.read()
                except OSError:
                    self._send(500, "text/plain; charset=utf-8", b"Read error")
                    return
                self._send(200, ctype, payload)

            # ----------------------------------------------------------
            # API
            # ----------------------------------------------------------
            def _api_status(self):
                p = outer.cfg.get("provider", {})
                self._send_json({
                    "provider": p.get("name") or "none",
                    "model": p.get("model") or "none",
                    "device": outer.cfg.get("device") or "?",
                })

            def _api_sessions(self):
                self._send_json({
                    "sessions": outer.agent.memory.list_sessions(limit=50)
                })

            def _api_session_detail(self, path):
                try:
                    sid = int(path.rsplit("/", 1)[-1])
                    messages = outer.agent.memory.get_messages(sid, limit=200)
                    sessions = outer.agent.memory.list_sessions(limit=200)
                    title = next((x.get("title") for x in sessions if x["id"] == sid), "")
                    self._send_json({"id": sid, "title": title, "messages": messages})
                except Exception as e:
                    self._send_json({"error": str(e)})

            def _api_new_session(self, data):
                sid = outer.agent.new_session(str(data.get("title") or "New chat"))
                self._send_json({"id": sid})

            def _api_delete_session(self, path):
                try:
                    sid = int(path.split("/")[-2])
                    outer.agent.memory.clear_session(sid)
                    self._send_json({"ok": True})
                except Exception as e:
                    self._send_json({"ok": False, "error": str(e)})

            def _api_run_a2a(self, data):
                try:
                    topic = str(data.get("topic") or "").strip()
                    if not topic:
                        self._send_json({"error": "topic is required"})
                        return
                    with outer.lock:
                        log = a2a.run_a2a(outer.cfg, topic, turns=int(data.get("turns") or 4))
                    self._send_json({"ok": True, "run": log})
                except Exception as e:
                    self._send_json({"ok": False, "error": str(e)})

            def _api_goals(self, data):
                try:
                    action = str(data.get("action") or "list")
                    if action == "list":
                        self._send_json({"goals": outer.agent.memory.list_goals()})
                        return
                    if action == "add":
                        gid = outer.agent.memory.add_goal(
                            str(data.get("title") or "Goal"), data.get("steps") or []
                        )
                        self._send_json({"ok": True, "id": gid})
                        return
                    if action == "complete":
                        outer.agent.memory.update_goal(int(data.get("goal_id")), status="done")
                        self._send_json({"ok": True})
                        return
                    if action == "remove":
                        outer.agent.memory.remove_goal(int(data.get("goal_id")))
                        self._send_json({"ok": True})
                        return
                    self._send_json({"ok": False, "error": "unknown action"})
                except Exception as e:
                    self._send_json({"ok": False, "error": str(e)})

            def _api_briefing(self, data):
                try:
                    import time as _time
                    today = _time.strftime("%Y-%m-%d")
                    with outer.lock:
                        result = llm.chat(
                            outer.cfg,
                            [
                                {"role": "system", "content": "Compose a short daily briefing: priorities, ideas, one piece of advice. Plain text, under 150 words."},
                                {"role": "user", "content": "Today is " + today},
                            ],
                            tools=None, max_tokens=400,
                        )
                    text = (result.get("text") or "").strip()
                    self._send_json({"ok": True, "briefing": text})
                except Exception as e:
                    self._send_json({"ok": False, "error": str(e)})

            def _api_get_settings(self):
                self._send_json({
                    "features": outer.cfg.get("features", {}),
                    "routing": outer.cfg.get("routing", {}),
                    "notifications": outer.cfg.get("notifications", {}),
                    "mcp_servers": outer.cfg.get("mcp_servers", {}),
                    "cron_jobs": outer.cfg.get("cron_jobs", []),
                })

            def _api_save_settings(self, data):
                try:
                    features = data.get("features", {})
                    if not isinstance(features, dict):
                        raise ValueError("features must be an object")
                    current = outer.cfg.setdefault("features", {})
                    _deep_update(current, features)
                    if "mcp_servers" in data and isinstance(data["mcp_servers"], dict):
                        outer.cfg["mcp_servers"] = data["mcp_servers"]
                    if "cron_jobs" in data and isinstance(data["cron_jobs"], list):
                        outer.cfg["cron_jobs"] = data["cron_jobs"]
                    if "routing" in data and isinstance(data["routing"], dict):
                        current_r = outer.cfg.setdefault("routing", {})
                        _deep_update(current_r, data["routing"])
                    if "notifications" in data and isinstance(data["notifications"], dict):
                        current_n = outer.cfg.setdefault("notifications", {})
                        _deep_update(current_n, data["notifications"])
                    config.save_config(outer.cfg)
                    # Refresh agent config view.
                    outer.agent.cfg = outer.cfg
                    self._send_json({"ok": True})
                except Exception as e:
                    self._send_json({"ok": False, "error": str(e)})

            def _api_chat(self, data):
                message = str(data.get("message") or "").strip()
                if not message:
                    self._send_json({"error": "empty message"})
                    return
                try:
                    session_id = data.get("session_id")
                    with outer.lock:
                        reply = outer.agent.chat(message, session_id=session_id)
                    self._send_json({"reply": reply})
                except Exception as e:
                    self._send_json({"error": str(e)})

            def _api_stream(self, data):
                message = str(data.get("message") or "").strip()
                if not message:
                    self._send(400, "text/plain; charset=utf-8", b"empty message")
                    return
                session_id = data.get("session_id")
                self.send_response(200)
                self._cors_headers()
                self.send_header("Content-Type", "text/event-stream; charset=utf-8")
                self.send_header("Cache-Control", "no-cache")
                self.send_header("Connection", "close")
                self.end_headers()
                try:
                    with outer.lock:
                        if session_id:
                            outer.agent.memory.add_message(session_id, "user", message)
                        outer.agent.stream(message, self._emit)
                    self.wfile.write(b"data: [DONE]\n\n")
                    self.wfile.flush()
                except Exception as e:
                    try:
                        self.wfile.write(("data: [ERROR] " + str(e) + "\n\n").encode("utf-8"))
                        self.wfile.flush()
                    except Exception:
                        pass

            def _emit(self, token):
                try:
                    self.wfile.write(("data: " + token + "\n\n").encode("utf-8"))
                    self.wfile.flush()
                except Exception:
                    pass

            # ----------------------------------------------------------
            # Helpers
            # ----------------------------------------------------------
            def _cors_headers(self):
                self.send_header("Access-Control-Allow-Origin", "*")
                self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
                self.send_header("Access-Control-Allow-Headers", "Content-Type")

            def _send(self, code, ctype, payload):
                self.send_response(code)
                self._cors_headers()
                self.send_header("Content-Type", ctype)
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

            def _send_json(self, obj):
                payload = json.dumps(obj, ensure_ascii=False).encode("utf-8")
                self.send_response(200)
                self._cors_headers()
                self.send_header("Content-Type", "application/json; charset=utf-8")
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

            def log_message(self, fmt, *args):
                pass  # quiet

        return Handler


def _deep_update(base, override):
    """Recursively merge override into base (in place)."""
    for key, value in override.items():
        if isinstance(value, dict) and isinstance(base.get(key), dict):
            _deep_update(base[key], value)
        else:
            base[key] = value


def run_web(cfg):
    if cfg.get("device") == "phone":
        cfg.setdefault("web", {})["host"] = "0.0.0.0"
    config.ensure_dirs()
    WebChat(cfg).run()
