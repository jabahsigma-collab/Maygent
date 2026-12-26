"""Basic browser tool (stdlib only).

Opens a URL and returns cleaned text and/or a list of links.
For full JS-rendered browser automation a real browser driver would be
needed; this provides a lightweight read-only browser view.
"""
import re
import urllib.parse
import urllib.request

MAX_OUTPUT = 6000
UA = "Mozilla/5.0 (Android; Linux armv8l) Maygent/1.0"


def _fetch(url, timeout=25):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read().decode("utf-8", "replace")


def _clean_text(html):
    html = re.sub(r"(?is)<(script|style|noscript|head).*?</\1>", " ", html)
    html = re.sub(r"(?i)<br\s*/?>", "\n", html)
    html = re.sub(r"(?i)</(p|div|h[1-6]|li|tr)>", "\n", html)
    text = re.sub(r"(?s)<.*?>", " ", html)
    text = re.sub(r"[ \t\r\f\v]+", " ", text)
    text = re.sub(r"\n\s*\n+", "\n\n", text)
    return text.strip()


def _links(html, base_url):
    found = []
    for href, label in re.findall(r'<a[^>]+href="([^"]+)"[^>]*>(.*?)</a>', html, re.DOTALL):
        href = urllib.parse.urljoin(base_url, href)
        label = re.sub(r"<.*?>", "", label).strip()
        if href.startswith(("http://", "https://")) and label:
            found.append("%s  %s" % (label, href))
    return found


def browser(action="open", url=None, limit=4000):
    """Lightweight browser. action: open | links | text."""
    if not url or not url.startswith(("http://", "https://")):
        return "Invalid or missing URL."

    try:
        html = _fetch(url)
    except Exception as e:
        return "Browser fetch failed: %s" % e

    if action == "links":
        links = _links(html, url)
        if not links:
            return "No links found."
        return "Links on %s:\n" % url + "\n".join(links[:50])

    text = _clean_text(html)
    if action == "text":
        return "Text from %s:\n%s" % (url, text[:limit])

    links = _links(html, url)[:15]
    out = "Page: %s\n\n%s" % (url, text[:limit])
    if links:
        out += "\n\nLinks:\n" + "\n".join(links)
    return out[:MAX_OUTPUT]
