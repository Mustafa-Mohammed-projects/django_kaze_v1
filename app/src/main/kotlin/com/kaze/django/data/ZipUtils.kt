package com.kaze.django.data

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Directories that are never imported or exported: they are rebuilt or useless on Android. */
val SKIPPED_DIRECTORIES = setOf("venv", ".venv", "env", "__pycache__", ".git", "node_modules", ".idea", "__MACOSX")

/** Caps the size of an import, which also defuses zip bombs. */
class ImportBudget(private var bytes: Long = 500L shl 20, private var files: Int = 20_000) {
    fun file() {
        if (--files < 0) throw IOException("Too many files")
    }

    fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return
            bytes -= read
            if (bytes < 0) throw IOException("The project is larger than the import limit")
            output.write(buffer, 0, read)
        }
    }
}

object ZipUtils {
    fun isSkipped(path: String): Boolean {
        val parts = path.split('/')
        // "env" and "venv" may also be real file names, so only directory components count.
        return parts.dropLast(1).any { it in SKIPPED_DIRECTORIES }
    }

    fun unzip(source: InputStream, target: File, budget: ImportBudget = ImportBudget()) {
        val root = target.canonicalFile
        ZipInputStream(source.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                val file = File(root, name).canonicalFile
                // Zip-slip protection: nothing may escape the target directory.
                if (!file.path.startsWith(root.path + File.separator)) throw IOException("Unsafe path in archive: $name")
                if (entry.isDirectory || isSkipped(name)) continue
                budget.file()
                file.parentFile?.mkdirs()
                file.outputStream().use { budget.copy(zip, it) }
            }
        }
    }

    fun zip(directory: File, target: OutputStream) {
        ZipOutputStream(target.buffered()).use { zip ->
            directory.walkTopDown()
                .onEnter { it == directory || it.name !in SKIPPED_DIRECTORIES }
                .filter { it.isFile }
                .forEach { file ->
                    val relative = file.relativeTo(directory).invariantSeparatorsPath
                    zip.putNextEntry(ZipEntry("${directory.name}/$relative"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
    }
}
