"""Document parsing tool: read PDF, DOCX, XLSX, CSV, TXT, MD (stdlib only).

PDF: extracts text from uncompressed content streams (basic, works for
     many generated PDFs).
DOCX/XLSX: zip + XML parsing.
"""
import csv
import io
import os
import re
import zipfile
import zlib
import xml.etree.ElementTree as ET

from .. import config

MAX_OUTPUT = 6000


def _resolve(path):
    if not path:
        return ""
    if os.path.isabs(path):
        return path
    return os.path.join(config.PROJECT_ROOT, path)


def read_document(path, limit=4000):
    p = _resolve(path)
    if not os.path.exists(p):
        return "File not found: %s" % path
    ext = os.path.splitext(p)[1].lower()
    try:
        if ext in (".txt", ".md", ".py", ".json", ".log", ".csv"):
            return _read_text(p, limit)
        if ext == ".pdf":
            return "PDF: %s\n%s" % (path, _read_pdf(p, limit))
        if ext == ".docx":
            return "DOCX: %s\n%s" % (path, _read_docx(p, limit))
        if ext == ".xlsx":
            return "XLSX: %s\n%s" % (path, _read_xlsx(p, limit))
        return "Unsupported type: %s" % ext
    except Exception as e:
        return "Failed to read %s: %s" % (path, e)


def _read_text(p, limit):
    with open(p, "r", encoding="utf-8", errors="replace") as f:
        text = f.read()
    return text[:limit]


def _read_pdf(p, limit):
    data = open(p, "rb").read()
    texts = []
    for m in re.finditer(rb"stream\r?\n(.*?)endstream", data, re.DOTALL):
        raw = m.group(1)
        try:
            raw = zlib.decompress(raw)
        except Exception:
            try:
                raw = raw.replace(b"\r\n", b"\n")
            except Exception:
                continue
        # extract text inside BT..ET blocks: strings in parentheses and Tj/TJ
        try:
            raw = raw.decode("latin-1")
        except Exception:
            continue
        for tm in re.finditer(r"\((?:[^()\\]|\\.)*\)\s*Tj|\[(?:[^\]])*\]\s*TJ", raw):
            s = tm.group(0)
            parts = re.findall(r"\((?:[^()\\]|\\.)*\)", s)
            line = "".join(re.sub(r"\\(.)", r"\1", pt[1:-1]) for pt in parts)
            if line.strip():
                texts.append(line.strip())
    return "\n".join(texts)[:limit] if texts else "(no extractable text found)"


def _docx_text(xml_bytes):
    root = ET.fromstring(xml_bytes)
    ns = {"w": "http://schemas.openxmlformats.org/wordprocessingml/2006/main"}
    parts = []
    for para in root.iter("{http://schemas.openxmlformats.org/wordprocessingml/2006/main}p"):
        line = "".join(
            t.text or ""
            for t in para.iter("{http://schemas.openxmlformats.org/wordprocessingml/2006/main}t")
        )
        if line.strip():
            parts.append(line)
    return "\n".join(parts)


def _read_docx(p, limit):
    with zipfile.ZipFile(p) as z:
        xml = z.read("word/document.xml")
    return _docx_text(xml)[:limit]


def _read_xlsx(p, limit):
    with zipfile.ZipFile(p) as z:
        shared = []
        if "xl/sharedStrings.xml" in z.namelist():
            root = ET.fromstring(z.read("xl/sharedStrings.xml"))
            ns = {"s": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
            for si in root.iter("{http://schemas.openxmlformats.org/spreadsheetml/2006/main}si"):
                shared.append("".join(
                    t.text or ""
                    for t in si.iter("{http://schemas.openxmlformats.org/spreadsheetml/2006/main}t")
                ))
        sheets = [n for n in z.namelist() if n.startswith("xl/worksheets/sheet") and n.endswith(".xml")]
        lines = []
        for sheet in sheets[:3]:
            root = ET.fromstring(z.read(sheet))
            ns = {"s": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
            for row in root.iter("{http://schemas.openxmlformats.org/spreadsheetml/2006/main}row"):
                cells = []
                for c in row.iter("{http://schemas.openxmlformats.org/spreadsheetml/2006/main}c"):
                    t = c.get("t")
                    v = c.find("{http://schemas.openxmlformats.org/spreadsheetml/2006/main}v")
                    val = v.text if v is not None else ""
                    if t == "s" and val:
                        try:
                            val = shared[int(val)]
                        except (IndexError, ValueError):
                            pass
                    cells.append(val)
                if cells:
                    lines.append(" | ".join(cells))
    return "\n".join(lines)[:limit]


def read_table_csv(path, limit=2000):
    p = _resolve(path)
    rows = []
    try:
        with open(p, "r", encoding="utf-8", errors="replace", newline="") as f:
            reader = csv.reader(f)
            for i, row in enumerate(reader):
                if i >= limit:
                    break
                rows.append(" | ".join(row))
    except OSError as e:
        return "Error: %s" % e
    return "\n".join(rows)
