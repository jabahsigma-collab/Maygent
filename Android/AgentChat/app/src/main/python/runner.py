import contextlib
import io
import json
import os
import sys
import traceback
import urllib.request
import zipfile

_LIB = None


def setup(libdir):
    """Папка для скачанных pure-python пакетов."""
    global _LIB
    _LIB = libdir
    os.makedirs(libdir, exist_ok=True)
    if libdir not in sys.path:
        sys.path.insert(0, libdir)
    return sys.version


def run(code, cwd, env_json):
    out = io.StringIO()
    try:
        os.makedirs(cwd, exist_ok=True)
        os.chdir(cwd)
        if cwd not in sys.path:
            sys.path.insert(0, cwd)
        for k, v in json.loads(env_json or "{}").items():
            os.environ[k] = v
    except Exception:
        pass
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
        try:
            exec(compile(code, "<agent>", "exec"), {"__name__": "__main__"})
        except SystemExit:
            pass
        except BaseException:
            traceback.print_exc()
    return out.getvalue()


def install(name):
    """Ставит pure-python пакет (py3-none-any wheel) с PyPI без зависимостей."""
    with urllib.request.urlopen("https://pypi.org/pypi/%s/json" % name, timeout=30) as r:
        info = json.loads(r.read().decode())
    for f in info["urls"]:
        if f["filename"].endswith("-none-any.whl"):
            data = urllib.request.urlopen(f["url"], timeout=120).read()
            with zipfile.ZipFile(io.BytesIO(data)) as z:
                z.extractall(_LIB)
            return "Установлен %s %s" % (name, info["info"]["version"])
    return "Для %s нет pure-python wheel (нужна компиляция — недоступно)" % name
