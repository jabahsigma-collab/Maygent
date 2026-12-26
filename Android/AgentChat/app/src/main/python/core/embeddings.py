"""Semantic memory embeddings.

Uses the configured provider's OpenAI-compatible /embeddings endpoint when
available. Falls back to None (keyword search) for providers without an
embeddings endpoint (e.g. Anthropic).
"""
import json
import socket
import urllib.error
import urllib.request


def get_embedding(cfg, text):
    """Return an embedding vector (list of floats) or None."""
    if not text:
        return None
    api_type = cfg.get("api_type") or "openai-compatible"
    if api_type != "openai-compatible":
        return None
    base = (cfg.get("base_url") or "").rstrip("/")
    if not base:
        return None
    url = base + "/embeddings"
    body = {
        "model": cfg.get("model") or "text-embedding-3-small",
        "input": text[:4000],
    }
    headers = {
        "Content-Type": "application/json",
        "Authorization": "Bearer %s" % cfg.get("api_key", ""),
    }
    req = urllib.request.Request(
        url, data=json.dumps(body).encode("utf-8"), headers=headers, method="POST"
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            data = json.loads(resp.read().decode("utf-8", "replace"))
        return data["data"][0]["embedding"]
    except Exception:
        return None
