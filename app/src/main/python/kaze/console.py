"""Bridges sys.stdin / stdout / stderr to a Kotlin sink object.

The sink must provide: write(is_error: bool, text: str) and read_line() -> str | None.
"""
import builtins
import getpass
import io
import sys


class _Writer(io.TextIOBase):
    encoding = "utf-8"
    errors = "replace"

    def __init__(self, sink, is_error):
        super().__init__()
        self._sink = sink
        self._is_error = is_error

    def writable(self):
        return True

    def isatty(self):
        return False

    def write(self, text):
        if not isinstance(text, str):
            raise TypeError("write() argument must be str")
        if text:
            self._sink.write(self._is_error, text)
        return len(text)


class _Reader(io.TextIOBase):
    encoding = "utf-8"

    def __init__(self, sink):
        super().__init__()
        self._sink = sink

    def readable(self):
        return True

    def isatty(self):
        # Lets interactive Django commands (createsuperuser, makemigrations) ask questions.
        return True

    def readline(self, size=-1):
        line = self._sink.readLine()
        return "" if line is None else str(line) + "\n"

    def read(self, size=-1):
        return self.readline()


def install(sink):
    sys.stdout = sys.__stdout__ = _Writer(sink, False)
    sys.stderr = sys.__stderr__ = _Writer(sink, True)
    sys.stdin = sys.__stdin__ = _Reader(sink)

    def _input(prompt=""):
        if prompt:
            sys.stdout.write(str(prompt))
        line = sys.stdin.readline()
        if not line:
            raise EOFError
        return line.rstrip("\n")

    builtins.input = _input
    # There is no /dev/tty inside an Android app.
    getpass.getpass = lambda prompt="Password: ", stream=None: _input(prompt)
