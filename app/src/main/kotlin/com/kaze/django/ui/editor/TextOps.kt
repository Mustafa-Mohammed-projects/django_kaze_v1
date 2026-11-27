package com.kaze.django.ui.editor

/** Pure text editing helpers. */
object TextOps {
    data class Edit(val text: String, val cursor: Int)

    /** If [new] is [old] plus one typed newline, copy the indentation (and add a level after ':'). */
    fun autoIndent(old: String, new: String, cursor: Int): Edit? {
        if (new.length != old.length + 1 || cursor !in 1..new.length || new[cursor - 1] != '\n') return null
        if (new.removeRange(cursor - 1, cursor) != old) return null
        val before = new.substring(0, cursor - 1)
        val line = before.substringAfterLast('\n')
        var indent = line.takeWhile { it == ' ' || it == '\t' }
        if (line.trimEnd().endsWith(':')) indent += "    "
        if (indent.isEmpty()) return null
        return Edit(new.substring(0, cursor) + indent + new.substring(cursor), cursor + indent.length)
    }

    fun insert(text: String, start: Int, end: Int, value: String): Edit {
        val from = minOf(start, end).coerceIn(0, text.length)
        val to = maxOf(start, end).coerceIn(0, text.length)
        return Edit(text.replaceRange(from, to, value), from + value.length)
    }

    /** Inserts a block on its own line, indented like the current line. */
    fun insertBlock(text: String, cursor: Int, block: String): Edit {
        val at = cursor.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', at - 1).let { if (at == 0) 0 else it + 1 }
        val lineEnd = text.indexOf('\n', at).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val body = block.trimEnd('\n').lines().joinToString("\n") { if (it.isEmpty()) it else indent + it }
        return if (line.isBlank()) {
            Edit(text.replaceRange(lineStart, lineEnd, body), lineStart + body.length)
        } else {
            val value = "\n" + body
            Edit(text.replaceRange(lineEnd, lineEnd, value), lineEnd + value.length)
        }
    }

    fun findAll(text: String, query: String): List<Int> {
        if (query.isEmpty()) return emptyList()
        val found = mutableListOf<Int>()
        var index = text.indexOf(query, ignoreCase = true)
        while (index >= 0 && found.size < 5_000) {
            found.add(index)
            index = text.indexOf(query, index + query.length, ignoreCase = true)
        }
        return found
    }
}
