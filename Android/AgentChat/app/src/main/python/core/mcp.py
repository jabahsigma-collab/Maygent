"""Minimal MCP (Model Context Protocol) client.

Supported transports:
  * stdio  -> {command, args}  (e.g. {"command": "npx", "args": ["-y", "server"]})
  * http   -> {url}            (JSON-RPC over POST; works with MCP remote-style endpoints)

Protocol used: JSON-RPC 2.0 with methods:
  initialize, tools/list, tools/call.
"""
import json
import os
import subprocess
import threading
import uuid
import urllib.error
import urllib.request


class MCPError(Exception):
    pass


class MCPStdioClient:
    def __init__(self, command, args=None, cwd=None):
        self.proc = subprocess.Popen(
            [command] + (args or []),
            stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            bufsize=1,
            cwd=cwd or os.getcwd(),
        )
        self.lock = threading.Lock()
        self._request("initialize", {
            "protocolVersion": "2024-11-05",
            "capabilities": {},
            "clientInfo": {"name": "maygent", "version": "1.0"},
        })
        try:
            self._notify("notifications/initialized", {})
        except Exception:
            pass

    def _send(self, payload):
        self.proc.stdin.write(json.dumps(payload) + "\n")
        self.proc.stdin.flush()

    def _request(self, method, params):
        with self.lock:
            req_id = str(uuid.uuid4())
            self._send({"jsonrpc": "2.0", "id": req_id, "method": method, "params": params})
            while True:
                line = self.proc.stdout.readline()
                if not line:
                    raise MCPError("MCP stdio server closed")
                try:
                    msg = json.loads(line)
                except json.JSONDecodeError:
                    continue
                if msg.get("id") == req_id:
                    if "error" in msg:
                        raise MCPError(json.dumps(msg["error"])[:300])
                    return msg.get("result", {})

    def _notify(self, method, params):
        self._send({"jsonrpc": "2.0", "method": method, "params": params})

    def list_tools(self):
        result = self._request("tools/list", {})
        return result.get("tools", [])

    def call_tool(self, name, arguments):
        result = self._request("tools/call", {"name": name, "arguments": arguments})
        content = result.get("content", [])
        parts = []
        for block in content:
            if block.get("type") == "text":
                parts.append(block.get("text", ""))
            else:
                parts.append(json.dumps(block))
        return "\n".join(parts)

    def close(self):
        try:
            self.proc.terminate()
        except Exception:
            pass


class MCPHttpClient:
    def __init__(self, url):
        self.url = url.rstrip("/")
        self._request("initialize", {
            "protocolVersion": "2024-11-05",
            "capabilities": {},
            "clientInfo": {"name": "maygent", "version": "1.0"},
        })

    def _request(self, method, params):
        body = {"jsonrpc": "2.0", "id": str(uuid.uuid4()), "method": method, "params": params}
        req = urllib.request.Request(
            self.url,
            data=json.dumps(body).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=60) as resp:
                msg = json.loads(resp.read().decode("utf-8", "replace"))
        except urllib.error.URLError as e:
            raise MCPError("MCP HTTP error: %s" % e)
        if "error" in msg:
            raise MCPError(json.dumps(msg["error"])[:300])
        return msg.get("result", {})

    def list_tools(self):
        return self._request("tools/list", {}).get("tools", [])

    def call_tool(self, name, arguments):
        result = self._request("tools/call", {"name": name, "arguments": arguments})
        parts = []
        for block in result.get("content", []):
            if block.get("type") == "text":
                parts.append(block.get("text", ""))
            else:
                parts.append(json.dumps(block))
        return "\n".join(parts)

    def close(self):
        pass


def connect_server(server_cfg):
    """Build a client from a server config dict."""
    if "command" in server_cfg:
        return MCPStdioClient(
            server_cfg.get("command"),
            server_cfg.get("args") or [],
            cwd=server_cfg.get("cwd"),
        )
    if "url" in server_cfg:
        return MCPHttpClient(server_cfg["url"])
    raise MCPError("MCP server config needs 'command' (stdio) or 'url' (http)")


def load_mcp_tools(cfg, register_tool):
    """Connect configured MCP servers and register their tools.

    register_tool(schema: dict, handler: callable) is provided by the tool
    registry. Tool names are prefixed: mcp__<server>__<tool>.
    """
    servers = cfg.get("mcp_servers", {}) or {}
    clients = []
    for server_name, server_cfg in servers.items():
        try:
            client = connect_server(server_cfg)
            tools = client.list_tools()
        except Exception as e:
            print("[mcp] failed to connect to %s: %s" % (server_name, e))
            continue
        clients.append(client)
        for tool in tools:
            tool_name = "mcp__%s__%s" % (server_name, tool.get("name", "tool"))
            schema = {
                "name": tool_name,
                "description": tool.get("description") or ("MCP tool from %s" % server_name),
                "parameters": tool.get("inputSchema") or {"type": "object", "properties": {}},
            }
            register_tool(schema, _make_handler(client, tool.get("name", ""), tool_name))
    return clients


def _make_handler(client, remote_name, full_name):
    def handler(args):
        try:
            return client.call_tool(remote_name, args or {})
        except Exception as e:
            return "MCP tool %s failed: %s" % (full_name, e)
    return handler
