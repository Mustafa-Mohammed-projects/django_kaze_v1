package com.kaze.django.domain

/** Turns a line typed in the terminal into a [Job]. */
object CommandLine {
    sealed interface Result {
        data class Run(val job: Job) : Result
        data class Invalid(val reason: String) : Result
        data object Empty : Result
        data object Clear : Result
        data object Help : Result
    }

    val HELP = """
        Commands:
          migrate, makemigrations, check ...   Django management commands
          python manage.py <command> [args]    the same, written in full
          pip install <package> | -r <file>    install into the shared environment
          pip list | pip uninstall <package>
          python                               interactive Django/Python shell
          clear                                clear the screen
        This is not a system shell: ls, cd and pipes are not available.
    """.trimIndent()

    /** Shell-like splitting with single quotes, double quotes and backslash escapes. */
    fun tokenize(line: String): List<String>? {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var started = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quote != null && c == quote -> quote = null
                c == '\\' && quote != '\'' && i + 1 < line.length &&
                    (line[i + 1] == '\\' || line[i + 1] == '"' || line[i + 1] == '\'' || line[i + 1] == ' ') -> {
                    current.append(line[++i])
                    started = true
                }
                quote != null -> current.append(c)
                c == '"' || c == '\'' -> {
                    quote = c
                    started = true
                }
                c.isWhitespace() -> if (started) {
                    tokens.add(current.toString())
                    current.clear()
                    started = false
                }
                else -> {
                    current.append(c)
                    started = true
                }
            }
            i++
        }
        if (quote != null) return null
        if (started) tokens.add(current.toString())
        return tokens
    }

    fun parse(line: String): Result {
        val tokens = tokenize(line.trim()) ?: return Result.Invalid("Unclosed quote")
        if (tokens.isEmpty()) return Result.Empty
        val head = tokens.first()
        val rest = tokens.drop(1)
        return when (head) {
            "clear", "cls" -> Result.Clear
            "help" -> Result.Help
            "pip", "pip3" -> Result.Run(Job.pip(rest))
            "python", "python3" -> python(rest)
            "manage.py", "./manage.py", "django-admin" -> manage(rest)
            "ls", "cd", "cat", "rm", "cp", "mv", "sh", "bash", "su" ->
                Result.Invalid("'$head' is not available. Type help.")
            else -> manage(tokens)
        }
    }

    private fun python(args: List<String>): Result = when {
        args.isEmpty() -> Result.Run(Job.shell())
        args.first().substringAfterLast('/') == "manage.py" -> manage(args.drop(1))
        args.take(2) == listOf("-m", "pip") -> Result.Run(Job.pip(args.drop(2)))
        args.size == 2 && args[0] == "-c" -> Result.Run(Job.manage("shell", "-c", args[1]))
        else -> Result.Invalid("Supported: python, python manage.py ..., python -m pip ..., python -c \"code\"")
    }

    private fun manage(args: List<String>): Result =
        if (args.isEmpty()) Result.Run(Job.manage("help")) else Result.Run(Job.manage(args))
}
