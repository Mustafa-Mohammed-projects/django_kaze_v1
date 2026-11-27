package com.kaze.django.data

import java.io.File

object ProjectLocator {
    /** The shallowest directory (at most [maxDepth] levels down) that contains manage.py. */
    fun findRoot(directory: File, maxDepth: Int = 3): File? {
        var level = listOf(directory)
        repeat(maxDepth + 1) {
            level.firstOrNull { File(it, "manage.py").isFile }?.let { return it }
            level = level.flatMap { parent ->
                parent.listFiles { child -> child.isDirectory && child.name !in SKIPPED_DIRECTORIES }
                    ?.sortedBy { it.name }.orEmpty()
            }
        }
        return null
    }

    /** True if a settings module exists: settings.py or a settings package. */
    fun hasSettings(root: File): Boolean = root.walkTopDown()
        .maxDepth(4)
        .onEnter { it == root || it.name !in SKIPPED_DIRECTORIES }
        .any {
            (it.isFile && it.name == "settings.py") ||
                (it.isDirectory && it.name == "settings" && File(it, "__init__.py").isFile)
        }
}
