"""Maygent agent loop.

Flow of one turn:
  history -> system prompt -> LLM -> tool-calls? -> execute tools -> loop -> answer

Extras:
  * observers / on_step callbacks for UIs
  * streaming final answers (stream_callback)
  * token usage tracking
  * provider fallback handled by core.llm
  * self-improvement hooks (configurable in config.json -> features)
  * model routing (cheap model for simple asks, powerful for complex)
  * trajectory logging (data/trajectories)
"""
import copy
import json

from . import config, llm, prompts, features, mcp, plugins, embeddings, trajectory
from . import tools as tools_pkg
from .memory import Memory
from .skills import Skills


class Agent:
    def __init__(self, cfg=None, memory=None, skills=None):
        self.cfg = cfg or config.load_config()
        self.memory = memory or Memory(config.db_path(self.cfg))
        self.skills = skills or Skills()
        self.ctx = tools_pkg.ToolContext(self.memory, self.skills, self.cfg)
        self.max_iterations = self.cfg.get("agent", {}).get("max_iterations", 8)
        self.max_tokens = self.cfg.get("agent", {}).get("max_tokens", 2000)
        self.device = self.cfg.get("device", "")
        self.turn_count = 0
        self.usage = {"prompt_tokens": 0, "completion_tokens": 0, "total_tokens": 0}
        self.observers = []
        self._load_extensions()

    # ------------------------------------------------------------------
    # Observers (UI hooks)
    # ------------------------------------------------------------------
    def add_observer(self, fn):
        """fn(event: dict) is called for llm/tool/final events."""
        self.observers.append(fn)
        return fn

    def _emit(self, event):
        event.setdefault("ts", None)
        for fn in list(self.observers):
            try:
                fn(event)
            except Exception:
                pass

    def _add_usage(self, usage):
        for key in self.usage:
            self.usage[key] += (usage or {}).get(key, 0)

    # ------------------------------------------------------------------
    # Setup
    # ------------------------------------------------------------------
    def _load_extensions(self):
        """Load plugins and MCP tools (feature-gated)."""
        feat = self.cfg.get("features", {})
        try:
            if feat.get("plugins"):
                plugins.load_plugins(
                    self.cfg, tools_pkg.register_tool, self.memory, self.skills
                )
        except Exception as e:
            print("[plugins] load error: %s" % e)
        try:
            if feat.get("mcp"):
                mcp.load_mcp_tools(self.cfg, tools_pkg.register_tool)
        except Exception as e:
            print("[mcp] load error: %s" % e)

    def system_prompt(self):
        return prompts.build_system_prompt(
            self.cfg, self.skills, self.memory, device=self.device
        )

    def _route_model(self, user_message):
        """Model routing: cheap model for simple asks, powerful for complex."""
        r = self.cfg.get("routing", {}) or {}
        if not self.cfg.get("features", {}).get("routing"):
            return self.cfg
        simple = r.get("simple_model") or ""
        complex_m = r.get("complex_model") or ""
        if not simple or not complex_m:
            return self.cfg
        text = (user_message or "").lower()
        keywords = [str(k).lower() for k in r.get("complex_keywords", [])]
        model = complex_m if any(k in text for k in keywords) else simple
        cfg2 = copy.deepcopy(self.cfg)
        cfg2["provider"]["model"] = model
        cfg2["routing"]["active_model"] = model
        return cfg2

    # ------------------------------------------------------------------
    # Main loop
    # ------------------------------------------------------------------
    def chat(self, user_message, session_id=None, on_step=None, stream_callback=None,
             add_user=True):
        """Run one user turn. Returns the assistant's final text answer.

        on_step(event: dict)   - progress hook (llm / tool / final events)
        stream_callback(text)  - called with final answer text as it streams
        add_user=False         - don't store the user message (used by retry)
        """
        user_message = user_message or ""
        if not session_id:
            session_id = self._ensure_session()

        self.turn_count += 1
        if add_user:
            self.memory.add_message(session_id, "user", user_message)

        history = self._maybe_compress(session_id)
        messages = [{"role": "system", "content": self.system_prompt()}]
        feat = self.cfg.get("features", {})
        if feat.get("session_search"):
            past_ctx = self._retrieve_past_sessions(user_message)
            if past_ctx:
                messages.append({"role": "system", "content": past_ctx})
        messages.extend(history)

        schemas = tools_pkg.get_tool_schemas(self.cfg)
        tool_trace = []
        tool_calls_total = 0
        traj_steps = []
        active_cfg = self._route_model(user_message)
        model_name = active_cfg.get("provider", {}).get("model", "?")

        for iteration in range(self.max_iterations):
            try:
                result = self._call_llm(
                    active_cfg, messages, schemas,
                    on_step=on_step, stream_callback=stream_callback,
                    iteration=iteration,
                )
            except llm.LLMError as e:
                err = "LLM error: %s" % e
                self._emit({"type": "error", "message": err})
                self.memory.add_message(session_id, "assistant", err)
                return err

            text = result.get("text") or ""
            tool_calls = result.get("tool_calls") or []
            self._add_usage(result.get("usage"))

            if tool_calls:
                tool_calls_total += len(tool_calls)
                messages.append({
                    "role": "assistant",
                    "content": text or None,
                    "tool_calls": tool_calls,
                })
                for tc in tool_calls:
                    fn = tc.get("function", {})
                    name = fn.get("name", "")
                    try:
                        args = json.loads(fn.get("arguments") or "{}")
                    except json.JSONDecodeError:
                        args = {}
                    out = tools_pkg.execute_tool(name, args, self.ctx)
                    tool_trace.append("tool: %s(%s) -> %s" % (
                        name, json.dumps(args, ensure_ascii=False)[:200], out[:300]
                    ))
                    traj_steps.append({
                        "type": "tool", "name": name,
                        "args": args, "result": out[:300],
                    })
                    event = {"type": "tool", "name": name, "args": args, "result": out[:200]}
                    self._emit(event)
                    if on_step:
                        on_step(event)
                    messages.append({
                        "role": "tool",
                        "tool_call_id": tc.get("id", ""),
                        "name": name,
                        "content": out,
                    })
                continue

            # Final answer.
            final = text or "(empty response)"
            self.memory.add_message(session_id, "assistant", final)
            self._maybe_title(session_id, user_message)
            self._index_embeddings(user_message)
            self._index_embeddings(final)
            self._after_turn(session_id, tool_calls_total, tool_trace)
            trajectory.log_turn(
                self.cfg, session_id, user_message, model_name,
                traj_steps, final,
            )
            self._emit({"type": "final", "answer": final, "usage": dict(self.usage)})
            if on_step:
                on_step({"type": "final", "answer": final})
            return final

        fallback = "Stopped after %s tool iterations without a final answer." % self.max_iterations
        self.memory.add_message(session_id, "assistant", fallback)
        return fallback

    def _call_llm(self, cfg, messages, schemas, on_step=None, stream_callback=None, iteration=0):
        """Call the LLM; use streaming when a stream_callback is provided."""
        if not stream_callback:
            result = llm.chat(cfg, messages, tools=schemas, max_tokens=self.max_tokens)
            self._emit({"type": "llm", "model": cfg.get("provider", {}).get("model"),
                        "text": (result.get("text") or "")[:200], "iteration": iteration})
            if on_step:
                on_step({"type": "llm", "iteration": iteration})
            return result

        def on_text(piece):
            try:
                stream_callback(piece)
            except Exception:
                pass

        def on_tool(name):
            if on_step:
                on_step({"type": "tool_call", "name": name})

        return llm.chat_stream(cfg, messages, tools=schemas, max_tokens=self.max_tokens,
                               on_text=on_text, on_tool=on_tool)

    def stream(self, user_message, on_token):
        """Direct streaming completion (no tools) for quick mode."""
        history = self.memory.get_messages(self._ensure_session(), limit=20)
        messages = [{"role": "system", "content": self.system_prompt()}]
        messages.extend(history)
        messages.append({"role": "user", "content": user_message})
        return llm.stream(self.cfg, messages, on_token, max_tokens=self.max_tokens)

    # ------------------------------------------------------------------
    # Self-improvement
    # ------------------------------------------------------------------
    def _after_turn(self, session_id, tool_calls_total, tool_trace):
        feat = self.cfg.get("features", {})
        if feat.get("auto_memory"):
            every = max(1, int(feat.get("auto_memory_every", 3)))
            if self.turn_count % every == 0:
                added = self._run_auto_memory(session_id)
                if added:
                    self._emit({"type": "memory", "added": added})
        if feat.get("auto_skills"):
            min_tools = max(1, int(feat.get("auto_skills_min_tools", 2)))
            if tool_calls_total >= min_tools:
                path = self._run_auto_skill(session_id, tool_trace)
                if path:
                    self._emit({"type": "skill", "path": path})

    def _run_auto_memory(self, session_id):
        history = self.memory.get_messages(session_id, limit=12)
        text = "\n".join("%s: %s" % (m["role"], m["content"]) for m in history)
        facts = features.extract_facts(self.cfg, text)
        existing = {f["content"] for f in self.memory.list_facts(limit=200)}
        added = 0
        for fact in facts:
            if fact and fact not in existing:
                self.memory.add_fact(fact)
                existing.add(fact)
                added += 1
        return added

    def _run_auto_skill(self, session_id, tool_trace):
        history = self.memory.get_messages(session_id, limit=12)
        text = "\n".join("%s: %s" % (m["role"], m["content"]) for m in history)
        result = features.create_skill_from_turn(self.cfg, text, "\n".join(tool_trace))
        if not result:
            return None
        name, description, body = result
        try:
            return self.skills.create_skill(name, description, body)
        except OSError:
            return None

    # ------------------------------------------------------------------
    # Context helpers
    # ------------------------------------------------------------------
    def _retrieve_past_sessions(self, query):
        """Return relevant past messages as a context string."""
        feat = self.cfg.get("features", {})
        top = max(1, int(feat.get("session_search_top", 3)))
        rows = self.memory.search_messages(query, limit=top)
        if not rows:
            return ""
        lines = []
        for r in rows:
            lines.append("[session %s] %s: %s" % (r["session_id"], r["role"], r["content"][:250]))
        return "Relevant past conversations:\n" + "\n".join(lines)

    def _maybe_compress(self, session_id):
        """Summarize old history when it grows beyond the threshold."""
        feat = self.cfg.get("features", {})
        if not feat.get("compress"):
            return self.memory.get_messages(session_id, limit=40)
        threshold = max(4, int(feat.get("compress_threshold", 20)))
        history = self.memory.get_messages(session_id, limit=200)
        if len(history) <= threshold:
            return history
        split = len(history) // 2
        old_part, recent = history[:split], history[split:]
        summary = self._summarize(old_part)
        if summary:
            return [{"role": "system", "content": "Earlier conversation summary:\n" + summary}] + recent
        return recent

    def _summarize(self, messages):
        text = "\n".join("%s: %s" % (m["role"], m["content"]) for m in messages)
        if not text:
            return ""
        try:
            result = llm.chat(
                self.cfg,
                [
                    {"role": "system", "content": "Summarize this conversation briefly, keeping key facts, decisions and tasks."},
                    {"role": "user", "content": text[-6000:]},
                ],
                tools=None,
                max_tokens=400,
            )
            return (result.get("text") or "").strip()
        except llm.LLMError:
            return ""

    def _index_embeddings(self, text):
        feat = self.cfg.get("features", {})
        if not feat.get("embeddings") or not text:
            return
        try:
            vector = embeddings.get_embedding(self.cfg, text)
            if vector:
                self.memory.add_embedding(text, vector)
        except Exception:
            pass

    # ------------------------------------------------------------------
    # Session helpers
    # ------------------------------------------------------------------
    def _ensure_session(self):
        sessions = self.memory.list_sessions(limit=1)
        if sessions:
            return sessions[0]["id"]
        return self.memory.new_session()

    def _maybe_title(self, session_id, user_message):
        try:
            sessions = self.memory.list_sessions(limit=1)
            if sessions and sessions[0]["id"] == session_id:
                cur = self.memory.conn.execute(
                    "SELECT COUNT(*) AS n FROM messages WHERE session_id=?", (session_id,)
                ).fetchone()
                if cur and cur["n"] <= 3:
                    title = user_message.strip().replace("\n", " ")[:40]
                    self.memory.set_title(session_id, title or "New chat")
        except Exception:
            pass

    def retry(self, session_id, on_step=None, stream_callback=None):
        """Regenerate the answer for the last user message."""
        last_user = self.memory.last_user_message(session_id)
        if not last_user:
            return "Nothing to retry: no previous user message."
        self.memory.remove_last_message(session_id, role="assistant")
        self.turn_count -= 1
        return self.chat(last_user, session_id=session_id,
                         on_step=on_step, stream_callback=stream_callback,
                         add_user=False)

    def undo(self, session_id):
        """Remove the last user+assistant exchange."""
        removed = self.memory.remove_last_exchange(session_id)
        return "Removed %s message(s)." % removed

    def new_session(self, title=None):
        return self.memory.new_session(title)

    def get_usage(self):
        return dict(self.usage)

    def close(self):
        try:
            self.memory.close()
        except Exception:
            pass
