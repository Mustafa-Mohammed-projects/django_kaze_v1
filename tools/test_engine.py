"""Host tests for the Python engine. Requires pip; server tests also require Django."""
import contextlib
import importlib.util
import io
import os
import subprocess
import sys
import tempfile
import threading
import unittest
import urllib.request

sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "python"))

from kaze import env, packages  # noqa: E402

HAS_DJANGO = importlib.util.find_spec("django") is not None


class Requirements(unittest.TestCase):
    def test_nested_files_comments_and_options(self):
        with tempfile.TemporaryDirectory() as directory:
            with open(os.path.join(directory, "base.txt"), "w") as handle:
                handle.write("requests>=2  # http\n--index-url https://example.org/simple\n")
            main = os.path.join(directory, "requirements.txt")
            with open(main, "w") as handle:
                handle.write("# top\n-r base.txt\n\nsix\n")
            lines, options = packages.read_requirements(main)
            self.assertEqual(lines, ["requests>=2", "six"])
            self.assertEqual(options, ["--index-url https://example.org/simple"])

    def test_plan_skips_satisfied_bundled_packages(self):
        with tempfile.TemporaryDirectory() as site, contextlib.redirect_stdout(io.StringIO()):
            needed, overrides = packages.plan(
                ["Django>=5.2,<5.3", "tzdata", "requests", "x; python_version < '2'"],
                site, {"django": "5.2.1", "tzdata": "2025.1"})
        self.assertEqual(needed, ["requests"])
        self.assertFalse(overrides)

    def test_plan_detects_override(self):
        with tempfile.TemporaryDirectory() as site:
            needed, overrides = packages.plan(["django==4.2.1"], site, {"django": "5.2.1"})
        self.assertEqual(needed, ["django==4.2.1"])
        self.assertTrue(overrides)

    def test_pip_installs_stub_offline_and_uninstalls_it(self):
        """Exercises the real pip command line without network access."""
        with tempfile.TemporaryDirectory() as directory:
            site = os.path.join(directory, "site")
            bundled = {"pillow": "11.0.0"}
            arguments = packages.build_arguments(
                ["Pillow>=10"], [], site, directory, False, bundled)
            result = subprocess.run(
                [sys.executable, "-m", "pip", *arguments, "--no-index"],
                capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(packages.installed_version("pillow", site, {}), "11.0.0")
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(packages.uninstall(["pillow"], site), 0)
            self.assertIsNone(packages.installed_version("pillow", site, {}))


class Environment(unittest.TestCase):
    def test_settings_module_and_dotenv(self):
        with tempfile.TemporaryDirectory() as directory:
            with open(os.path.join(directory, "manage.py"), "w") as handle:
                handle.write('os.environ.setdefault("DJANGO_SETTINGS_MODULE", "a.b.settings")')
            with open(os.path.join(directory, ".env"), "w") as handle:
                handle.write("# c\nexport KAZE_T1='one two'\nKAZE_T2=2\n")
            self.assertEqual(env.find_settings_module(directory), "a.b.settings")
            os.environ["KAZE_T2"] = "kept"
            env.load_dotenv(directory)
            self.assertEqual(os.environ.pop("KAZE_T1"), "one two")
            self.assertEqual(os.environ.pop("KAZE_T2"), "kept")


class Sink:
    def __init__(self):
        self.output = []
        self.ready = threading.Event()

    def write(self, is_error, text):
        self.output.append(text)

    def readLine(self):
        return None

    def onReady(self):
        self.ready.set()


@unittest.skipUnless(HAS_DJANGO, "Django is not installed")
class Engine(unittest.TestCase):
    """Each job runs in a child interpreter, as it does in its own process on Android."""

    def run_child(self, code):
        python_root = sys.path[0]
        tools = os.path.dirname(os.path.abspath(__file__))
        prelude = f"import sys; sys.path[:0] = [{python_root!r}, {tools!r}]\n"
        return subprocess.run([sys.executable, "-c", prelude + code],
                              capture_output=True, text=True, timeout=120)

    def test_manage_and_server(self):
        with tempfile.TemporaryDirectory() as directory:
            subprocess.run([sys.executable, "-m", "django", "startproject", "demo", directory], check=True)
            site = os.path.join(directory, "_site")
            migrate = self.run_child(f"""
from test_engine import Sink
from kaze import runner
sink = Sink()
code = runner.run(sink, "manage", ["migrate"], {directory!r}, {site!r}, {site!r})
sys.__stdout__.flush()
import os
os.write(1, "".join(sink.output).encode())
os._exit(code)
""")
            self.assertEqual(migrate.returncode, 0, migrate.stdout + migrate.stderr)

            serve = self.run_child(f"""
import os, threading, urllib.request, urllib.error
from test_engine import Sink
from kaze import server
sink = Sink()
def probe():
    ok = sink.ready.wait(60)
    status = 0
    try:
        status = urllib.request.urlopen("http://127.0.0.1:8765/admin/login/", timeout=30).status
    finally:
        server.stop()
        os.write(1, f"status={{status}}".encode())
threading.Thread(target=probe).start()
error = server.serve(sink, {directory!r}, {site!r}, "127.0.0.1", 8765, "")
for t in threading.enumerate():
    if t is not threading.current_thread() and not t.daemon:
        t.join()
os.write(1, ("\\nerror=" + error + "\\n" + "".join(sink.output)).encode())
os._exit(0)
""")
            self.assertIn("status=200", serve.stdout, serve.stdout + serve.stderr)
            self.assertIn("error=\n", serve.stdout)


if __name__ == "__main__":
    unittest.main()
