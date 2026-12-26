"""LLM provider adapters built on urllib.request (no third-party deps).

Features:
  * openai-compatible transport (OpenAI, OpenRouter, Ollama, custom) with
    streaming (including tool-call deltas) and usage tracking
  * native Anthropic transport
  * automatic retries with exponential backoff for transient errors
    (HTTP 429/5xx, timeouts, network drops)
  * provider fallback chain: provider.fallbacks = [ {...}, {...} ]
  * configurable temperature / top_p via cfg["agent"]

All functions return OpenAI-style structures so the rest of the agent
never cares which provider is configured.
"""
import json
import socket
import time
import urllib.error
import urllib.request

DEFAULT_TIMEOUT = 90
RETRIES = 3
RETRY_BACKOFF = 1.5
socket.setdefaulttimeout(DEFAULT_TIMEOUT)


class LLMError(Exception):
    """Raised when a provider call fails after retries/fallbacks."""


def _now():
    return time.time()


# --------------------------------------------------------------------------
# HTTP plumbing
# --------------------------------------------------------------------------

def _http_json(url, body, headers, method="POST", timeout=None):
    """Perform an HTTP request with a JSON body. Returns parsed JSON."""
    timeout = timeout or DEFAULT_TIMEOUT
    data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace") if hasattr(e, "read") else ""
        raise LLMError("HTTP %s from provider: %s" % (e.code, raw[:500]))
    except urllib.error.URLError as e:
        raise LLMError("Network error: %s" % e.reason)
    except socket.timeout:
        raise LLMError("Provider call timed out after %ss" % timeout)
    try:
        return json.loads(raw)
    except json.JSONDecodeError:
        raise LLMError("Provider returned non-JSON: %s" % raw[:300])


def _is_retryable(error):
    """True when a retry could plausibly help."""
    msg = str(error)
    return (
        "HTTP 429" in msg
        or "HTTP 5" in msg
        or "timed out" in msg
        or "Network error" in msg
    )


def _with_retries(fn, retries=RETRIES, backoff=RETRY_BACKOFF):
    """Call fn() retrying transient errors with exponential backoff."""
    last = None
    for attempt in range(retries):
        try:
            return fn()
        except LLMError as e:
            last = e
            if attempt == retries - 1 or not _is_retryable(e):
                raise
            time.sleep(backoff * (2 ** attempt))
    raise last or LLMError("unknown failure")


def _bearer_headers(cfg, extra=None):
    headers = {
        "Content-Type": "application/json",
        "Authorization": "Bearer %s" % cfg.get("api_key", ""),
    }
    if extra:
        headers.update(extra)
    return headers


def _sampling_params(cfg):
    """temperature/top_p from cfg['agent'] when present."""
    agent_cfg = cfg.get("agent", {}) or {}
    params = {}
    if agent_cfg.get("temperature") is not None:
        params["temperature"] = float(agent_cfg["temperature"])
    if agent_cfg.get("top_p") is not None:
        params["top_p"] = float(agent_cfg["top_p"])
    return params


def _extract_usage(data):
    """Pull usage stats out of an OpenAI-style response."""
    u = (data or {}).get("usage") or {}
    return {
        "prompt_tokens": u.get("prompt_tokens", 0),
        "completion_tokens": u.get("completion_tokens", 0),
        "total_tokens": u.get("total_tokens", 0),
    }


# --------------------------------------------------------------------------
# OpenAI-compatible transport
# --------------------------------------------------------------------------

def chat_openai(cfg, messages, tools=None, max_tokens=None):
    url = cfg["base_url"].rstrip("/") + "/chat/completions"
    body = {
        "model": cfg["model"],
        "messages": messages,
        "max_tokens": max_tokens or 2000,
    }
    body.update(_sampling_params(cfg))
    if tools:
        body["tools"] = tools
        body["tool_choice"] = "auto"

    def call():
        data = _http_json(url, body, _bearer_headers(cfg))
        try:
            msg = data["choices"][0]["message"]
        except (KeyError, IndexError):
            raise LLMError("Unexpected provider response: %s" % json.dumps(data)[:400])
        return {
            "text": msg.get("content") or "",
            "tool_calls": msg.get("tool_calls") or [],
            "raw": data,
            "usage": _extract_usage(data),
        }

    return _with_retries(call)


def _stream_lines(req):
    with urllib.request.urlopen(req, timeout=DEFAULT_TIMEOUT) as resp:
        for line in resp:
            yield line.decode("utf-8", "replace").strip()


def chat_openai_stream(cfg, messages, tools=None, max_tokens=None,
                       on_text=None, on_tool=None):
    """Stream a completion, including tool-call deltas.

    on_text(str)  - called for every text delta
    on_tool(name) - called once when a tool name arrives
    Returns the same dict shape as chat_openai (tool_calls parsed).
    """
    url = cfg["base_url"].rstrip("/") + "/chat/completions"
    body = {
        "model": cfg["model"],
        "messages": messages,
        "max_tokens": max_tokens or 2000,
        "stream": True,
        "stream_options": {"include_usage": True},
    }
    body.update(_sampling_params(cfg))
    if tools:
        body["tools"] = tools
        body["tool_choice"] = "auto"

    headers = _bearer_headers(cfg)
    req = urllib.request.Request(url, data=json.dumps(body).encode("utf-8"),
                                 headers=headers, method="POST")

    text_parts = []
    tool_acc = {}          # index -> {id, name, arguments}
    tool_order = []
    usage = {"prompt_tokens": 0, "completion_tokens": 0, "total_tokens": 0}

    try:
        for line in _stream_lines(req):
            if not line.startswith("data:"):
                continue
            payload = line[5:].strip()
            if payload == "[DONE]":
                break
            try:
                obj = json.loads(payload)
            except json.JSONDecodeError:
                continue

            if obj.get("usage"):
                usage = _extract_usage(obj)

            choices = obj.get("choices") or []
            if not choices:
                continue
            delta = choices[0].get("delta") or {}

            piece = delta.get("content")
            if piece:
                text_parts.append(piece)
                if on_text:
                    on_text(piece)

            for tc in delta.get("tool_calls") or []:
                idx = tc.get("index", 0)
                entry = tool_acc.setdefault(idx, {"id": "", "name": "", "arguments": ""})
                if tc.get("id"):
                    entry["id"] = tc["id"]
                fn = tc.get("function") or {}
                if fn.get("name"):
                    entry["name"] = fn["name"]
                    if on_tool:
                        on_tool(fn["name"])
                if fn.get("arguments"):
                    entry["arguments"] += fn["arguments"]
                if idx not in tool_order:
                    tool_order.append(idx)
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace") if hasattr(e, "read") else ""
        raise LLMError("HTTP %s from provider: %s" % (e.code, raw[:400]))
    except (urllib.error.URLError, socket.timeout) as e:
        raise LLMError("Streaming error: %s" % e)

    tool_calls = []
    for idx in tool_order:
        entry = tool_acc[idx]
        if entry["name"]:
            tool_calls.append({
                "id": entry["id"] or ("call_%s" % idx),
                "type": "function",
                "function": {
                    "name": entry["name"],
                    "arguments": entry["arguments"] or "{}",
                },
            })

    return {
        "text": "".join(text_parts),
        "tool_calls": tool_calls,
        "raw": {},
        "usage": usage,
    }


# --------------------------------------------------------------------------
# Anthropic transport
# --------------------------------------------------------------------------

def _anthropic_headers(cfg):
    return {
        "Content-Type": "application/json",
        "x-api-key": cfg.get("api_key", ""),
        "anthropic-version": "2023-06-01",
    }


def _to_anthropic_messages(messages):
    """Convert OpenAI-style messages to Anthropic format.

    Returns (system_text, anthropic_messages).
    """
    system_parts = []
    conv = []
    pending_tool_results = []

    def flush_tool_results():
        if pending_tool_results:
            conv.append({"role": "user", "content": pending_tool_results})
            pending_tool_results[:] = []

    for m in messages:
        role = m.get("role", "")
        if role == "system":
            system_parts.append(m.get("content", ""))
            continue
        if role == "user":
            flush_tool_results()
            conv.append({"role": "user", "content": m.get("content", "")})
        elif role == "assistant":
            flush_tool_results()
            blocks = []
            text = m.get("content") or ""
            if text:
                blocks.append({"type": "text", "text": text})
            for tc in m.get("tool_calls", []) or []:
                fn = tc.get("function", {})
                try:
                    args = json.loads(fn.get("arguments") or "{}")
                except json.JSONDecodeError:
                    args = {}
                blocks.append({
                    "type": "tool_use",
                    "id": tc.get("id", ""),
                    "name": fn.get("name", ""),
                    "input": args,
                })
            conv.append({"role": "assistant", "content": blocks})
        elif role == "tool":
            pending_tool_results.append({
                "type": "tool_result",
                "tool_use_id": m.get("tool_call_id", ""),
                "content": m.get("content", ""),
            })
    flush_tool_results()
    return "\n".join(system_parts), conv


def chat_anthropic(cfg, messages, tools=None, max_tokens=None):
    url = cfg["base_url"].rstrip("/") + "/v1/messages"
    system, conv = _to_anthropic_messages(messages)
    body = {
        "model": cfg["model"],
        "max_tokens": max_tokens or 2000,
        "system": system,
        "messages": conv,
    }
    body.update(_sampling_params(cfg))
    if tools:
        body["tools"] = [
            {
                "name": t["name"],
                "description": t.get("description", ""),
                "input_schema": t.get("parameters", {"type": "object", "properties": {}}),
            }
            for t in tools
        ]

    def call():
        data = _http_json(url, body, _anthropic_headers(cfg))
        text_parts = []
        tool_calls = []
        for block in data.get("content", []):
            if block.get("type") == "text":
                text_parts.append(block.get("text", ""))
            elif block.get("type") == "tool_use":
                tool_calls.append({
                    "id": block.get("id", ""),
                    "type": "function",
                    "function": {
                        "name": block.get("name", ""),
                        "arguments": json.dumps(block.get("input", {})),
                    },
                })
        return {
            "text": "".join(text_parts),
            "tool_calls": tool_calls,
            "raw": data,
            "usage": _extract_usage(data),
        }

    return _with_retries(call)


# --------------------------------------------------------------------------
# Provider chain (fallbacks) and dispatcher
# --------------------------------------------------------------------------

def _provider_chain(cfg):
    """Return [primary, fallback, ...] provider dicts (normalized)."""
    primary = cfg.get("provider", {}) or {}
    fallbacks = primary.get("fallbacks") or []
    chain = [primary]
    for fb in fallbacks:
        merged = dict(primary)
        merged.pop("fallbacks", None)
        merged.update(fb or {})
        chain.append(merged)
    return chain


def chat(cfg, messages, tools=None, max_tokens=None):
    """Call the configured provider (with retries + fallbacks).

    Returns {"text", "tool_calls", "raw", "usage"}.
    """
    last_error = None
    for provider in _provider_chain(cfg):
        api_type = provider.get("api_type") or "openai-compatible"
        try:
            if api_type == "anthropic":
                return chat_anthropic(provider, messages, tools=tools, max_tokens=max_tokens)
            return chat_openai(provider, messages, tools=tools, max_tokens=max_tokens)
        except LLMError as e:
            last_error = e
            continue
    raise LLMError("All providers failed. Last error: %s" % last_error)


def chat_stream(cfg, messages, tools=None, max_tokens=None,
                on_text=None, on_tool=None):
    """Streaming chat with tool support (OpenAI-compatible providers).

    Anthropic providers fall back to a single non-streamed call.
    Returns the same shape as chat().
    """
    provider = _provider_chain(cfg)[0]
    api_type = provider.get("api_type") or "openai-compatible"
    if api_type == "anthropic":
        result = chat_anthropic(provider, messages, tools=tools, max_tokens=max_tokens)
        if on_text and result["text"]:
            on_text(result["text"])
        return result
    return chat_openai_stream(provider, messages, tools=tools, max_tokens=max_tokens,
                              on_text=on_text, on_tool=on_tool)


def stream(cfg, messages, on_token, max_tokens=None):
    """Plain text streaming (quick mode, no tools)."""
    provider = _provider_chain(cfg)[0]
    api_type = provider.get("api_type") or "openai-compatible"
    if api_type == "anthropic":
        result = chat_anthropic(provider, messages, tools=None, max_tokens=max_tokens)
        on_token(result["text"])
        return result["text"]
    chat_openai_stream(provider, messages, tools=None, max_tokens=max_tokens,
                       on_text=on_token)
    return None


# --------------------------------------------------------------------------
# Connection test
# --------------------------------------------------------------------------

def test_connection(cfg):
    """Try to reach the provider. Returns (ok: bool, message: str)."""
    provider = cfg.get("provider", {}) or {}
    api_type = provider.get("api_type") or "openai-compatible"
    try:
        if api_type == "anthropic":
            url = provider["base_url"].rstrip("/") + "/v1/messages"
            body = {
                "model": provider["model"],
                "max_tokens": 1,
                "messages": [{"role": "user", "content": "ping"}],
            }
            _http_json(url, body, _anthropic_headers(provider))
            return True, "OK (Anthropic endpoint responds)"
        url = provider["base_url"].rstrip("/") + "/models"
        req = urllib.request.Request(url, headers=_bearer_headers(provider), method="GET")
        with urllib.request.urlopen(req, timeout=20) as resp:
            data = json.loads(resp.read().decode("utf-8", "replace"))
        count = len(data.get("data", [])) if isinstance(data, dict) else 0
        return True, "OK (%s models listed)" % count
    except Exception as e:
        return False, str(e)
