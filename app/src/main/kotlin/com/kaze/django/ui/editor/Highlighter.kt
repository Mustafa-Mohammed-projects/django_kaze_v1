package com.kaze.django.ui.editor

/** Pure tokenizer: no Android types, so it is unit-testable. */
object Highlighter {
    enum class Kind { KEYWORD, STRING, COMMENT, NUMBER, DECORATOR, TAG, TEMPLATE, KEY }

    data class Span(val start: Int, val end: Int, val kind: Kind)

    private class Rule(val regex: Regex, val kinds: List<Kind?>)

    private fun rule(vararg parts: Pair<String, Kind>, ignoreCase: Boolean = false): Rule {
        // One alternation: the earliest match wins, so "#" inside a string stays a string.
        val pattern = parts.joinToString("|") { "(${it.first})" }
        val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        return Rule(Regex(pattern, options), parts.map { it.second })
    }

    // Possessive loops (*+) avoid deep recursion in java.util.regex on long strings.
    private const val DOUBLE = "\"(?:[^\"\\\\\\n]++|\\\\.)*+\"?"
    private const val SINGLE = "'(?:[^'\\\\\\n]++|\\\\.)*+'?"
    private const val NUMBER = "\\b\\d+(?:\\.\\d+)?\\b"

    private val python = rule(
        "\"\"\"[\\s\\S]*?(?:\"\"\"|\\z)|'''[\\s\\S]*?(?:'''|\\z)" to Kind.STRING,
        "$DOUBLE|$SINGLE" to Kind.STRING,
        "#[^\\n]*" to Kind.COMMENT,
        "(?m:^)[ \\t]*@[\\w.]+" to Kind.DECORATOR,
        "\\b(?:False|None|True|and|as|assert|async|await|break|class|continue|def|del|elif|else|except|finally|for|from|global|if|import|in|is|lambda|nonlocal|not|or|pass|raise|return|try|while|with|yield|self)\\b" to Kind.KEYWORD,
        NUMBER to Kind.NUMBER,
    )
    private val markup = rule(
        "<!--[\\s\\S]*?(?:-->|\\z)|\\{#[^\\n]*?#\\}" to Kind.COMMENT,
        "\\{%[^\\n]*?%\\}|\\{\\{[^\\n]*?\\}\\}" to Kind.TEMPLATE,
        "</?[A-Za-z][\\w:-]*|/?>" to Kind.TAG,
        "$DOUBLE|$SINGLE" to Kind.STRING,
    )
    private val css = rule(
        "/\\*[\\s\\S]*?(?:\\*/|\\z)" to Kind.COMMENT,
        "$DOUBLE|$SINGLE" to Kind.STRING,
        "[A-Za-z-]+(?=\\s*:[^{\\n]*;)" to Kind.KEY,
        "#[0-9A-Fa-f]{3,8}\\b|$NUMBER" to Kind.NUMBER,
        "@[\\w-]+" to Kind.KEYWORD,
    )
    private val script = rule(
        "//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|\\z)" to Kind.COMMENT,
        "$DOUBLE|$SINGLE|`[^`]*`?" to Kind.STRING,
        "\\b(?:async|await|break|case|catch|class|const|continue|default|delete|else|export|extends|false|finally|for|function|if|import|in|instanceof|let|new|null|return|switch|this|throw|true|try|typeof|undefined|var|while|yield)\\b" to Kind.KEYWORD,
        NUMBER to Kind.NUMBER,
    )
    private val json = rule(
        "$DOUBLE(?=\\s*:)" to Kind.KEY,
        DOUBLE to Kind.STRING,
        "\\b(?:true|false|null)\\b" to Kind.KEYWORD,
        NUMBER to Kind.NUMBER,
    )
    private val config = rule(
        "(?m:^)[ \\t]*#[^\\n]*" to Kind.COMMENT,
        "(?m:^)[A-Za-z_][\\w.\\[\\]-]*" to Kind.KEY,
        "$DOUBLE|$SINGLE" to Kind.STRING,
        NUMBER to Kind.NUMBER,
    )

    fun highlight(fileName: String, text: String): List<Span> {
        val lower = fileName.lowercase()
        val rule = when (lower.substringAfterLast('.', "")) {
            "py" -> python
            "html", "htm", "xml", "svg" -> markup
            "css", "scss" -> css
            "js", "ts" -> script
            "json" -> json
            "env", "ini", "toml", "cfg", "txt", "yml", "yaml" -> config
            else -> return emptyList()
        }
        return rule.regex.findAll(text).mapNotNull { match ->
            val index = rule.kinds.indices.firstOrNull { match.groups[it + 1] != null }
            val kind = index?.let { rule.kinds[it] } ?: return@mapNotNull null
            Span(match.range.first, match.range.last + 1, kind)
        }.toList()
    }
}
