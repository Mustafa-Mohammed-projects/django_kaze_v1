"""Prepares the interpreter for one project."""
import os
import re
import sys

_SETTINGS_RE = re.compile(
    r"""['"]DJANGO_SETTINGS_MODULE['"]\s*,\s*['"]([\w.]+)['"]"""
)


def add_user_site(user_site):
    """Packages installed with pip take priority over the bundled ones."""
    os.makedirs(user_site, exist_ok=True)
    if user_site not in sys.path:
        sys.path.insert(0, user_site)


def load_dotenv(project_dir):
    """Minimal KEY=VALUE reader for a .env file. Existing variables win."""
    path = os.path.join(project_dir, ".env")
    if not os.path.isfile(path):
        return
    with open(path, encoding="utf-8", errors="replace") as handle:
        for raw in handle:
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            key = key.strip()
            if key.startswith("export "):
                key = key[7:].strip()
            value = value.strip()
            if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
                value = value[1:-1]
            if key:
                os.environ.setdefault(key, value)


def find_settings_module(project_dir):
    manage = os.path.join(project_dir, "manage.py")
    if os.path.isfile(manage):
        with open(manage, encoding="utf-8", errors="replace") as handle:
            match = _SETTINGS_RE.search(handle.read())
        if match:
            return match.group(1)
    for name in sorted(os.listdir(project_dir)):
        package = os.path.join(project_dir, name)
        if os.path.isfile(os.path.join(package, "settings.py")):
            return name + ".settings"
        if os.path.isfile(os.path.join(package, "settings", "__init__.py")):
            return name + ".settings"
    raise RuntimeError("DJANGO_SETTINGS_MODULE could not be detected")


def enter_project(project_dir, extra_hosts=""):
    os.chdir(project_dir)
    if project_dir not in sys.path:
        sys.path.insert(0, project_dir)
    load_dotenv(project_dir)
    os.environ["DJANGO_KAZE_ALLOWED_HOSTS"] = extra_hosts or ""
    # The server is restarted by the app, never by Django's subprocess reloader.
    os.environ["PYTHONUNBUFFERED"] = "1"
