"""One-shot jobs: manage.py, pip, the Python shell and the engine health check."""
import code
import os
import platform
import runpy
import sqlite3
import sys
import traceback

from kaze import console, env

_BLOCKED = {
    "runserver": "Use the Server tab to start the server.",
    "dbshell": "dbshell needs the sqlite3 program, which Android apps do not have.",
}


def _exit_code(error):
    if error.code is None:
        return 0
    if isinstance(error.code, int):
        return error.code
    print(error.code, file=sys.stderr)
    return 1


def _manage(project_dir, args):
    if args and args[0] in _BLOCKED:
        print(_BLOCKED[args[0]], file=sys.stderr)
        return 2
    if args and args[0] == "shell" and not any(a.startswith(("-c", "--command")) for a in args):
        return _shell(project_dir)
    script = os.path.join(project_dir, "manage.py")
    if not os.path.isfile(script):
        print("manage.py was not found in this project.", file=sys.stderr)
        return 2
    sys.argv = ["manage.py"] + args
    runpy.run_path(script, run_name="__main__")
    return 0


def _shell(project_dir):
    namespace = {"__name__": "__console__"}
    if project_dir and os.path.isfile(os.path.join(project_dir, "manage.py")):
        try:
            os.environ.setdefault("DJANGO_SETTINGS_MODULE", env.find_settings_module(project_dir))
            import django

            django.setup()
            from django.apps import apps

            for model in apps.get_models():
                namespace.setdefault(model.__name__, model)
            print(f"Django {django.get_version()} is ready. Models are imported.")
        except Exception:
            traceback.print_exc()
    interpreter = code.InteractiveConsole(namespace)
    print(f"Python {platform.python_version()}. Type exit() to leave.")
    more = False
    while True:
        try:
            line = input("... " if more else ">>> ")
        except EOFError:
            return 0
        print(line)  # Echo, so the transcript is readable.
        more = interpreter.push(line)


def _doctor(user_site):
    from kaze import packages

    print(f"Python  {platform.python_version()}")
    print(f"SQLite  {sqlite3.sqlite_version}")
    import django
    import pip

    print(f"Django  {django.get_version()}")
    print(f"pip     {pip.__version__}")
    for name, version in sorted(packages.bundled_versions(user_site).items()):
        print(f"bundled {name} {version}")
    import ssl  # noqa: F401  (fails loudly if TLS support is broken)

    print("ENGINE OK")
    return 0


def run(sink, kind, args, project_dir, user_site, work_dir, environment=()):
    """kind: manage | pip | requirements | shell | doctor. Returns the exit status."""
    console.install(sink)
    args = [str(a) for a in args]
    try:
        for item in environment:
            key, _, value = str(item).partition("=")
            os.environ[key] = value
        env.add_user_site(user_site)
        if project_dir:
            env.enter_project(project_dir)
        if kind == "manage":
            return _manage(project_dir, args)
        if kind == "shell":
            return _shell(project_dir)
        if kind == "doctor":
            return _doctor(user_site)
        from kaze import packages

        if kind == "pip":
            return packages.run(args, project_dir, user_site, work_dir)
        if kind == "requirements":
            path = os.path.join(project_dir, "requirements.txt")
            if not os.path.isfile(path):
                print("requirements.txt was not found.", file=sys.stderr)
                return 2
            lines, options = packages.read_requirements(path)
            return packages.install(lines, options, user_site, work_dir)
        print(f"Unknown job: {kind}", file=sys.stderr)
        return 2
    except SystemExit as error:
        return _exit_code(error)
    except BaseException:
        traceback.print_exc()
        return 1
