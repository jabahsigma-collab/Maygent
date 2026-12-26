"""GitHub integration tool (REST API via urllib).

Uses the token from config.json -> features -> github -> token.
Actions:
  list_repos      list repositories of the authenticated user
  search_repos    search public repositories
  get_file        read a file from a repository
  create_issue    create an issue in a repository
"""
import json
import urllib.error
import urllib.parse
import urllib.request

API = "https://api.github.com"
MAX_OUTPUT = 6000


def _gh_request(path, token, method="GET", body=None):
    url = API + path
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "Maygent/1.0",
        "Authorization": "Bearer %s" % token,
    }
    data = json.dumps(body).encode("utf-8") if body is not None else None
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8", "replace"))


def github(cfg, action, repo=None, path=None, query=None, title=None, body=None):
    """GitHub tool dispatcher."""
    gh = (cfg.get("features", {}).get("github", {}) or {})
    if not gh.get("enabled"):
        return "GitHub integration is disabled. Enable it with /set github.enabled true"
    token = gh.get("token", "")
    if not token:
        return "GitHub token is not set. Use /set github.token YOUR_TOKEN"

    try:
        if action == "list_repos":
            data = _gh_request("/user/repos?per_page=30", token)
            return "Repositories:\n" + "\n".join(
                "- %s (%s)" % (r.get("full_name"), r.get("description") or "")
                for r in data
            )
        if action == "search_repos":
            if not query:
                return "Usage: github(action='search_repos', query='...')"
            data = _gh_request(
                "/search/repositories?q=" + urllib.parse.quote(query), token
            )
            items = data.get("items", [])[:10]
            return "Search results:\n" + "\n".join(
                "- %s (stars: %s)" % (r.get("full_name"), r.get("stargazers_count"))
                for r in items
            )
        if action == "get_file":
            if not repo or not path:
                return "Usage: github(action='get_file', repo='owner/name', path='file.py')"
            data = _gh_request(
                "/repos/%s/contents/%s" % (repo, urllib.parse.quote(path)), token
            )
            import base64
            content = base64.b64decode(data.get("content", "")).decode("utf-8", "replace")
            return "File %s:\n%s" % (path, content[:MAX_OUTPUT])
        if action == "create_issue":
            if not repo or not title:
                return "Usage: github(action='create_issue', repo='owner/name', title='...', body='...')"
            data = _gh_request(
                "/repos/%s/issues" % repo, token, method="POST",
                body={"title": title, "body": body or ""},
            )
            return "Issue created: %s" % data.get("html_url")
        return "Unknown action '%s'. Use list_repos | search_repos | get_file | create_issue." % action
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", "replace") if hasattr(e, "read") else ""
        return "GitHub API error %s: %s" % (e.code, raw[:400])
    except Exception as e:
        return "GitHub request failed: %s" % e
