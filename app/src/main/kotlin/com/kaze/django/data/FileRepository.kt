package com.kaze.django.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

data class FileNode(val file: File, val depth: Int, val isDirectory: Boolean, val expanded: Boolean)

data class TextFile(val file: File, val text: String, val crlf: Boolean)

/** File access limited to the active project directory. */
class FileRepository {
    suspend fun tree(root: File, expanded: Set<String>): List<FileNode> = withContext(Dispatchers.IO) {
        val result = mutableListOf<FileNode>()
        fun visit(directory: File, depth: Int) {
            directory.listFiles().orEmpty()
                .filter { it.name != "__pycache__" && it.name != ".git" }
                .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
                .forEach { child ->
                    val open = child.isDirectory && child.path in expanded
                    result.add(FileNode(child, depth, child.isDirectory, open))
                    if (open) visit(child, depth + 1)
                }
        }
        visit(root, 0)
        result
    }

    /** Returns null for binary, non UTF-8 or oversized files. */
    suspend fun read(root: File, file: File): TextFile? = withContext(Dispatchers.IO) {
        requireInside(root, file)
        if (file.length() > MAX_BYTES) return@withContext null
        val bytes = file.readBytes()
        if (bytes.contains(0.toByte())) return@withContext null
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val raw = runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
            ?: return@withContext null
        TextFile(file, raw.replace("\r\n", "\n"), crlf = "\r\n" in raw)
    }

    /** Atomic: write next to the target, then rename over it. */
    suspend fun write(root: File, target: TextFile, text: String): TextFile = withContext(Dispatchers.IO) {
        requireInside(root, target.file)
        val file = target.file.canonicalFile
        val temporary = File(file.parentFile, ".${file.name}.kaze-tmp")
        try {
            temporary.writeText(if (target.crlf) text.replace("\n", "\r\n") else text)
            if (!temporary.renameTo(file)) throw IOException("Cannot save ${file.name}")
        } finally {
            temporary.delete()
        }
        target.copy(text = text)
    }

    suspend fun create(root: File, parent: File, name: String, directory: Boolean) = withContext(Dispatchers.IO) {
        val target = child(root, parent, name)
        val created = if (directory) target.mkdir() else target.createNewFile()
        if (!created) throw IOException("Cannot create $name")
        target
    }

    suspend fun rename(root: File, file: File, name: String) = withContext(Dispatchers.IO) {
        requireInside(root, file)
        val parent = file.parentFile ?: throw IOException("No parent directory")
        val target = child(root, parent, name)
        if (target.exists() || !file.renameTo(target)) throw IOException("Cannot rename to $name")
        target
    }

    suspend fun delete(root: File, file: File) = withContext(Dispatchers.IO) {
        requireInside(root, file)
        if (!file.deleteRecursively()) throw IOException("Cannot delete ${file.name}")
    }

    private fun child(root: File, parent: File, name: String): File {
        if (name.isBlank() || name == "." || name == ".." || '/' in name) throw IOException("Invalid name")
        val target = File(parent, name)
        requireInside(root, target)
        return target
    }

    private fun requireInside(root: File, file: File) {
        if (!file.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
            throw IOException("Path is outside the project")
        }
    }

    private companion object {
        const val MAX_BYTES = 400 * 1024
    }
}
