"""In-process threaded WSGI server. Stopping it is followed by killing the process."""
import errno
import os
import sys
import threading
import traceback

from kaze import console, env

_httpd = None
_stop_requested = threading.Event()


def _warn_pending_migrations():
    try:
        from django.db import DEFAULT_DB_ALIAS, connections
        from django.db.migrations.executor import MigrationExecutor

        executor = MigrationExecutor(connections[DEFAULT_DB_ALIAS])
        plan = executor.migration_plan(executor.loader.graph.leaf_nodes())
        if plan:
            print(f"WARNING: {len(plan)} unapplied migration(s). Run 'migrate'.", file=sys.stderr)
        connections.close_all()
    except Exception as error:  # A broken database must not block the server.
        print(f"WARNING: could not check migrations: {error}", file=sys.stderr)


def _build_application():
    import django
    from django.conf import settings
    from django.core.servers.basehttp import get_internal_wsgi_application
    from django.urls import get_resolver

    django.setup()
    application = get_internal_wsgi_application()
    # Import every URLconf now so that errors appear at start, not on the first request.
    get_resolver().url_patterns
    if settings.DEBUG and "django.contrib.staticfiles" in settings.INSTALLED_APPS:
        from django.contrib.staticfiles.handlers import StaticFilesHandler

        application = StaticFilesHandler(application)
    print(f"Django {django.get_version()} | settings: {os.environ['DJANGO_SETTINGS_MODULE']}")
    return application


def serve(sink, project_dir, user_site, host, port, extra_hosts):
    """Blocks until stop() is called. Returns an empty string or an error message."""
    global _httpd
    console.install(sink)
    try:
        env.add_user_site(user_site)
        env.enter_project(project_dir, extra_hosts)
        os.environ.setdefault("DJANGO_SETTINGS_MODULE", env.find_settings_module(project_dir))
        application = _build_application()
        _warn_pending_migrations()

        from django.core.servers.basehttp import ThreadedWSGIServer, WSGIRequestHandler

        httpd = ThreadedWSGIServer((host, int(port)), WSGIRequestHandler, ipv6=":" in host)
        httpd.daemon_threads = True
        httpd.set_app(application)
        _httpd = httpd
        if _stop_requested.is_set():
            httpd.server_close()
            return ""
        print(f"Serving on http://{host}:{port}/")
        sink.onReady()
        try:
            httpd.serve_forever(poll_interval=0.2)
        finally:
            httpd.server_close()
        return ""
    except OSError as error:
        traceback.print_exc()
        if error.errno == errno.EADDRINUSE:
            return f"Port {port} is already in use"
        return str(error)
    except BaseException as error:  # SystemExit included: report it instead of dying silently.
        traceback.print_exc()
        return f"{type(error).__name__}: {error}"


def stop():
    _stop_requested.set()
    if _httpd is not None:
        _httpd.shutdown()
