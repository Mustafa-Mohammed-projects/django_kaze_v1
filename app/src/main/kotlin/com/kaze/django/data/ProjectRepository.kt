package com.kaze.django.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.kaze.django.domain.DjangoTemplates
import com.kaze.django.domain.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.UUID

/** Projects live in app-private storage: Python needs real file paths. */
class ProjectRepository(private val context: Context) {
    private val workspace = File(context.filesDir, "projects")
    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _projects.value = workspace.listFiles { file -> file.isDirectory }
            .orEmpty()
            .sortedBy { it.name.lowercase() }
            .mapNotNull { directory ->
                ProjectLocator.findRoot(directory)?.let { Project(directory.name, directory.name, it) }
            }
    }

    suspend fun create(name: String): Project = withContext(Dispatchers.IO) {
        require(DjangoTemplates.isValidName(name)) { "Invalid project name" }
        val directory = File(workspace, name)
        if (directory.exists()) throw IOException("A project named $name already exists")
        stage { staging ->
            DjangoTemplates.create(name, secretKey()).forEach { (path, content) ->
                File(staging, path).apply { parentFile?.mkdirs() }.writeText(content)
            }
            move(staging, directory)
        }
        refresh()
        find(name)
    }

    suspend fun importZip(uri: Uri): Project = withContext(Dispatchers.IO) {
        val name = displayName(uri)?.substringBeforeLast('.') ?: "project"
        register(name) { staging ->
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the archive")
            input.use { ZipUtils.unzip(it, staging) }
        }
    }

    suspend fun importFolder(uri: Uri): Project = withContext(Dispatchers.IO) {
        val tree = DocumentFile.fromTreeUri(context, uri) ?: throw IOException("Cannot open the folder")
        register(tree.name ?: "project") { staging -> copyTree(tree, staging, ImportBudget(), depth = 0) }
    }

    suspend fun export(project: Project, uri: Uri) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot write the file")
        output.use { ZipUtils.zip(project.root, it) }
    }

    suspend fun delete(project: Project) = withContext(Dispatchers.IO) {
        val directory = File(workspace, project.id)
        if (directory.parentFile != workspace || !directory.deleteRecursively()) {
            throw IOException("Could not delete ${project.name}")
        }
        refresh()
    }

    private suspend fun register(suggestedName: String, fill: (File) -> Unit): Project {
        var id = ""
        stage { staging ->
            fill(staging)
            val root = ProjectLocator.findRoot(staging) ?: throw IOException("manage.py was not found")
            if (!ProjectLocator.hasSettings(root)) throw IOException("No settings.py or settings package found")
            id = uniqueName(suggestedName)
            // The directory holding manage.py becomes the project directory.
            move(root, File(workspace, id))
        }
        refresh()
        return find(id)
    }

    /** Work happens in a temporary directory, so a failure never leaves half a project. */
    private inline fun stage(block: (File) -> Unit) {
        val staging = File(context.filesDir, "staging/${UUID.randomUUID()}")
        if (!staging.mkdirs()) throw IOException("Cannot create a temporary directory")
        try {
            block(staging)
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun move(source: File, target: File) {
        workspace.mkdirs()
        if (!source.renameTo(target)) throw IOException("Cannot move the project into the workspace")
    }

    private fun find(id: String) = _projects.value.first { it.id == id }

    private fun uniqueName(raw: String): String {
        val base = raw.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_").trim('_').take(40).ifEmpty { "project" }
        var candidate = base
        var index = 2
        while (File(workspace, candidate).exists()) candidate = "${base}_${index++}"
        return candidate
    }

    private fun copyTree(source: DocumentFile, target: File, budget: ImportBudget, depth: Int) {
        if (depth > 30) throw IOException("Folder nesting is too deep")
        for (child in source.listFiles()) {
            val name = child.name ?: continue
            if (name == "." || name == ".." || '/' in name) continue
            val destination = File(target, name)
            if (child.isDirectory) {
                if (name in SKIPPED_DIRECTORIES) continue
                destination.mkdirs()
                copyTree(child, destination, budget, depth + 1)
            } else {
                budget.file()
                val input = context.contentResolver.openInputStream(child.uri) ?: throw IOException("Cannot read $name")
                input.use { stream -> destination.outputStream().use { budget.copy(stream, it) } }
            }
        }
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    private fun secretKey(): String {
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        val random = SecureRandom()
        return (1..50).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }
}
