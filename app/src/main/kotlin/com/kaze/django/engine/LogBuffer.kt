package com.kaze.django.engine

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class LogLine(val id: Long, val text: String, val isError: Boolean)

/** Bounded, line-oriented log. Handles partial lines (prompts) and carriage returns. */
class LogBuffer(private val maxLines: Int = 2_000, private val maxLineLength: Int = 4_000) {
    private val lines = ArrayDeque<LogLine>()
    private var nextId = 0L
    private var open = false
    private val _state = MutableStateFlow<List<LogLine>>(emptyList())
    val state: StateFlow<List<LogLine>> = _state

    @Synchronized
    fun append(text: String, isError: Boolean = false) {
        if (text.isEmpty()) return
        val parts = text.replace("\r\n", "\n").split('\n')
        parts.forEachIndexed { index, part ->
            val endsLine = index < parts.lastIndex
            if (index == parts.lastIndex && part.isEmpty()) return@forEachIndexed
            val clean = ANSI.replace(part, "")
            val last = lines.lastOrNull()
            if (open && last != null && last.isError == isError) {
                lines[lines.lastIndex] = last.copy(text = merge(last.text, clean))
            } else {
                lines.addLast(LogLine(nextId++, merge("", clean), isError))
            }
            open = !endsLine
        }
        while (lines.size > maxLines) lines.removeFirst()
        _state.value = lines.toList()
    }

    fun line(text: String, isError: Boolean = false) {
        endLine()
        append(text + "\n", isError)
    }

    @Synchronized
    fun endLine() {
        open = false
    }

    @Synchronized
    fun clear() {
        lines.clear()
        open = false
        _state.value = emptyList()
    }

    @Synchronized
    fun asText(): String = lines.joinToString("\n") { it.text }

    private fun merge(previous: String, addition: String): String {
        val joined = previous + addition
        val afterReturn = joined.trimEnd('\r').substringAfterLast('\r')
        return afterReturn.take(maxLineLength)
    }

    private companion object {
        val ANSI = Regex("\u001B\\[[0-9;?]*[A-Za-z]")
    }
}
