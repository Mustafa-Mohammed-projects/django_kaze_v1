package com.kaze.django.domain

import java.io.File

/** [root] is the directory that contains manage.py; [id] is the workspace folder name. */
data class Project(val id: String, val name: String, val root: File)

data class Job(
    val kind: Kind,
    val args: List<String>,
    val display: String,
    /** Extra environment variables. Used for secrets, so they never appear in [display]. */
    val environment: Map<String, String> = emptyMap(),
) {
    enum class Kind { MANAGE, PIP, REQUIREMENTS, SHELL, DOCTOR }

    val isShell: Boolean get() = kind == Kind.SHELL || (kind == Kind.MANAGE && args == listOf("shell"))

    val needsProject: Boolean get() = kind == Kind.MANAGE || kind == Kind.REQUIREMENTS

    companion object {
        fun manage(vararg args: String) = manage(args.toList())
        fun manage(args: List<String>) =
            Job(Kind.MANAGE, args, "python manage.py ${args.joinToString(" ")}".trim())

        fun pip(args: List<String>) = Job(Kind.PIP, args, "pip ${args.joinToString(" ")}".trim())
        fun requirements() = Job(Kind.REQUIREMENTS, emptyList(), "pip install -r requirements.txt")
        fun shell() = Job(Kind.SHELL, emptyList(), "python")
        fun doctor() = Job(Kind.DOCTOR, emptyList(), "engine check")

        fun createSuperuser(username: String, email: String, password: String) =
            manage("createsuperuser", "--noinput", "--username", username, "--email", email)
                .copy(environment = mapOf("DJANGO_SUPERUSER_PASSWORD" to password))
    }
}
