package com.kaze.django.domain

/** Scaffolding for a new project: relative path -> file contents. */
object DjangoTemplates {
    private val RESERVED = setOf(
        "django", "test", "core", "site", "manage", "static", "media", "templates", "settings",
        "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class", "continue",
        "def", "del", "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in",
        "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try", "while", "with", "yield",
        // Standard library names that would be shadowed.
        "email", "logging", "json", "code", "string", "random", "time", "os", "sys", "platform", "kaze", "pip",
    )
    private val NAME = Regex("^[A-Za-z][A-Za-z0-9_]{0,39}$")

    fun isValidName(name: String) = NAME.matches(name) && name !in RESERVED

    fun create(name: String, secretKey: String): Map<String, String> {
        require(isValidName(name)) { "Invalid project name: $name" }
        val files = linkedMapOf<String, String>()
        files["manage.py"] = """
            #!/usr/bin/env python
            import os
            import sys


            def main():
                os.environ.setdefault("DJANGO_SETTINGS_MODULE", "$name.settings")
                from django.core.management import execute_from_command_line

                execute_from_command_line(sys.argv)


            if __name__ == "__main__":
                main()
        """
        files["requirements.txt"] = """
            Django>=5.2,<5.3
            tzdata
        """
        files[".env"] = """
            DJANGO_SECRET_KEY=$secretKey
            DJANGO_DEBUG=1
        """
        files[".gitignore"] = """
            .env
            db.sqlite3
            __pycache__/
            staticfiles/
        """
        files["$name/__init__.py"] = ""
        files["$name/settings.py"] = """
            import os
            from pathlib import Path

            BASE_DIR = Path(__file__).resolve().parent.parent

            SECRET_KEY = os.environ.get("DJANGO_SECRET_KEY", "dev-only-change-me")
            DEBUG = os.environ.get("DJANGO_DEBUG", "1") == "1"

            # django_kaze adds the phone's Wi-Fi address here when network access is enabled.
            ALLOWED_HOSTS = ["127.0.0.1", "localhost"] + [
                host for host in os.environ.get("DJANGO_KAZE_ALLOWED_HOSTS", "").split(",") if host
            ]

            INSTALLED_APPS = [
                "django.contrib.admin",
                "django.contrib.auth",
                "django.contrib.contenttypes",
                "django.contrib.sessions",
                "django.contrib.messages",
                "django.contrib.staticfiles",
                "core",
            ]

            MIDDLEWARE = [
                "django.middleware.security.SecurityMiddleware",
                "django.contrib.sessions.middleware.SessionMiddleware",
                "django.middleware.common.CommonMiddleware",
                "django.middleware.csrf.CsrfViewMiddleware",
                "django.contrib.auth.middleware.AuthenticationMiddleware",
                "django.contrib.messages.middleware.MessageMiddleware",
                "django.middleware.clickjacking.XFrameOptionsMiddleware",
            ]

            ROOT_URLCONF = "$name.urls"

            TEMPLATES = [
                {
                    "BACKEND": "django.template.backends.django.DjangoTemplates",
                    "DIRS": [BASE_DIR / "templates"],
                    "APP_DIRS": True,
                    "OPTIONS": {
                        "context_processors": [
                            "django.template.context_processors.request",
                            "django.contrib.auth.context_processors.auth",
                            "django.contrib.messages.context_processors.messages",
                        ],
                    },
                },
            ]

            WSGI_APPLICATION = "$name.wsgi.application"
            ASGI_APPLICATION = "$name.asgi.application"

            DATABASES = {
                "default": {
                    "ENGINE": "django.db.backends.sqlite3",
                    "NAME": BASE_DIR / "db.sqlite3",
                    "OPTIONS": {"timeout": 20},
                }
            }

            AUTH_PASSWORD_VALIDATORS = [
                {"NAME": "django.contrib.auth.password_validation.MinimumLengthValidator"},
            ]

            LANGUAGE_CODE = "en-us"
            TIME_ZONE = "UTC"
            USE_I18N = True
            USE_TZ = True

            STATIC_URL = "static/"
            STATIC_ROOT = BASE_DIR / "staticfiles"
            MEDIA_URL = "media/"
            MEDIA_ROOT = BASE_DIR / "media"

            DEFAULT_AUTO_FIELD = "django.db.models.BigAutoField"
        """
        files["$name/urls.py"] = """
            from django.conf import settings
            from django.conf.urls.static import static
            from django.contrib import admin
            from django.urls import include, path

            urlpatterns = [
                path("admin/", admin.site.urls),
                path("", include("core.urls")),
            ] + static(settings.MEDIA_URL, document_root=settings.MEDIA_ROOT)
        """
        for ((module, function) in listOf("wsgi" to "get_wsgi_application", "asgi" to "get_asgi_application")) {
            files["$name/$module.py"] = """
                import os

                from django.core.$module import $function

                os.environ.setdefault("DJANGO_SETTINGS_MODULE", "$name.settings")

                application = $function()
            """
        }
        files["core/__init__.py"] = ""
        files["core/migrations/__init__.py"] = ""
        files["core/apps.py"] = """
            from django.apps import AppConfig


            class CoreConfig(AppConfig):
                default_auto_field = "django.db.models.BigAutoField"
                name = "core"
        """
        files["core/models.py"] = """
            from django.db import models  # noqa: F401
        """
        files["core/admin.py"] = """
            from django.contrib import admin  # noqa: F401
        """
        files["core/views.py"] = """
            from django.shortcuts import render


            def home(request):
                return render(request, "core/home.html", {"project": "$name"})
        """
        files["core/urls.py"] = """
            from django.urls import path

            from . import views

            urlpatterns = [
                path("", views.home, name="home"),
            ]
        """
        files["core/templates/core/home.html"] = """
            {% load static %}<!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>{{ project }}</title>
              <link rel="stylesheet" href="{% static 'core/style.css' %}">
            </head>
            <body>
              <main>
                <h1>{{ project }}</h1>
                <p>Django is running on your phone.</p>
                <a href="/admin/">Admin</a>
              </main>
            </body>
            </html>
        """
        files["core/static/core/style.css"] = """
            :root { color-scheme: light dark; }
            body { font-family: system-ui, sans-serif; margin: 0; min-height: 100vh; display: grid; place-items: center; }
            main { padding: 24px; text-align: center; }
            a { color: #1f9d6b; }
        """
        return files.mapValues { (_, text) -> if (text.isEmpty()) "" else text.trimIndent() + "\n" }
    }
}
