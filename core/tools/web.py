"""Web tools: web_search, web_extract (stdlib only)."""
import re
import urllib.parse
import urllib.request

MAX_OUTPUT = 6000
UA = "Mozilla/5.0 (Android; Linux armv8l) Maygent/1.0"
TIMEOUT = 25


def _fetch(url, timeout=TIMEOUT):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read().decode("utf-8", "replace")


def _strip_tags(html):
    return re.sub(r"<.*?>", "", html)


def web_search(query, limit=5):
    """Search the web with DuckDuckGo HTML. Returns title + URL + snippet."""
    if not query:
        return "Empty search query."
    url = "https://html.duckduckgo.com/html/?q=" + urllib.parse.quote(query)
    try:
        html = _fetch(url)
    except Exception as e:
        return "Search failed: %s" % e

    results = []
    link_re = re.compile(
        r'<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>', re.DOTALL
    )
    snippet_re = re.compile(
        r'<a[^>]+class="result__snippet"[^>]*>(.*?)</a>', re.DOTALL
    )
    links = link_re.findall(html)
    snippets = snippet_re.findall(html)

    for i, (href, title) in enumerate(links[: int(limit)]):
        if href.startswith("//"):
            href = "https:" + href
        title = urllib.parse.unquote(title)
        title = _strip_tags(title).strip()
        snippet = ""
        if i < len(snippets):
            snippet = _strip_tags(snippets[i]).strip()
        results.append("• %s\n  %s\n  %s" % (title, href, snippet))

    if not results:
        return "No results found for '%s'." % query
    return "Results for '%s':\n" % query + "\n".join(results)


def web_extract(url, limit=4000):
    """Fetch a web page and return title + cleaned text (rough markdown)."""
    if not url or not url.startswith(("http://", "https://")):
        return "Invalid URL: %s" % url
    try:
        html = _fetch(url)
    except Exception as e:
        return "Fetch failed: %s" % e

    title = ""
    tm = re.search(r"(?is)<title[^>]*>(.*?)</title>", html)
    if tm:
        title = _strip_tags(tm.group(1)).strip()

    # Drop scripts/styles
    html = re.sub(r"(?is)<(script|style|noscript|head).*?</\1>", " ", html)
    # Convert headers and breaks to newlines
    html = re.sub(r"(?i)<br\s*/?>", "\n", html)
    html = re.sub(r"(?i)</(p|div|h[1-6]|li|tr)>", "\n", html)
    # Remove remaining tags
    text = re.sub(r"(?s)<.*?>", " ", html)
    # Collapse whitespace
    text = re.sub(r"[ \t\r\f\v]+", " ", text)
    text = re.sub(r"\n\s*\n+", "\n\n", text)
    text = text.strip()

    if not text:
        return "No readable text extracted from %s" % url
    head = ("Title: %s\n" % title) if title else ""
    return "Extracted from %s\n%s%s" % (url, head, text[:limit])
