package com.kaze.django.ui.editor

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kaze.django.KazeApp
import com.kaze.django.data.FileNode
import com.kaze.django.data.TextFile
import com.kaze.django.domain.Project
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

enum class EditorNotice { SAVED, SAVED_RESTARTING, UNREADABLE }

data class EditorState(
    val projectId: String? = null,
    val tree: List<FileNode> = emptyList(),
    val expanded: Set<String> = emptySet(),
    val file: TextFile? = null,
    val value: TextFieldValue = TextFieldValue(),
    val showTree: Boolean = true,
    val canUndo: Boolean = false,
    val saving: Boolean = false,
) {
    val dirty: Boolean get() = file != null && value.text != file.text
}

/** Keeps one editing session per project, so switching projects never loses unsaved text. */
class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as KazeApp).container

    var state by mutableStateOf(EditorState())
        private set
    var notice by mutableStateOf<EditorNotice?>(null)
    var error by mutableStateOf<String?>(null)

    private val sessions = HashMap<String, Pair<EditorState, ArrayDeque<TextFieldValue>>>()
    private var undo = ArrayDeque<TextFieldValue>()
    private var lastSnapshot = 0L

    fun open(project: Project) {
        if (state.projectId != project.id) {
            state.projectId?.let { sessions[it] = state to undo }
            val saved = sessions[project.id]
            state = saved?.first ?: EditorState(projectId = project.id)
            undo = saved?.second ?: ArrayDeque()
        }
        refresh(project)
    }

    fun forget(project: Project) {
        sessions.remove(project.id)
        if (state.projectId == project.id) {
            state = EditorState()
            undo = ArrayDeque()
        }
    }

    fun refresh(project: Project) = guarded {
        val tree = container.files.tree(project.root, state.expanded)
        if (state.projectId == project.id) state = state.copy(tree = tree)
    }

    fun toggle(project: Project, directory: File) {
        val path = directory.path
        state = state.copy(expanded = if (path in state.expanded) state.expanded - path else state.expanded + path)
        refresh(project)
    }

    fun showTree(show: Boolean) {
        state = state.copy(showTree = show)
    }

    /** The caller resolves unsaved changes before calling this. */
    fun openFile(project: Project, file: File) = guarded {
        val loaded = container.files.read(project.root, file)
        if (state.projectId != project.id) return@guarded
        if (loaded == null) {
            notice = EditorNotice.UNREADABLE
        } else {
            undo.clear()
            state = state.copy(file = loaded, value = TextFieldValue(loaded.text), showTree = false, canUndo = false)
        }
    }

    fun closeFile() {
        undo.clear()
        state = state.copy(file = null, value = TextFieldValue(), showTree = true, canUndo = false)
    }

    fun discard() {
        val file = state.file ?: return
        undo.clear()
        state = state.copy(value = TextFieldValue(file.text), canUndo = false)
    }

    fun onValueChange(new: TextFieldValue) {
        val old = state.value
        var next = new
        if (old.text != new.text) {
            TextOps.autoIndent(old.text, new.text, new.selection.end)?.let {
                next = TextFieldValue(it.text, TextRange(it.cursor))
            }
            snapshot(old, force = false)
        }
        state = state.copy(value = next, canUndo = undo.isNotEmpty())
    }

    fun insert(text: String) = modify {
        TextOps.insert(state.value.text, state.value.selection.start, state.value.selection.end, text)
    }

    fun insertSnippet(block: String) = modify {
        TextOps.insertBlock(state.value.text, state.value.selection.end, block)
    }

    fun select(start: Int, end: Int) {
        val length = state.value.text.length
        state = state.copy(value = state.value.copy(selection = TextRange(start.coerceIn(0, length), end.coerceIn(0, length))))
    }

    fun undo() {
        val previous = undo.removeLastOrNull() ?: return
        lastSnapshot = 0
        state = state.copy(value = previous, canUndo = undo.isNotEmpty())
    }

    fun save(project: Project, then: () -> Unit = {}) {
        val file = state.file ?: return
        if (state.saving || state.projectId != project.id) return
        val text = state.value.text
        state = state.copy(saving = true)
        viewModelScope.launch {
            try {
                val result = container.saveFile(project, file, text)
                if (state.file?.file == file.file) state = state.copy(file = result.file)
                notice = if (result.restarting) EditorNotice.SAVED_RESTARTING else EditorNotice.SAVED
                then()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message
            } finally {
                state = state.copy(saving = false)
            }
        }
    }

    fun create(project: Project, parent: File, name: String, directory: Boolean) = guarded {
        container.files.create(project.root, parent, name, directory)
        if (parent != project.root) state = state.copy(expanded = state.expanded + parent.path)
        refresh(project)
    }

    fun rename(project: Project, file: File, name: String) = guarded {
        container.files.rename(project.root, file, name)
        closeIfAffected(file)
        refresh(project)
    }

    fun delete(project: Project, file: File) = guarded {
        container.files.delete(project.root, file)
        closeIfAffected(file)
        refresh(project)
    }

    /** True if renaming or deleting [target] would affect the open file. */
    private fun closeIfAffected(target: File) {
        val open = state.file?.file ?: return
        if (open == target || open.path.startsWith(target.path + File.separator)) {
            closeFile()
        }
    }

    private fun modify(edit: () -> TextOps.Edit) {
        if (state.file == null) return
        snapshot(state.value, force = true)
        val result = edit()
        state = state.copy(value = TextFieldValue(result.text, TextRange(result.cursor)), canUndo = true)
    }

    private fun snapshot(value: TextFieldValue, force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!force && now - lastSnapshot < 800 && undo.isNotEmpty()) return
        lastSnapshot = now
        undo.addLast(value)
        if (undo.size > 50) undo.removeFirst()
    }

    private fun guarded(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: failure.javaClass.simpleName
            }
        }
    }
}
