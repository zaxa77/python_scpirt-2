import builtins, ctypes, io, json, os, sys, threading, traceback, zipfile
from importlib import invalidate_caches, metadata
import requests
from packaging.requirements import Requirement
from packaging.version import Version, InvalidVersion

current = None


class Console(io.TextIOBase):
    def __init__(self, ui):
        self.ui = ui

    def write(self, text):
        if text:
            self.ui.out(text[-20000:])
        return len(text)


def site(root):
    path = os.path.join(root, "site")
    os.makedirs(path, exist_ok=True)
    if path not in sys.path:
        sys.path.append(path)
    return path


def run(code, ui, root):
    global current
    site(root)
    os.chdir(root)
    sys.stdout = sys.stderr = Console(ui)

    def ask(prompt=""):
        print(prompt, end="")
        answer = str(ui.ask(str(prompt)))
        print(answer)
        return answer

    builtins.input = ask
    current = threading.get_ident()
    try:
        exec(compile(code, "script.py", "exec"), {"__name__": "__main__"})
        print("\n[готово]")
    except KeyboardInterrupt:
        print("\n[остановлено]")
    except SystemExit:
        print("\n[выход]")
    except ModuleNotFoundError as error:
        print(f"Нет модуля «{error.name}». Откройте «Модули» и установите его.")
    except BaseException:
        traceback.print_exc()
    finally:
        current = None


def stop():
    if current:
        ctypes.pythonapi.PyThreadState_SetAsyncExc(ctypes.c_ulong(current), ctypes.py_object(KeyboardInterrupt))


def add(spec, target, seen):
    req = Requirement(spec)
    if req.name.lower() in seen:
        return
    seen.add(req.name.lower())
    try:
        if req.specifier.contains(metadata.version(req.name), prereleases=True):
            return
    except metadata.PackageNotFoundError:
        pass
    reply = requests.get(f"https://pypi.org/pypi/{req.name}/json", timeout=30)
    reply.raise_for_status()
    found = []
    for version, files in reply.json()["releases"].items():
        try:
            parsed = Version(version)
        except InvalidVersion:
            continue
        if parsed.is_prerelease or not req.specifier.contains(parsed):
            continue
        for f in files:
            if f["filename"].endswith("py3-none-any.whl") and not f["yanked"]:
                found.append((parsed, f["url"]))
    if not found:
        raise RuntimeError(f"{req.name}: нет версии для телефона (нужна компиляция)")
    print("Скачиваю", req.name, max(found)[0])
    with zipfile.ZipFile(io.BytesIO(requests.get(max(found)[1], timeout=120).content)) as wheel:
        meta = next(n for n in wheel.namelist() if n.endswith(".dist-info/METADATA"))
        lines = wheel.read(meta).decode("utf-8", "replace").splitlines()
        for line in lines:
            if line.startswith("Requires-Dist:"):
                dep = Requirement(line.split(":", 1)[1].strip())
                if not dep.marker or dep.marker.evaluate({"extra": ""}):
                    dep.marker = None
                    add(str(dep), target, seen)
        wheel.extractall(target)


def install(name, ui, root):
    sys.stdout = sys.stderr = Console(ui)
    try:
        add(name, site(root), set())
        invalidate_caches()
        print(f"Готово: {name}")
    except Exception as error:
        print("Не удалось установить:", error)
