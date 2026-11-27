package com.kaze.django.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PostAdd
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaze.django.KazeApp
import com.kaze.django.R
import com.kaze.django.data.FileNode
import com.kaze.django.domain.Project
import com.kaze.django.domain.Snippets
import com.kaze.django.engine.ServerState
import com.kaze.django.ui.components.ConfirmDialog
import com.kaze.django.ui.components.EmptyState
import com.kaze.django.ui.components.Ltr
import com.kaze.django.ui.components.NameDialog
import com.kaze.django.ui.components.toast
import com.kaze.django.ui.theme.CodeTextStyle
import com.kaze.django.ui.theme.LocalCodeColors
import kotlinx.coroutines.launch
import java.io.File

private val SYMBOLS = listOf("    ", ":", "(", ")", "[", "]", "{", "}", "\"", "'", "=", "_", ".", ",", "#", "<", ">", "/", "%")

@Composable
fun EditorScreen(project: Project?, editor: EditorViewModel) {
    if (project == null) {
        EmptyState(stringResource(R.string.no_project))
        return
    }
    LaunchedEffect(project.id) { editor.open(project) }
    val state = editor.state
    if (state.projectId != project.id) return

    val context = LocalContext.current
    val server = (context.applicationContext as KazeApp).container.server
    val status by server.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val vertical = rememberScrollState()
    val lineHeight = with(LocalDensity.current) { CodeTextStyle.lineHeight.toPx() }
    var finding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var current by remember { mutableIntStateOf(-1) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var action by remember { mutableStateOf<Pair<FileNode?, FileAction>?>(null) }
    val matches = remember(state.value.text, query, finding) {
        if (finding) TextOps.findAll(state.value.text, query) else emptyList()
    }

    val saved = stringResource(R.string.saved)
    val restarting = stringResource(R.string.saved_restarting)
    val unreadable = stringResource(R.string.file_too_large)
    val failed = stringResource(R.string.error_generic)
    LaunchedEffect(editor.notice, editor.error) {
        editor.notice?.let {
            context.toast(
                when (it) {
                    EditorNotice.SAVED -> saved
                    EditorNotice.SAVED_RESTARTING -> restarting
                    EditorNotice.UNREADABLE -> unreadable
                },
            )
            editor.notice = null
        }
        editor.error?.let {
            context.toast(failed.format(it))
            editor.error = null
        }
    }

    /** Runs [next] now, or after the user decides what to do with unsaved text. */
    fun guard(next: () -> Unit) {
        if (state.dirty) pending = next else next()
    }

    fun jump(step: Int) {
        if (matches.isEmpty()) return
        current = if (current < 0) 0 else Math.floorMod(current + step, matches.size)
        val start = matches[current.coerceIn(0, matches.lastIndex)]
        editor.select(start, start + query.length)
        val line = state.value.text.take(start).count { it == '\n' }
        scope.launch { vertical.animateScrollTo((line * lineHeight - lineHeight * 4).toInt().coerceAtLeast(0)) }
    }

    BackHandler(enabled = state.file != null) {
        if (state.showTree) editor.showTree(false) else guard { editor.closeFile() }
    }

    Column(Modifier.fillMaxSize()) {
        // Non-intrusive reload banner.
        if (status.projectId == project.id && status.state == ServerState.RESTARTING) {
            Surface(color = LocalCodeColors.current.busy.copy(alpha = 0.14f)) {
                Column(Modifier.fillMaxWidth()) {
                    Text(restarting, Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        if (status.projectId == project.id && status.state == ServerState.ERROR) {
            Text(status.message, Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error)
        }
        val file = state.file
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = file != null, onClick = { editor.showTree(!state.showTree) }) {
                Icon(Icons.Outlined.AccountTree, stringResource(R.string.file_tree))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    file?.file?.name ?: project.name,
                    style = CodeTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.dirty) {
                    Text(
                        "● " + stringResource(R.string.unsaved),
                        color = LocalCodeColors.current.busy,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            if (state.showTree || file == null) {
                IconButton(onClick = { action = null to FileAction.NEW_FILE }) {
                    Icon(Icons.Outlined.NoteAdd, stringResource(R.string.new_file))
                }
                IconButton(onClick = { action = null to FileAction.NEW_FOLDER }) {
                    Icon(Icons.Outlined.CreateNewFolder, stringResource(R.string.new_folder))
                }
            } else {
                IconButton(enabled = state.canUndo, onClick = editor::undo) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, stringResource(R.string.undo))
                }
                IconButton(onClick = { finding = !finding }) {
                    Icon(Icons.Outlined.Search, stringResource(R.string.find))
                }
                val snippets = Snippets.forFile(file.file.name)
                if (snippets.isNotEmpty()) {
                    var menu by remember { mutableStateOf(false) }
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Outlined.PostAdd, stringResource(R.string.snippets))
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            snippets.forEach { snippet ->
                                DropdownMenuItem(
                                    text = { Text(snippet.label) },
                                    onClick = {
                                        menu = false
                                        editor.insertSnippet(snippet.code)
                                    },
                                )
                            }
                        }
                    }
                }
                IconButton(enabled = state.dirty && !state.saving, onClick = { editor.save(project) }) {
                    Icon(Icons.Outlined.Save, stringResource(R.string.save))
                }
            }
        }

        if (state.showTree || file == null) {
            if (file == null) {
                Text(
                    stringResource(R.string.files_empty),
                    Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            FileTree(
                nodes = state.tree,
                onOpen = { node ->
                    when {
                        node.isDirectory -> editor.toggle(project, node.file)
                        node.file == file?.file -> editor.showTree(false)
                        else -> guard { editor.openFile(project, node.file) }
                    }
                },
                onAction = { node, chosen -> action = node to chosen },
                modifier = Modifier.weight(1f),
            )
        } else {
            if (finding) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        query,
                        {
                            query = it
                            current = -1
                        },
                        Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.find)) },
                        textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                        suffix = {
                            if (query.isNotEmpty()) {
                                Text(
                                    if (matches.isEmpty()) stringResource(R.string.no_matches)
                                    else "${current + 1}/${matches.size}",
                                )
                            }
                        },
                    )
                    IconButton(onClick = { jump(-1) }) {
                        Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.previous))
                    }
                    IconButton(onClick = { jump(1) }) {
                        Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.next))
                    }
                    IconButton(onClick = { finding = false }) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.close))
                    }
                }
            }
            val highlighted = matches.getOrNull(current)?.let { it until it + query.length }
            CodeEditor(
                file.file.name,
                state.value,
                editor::onValueChange,
                vertical,
                highlighted,
                Modifier.fillMaxWidth().weight(1f),
            )
            Ltr {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    SYMBOLS.forEach { symbol ->
                        TextButton(onClick = { editor.insert(symbol) }) {
                            Text(if (symbol.isBlank()) "⇥" else symbol, style = CodeTextStyle)
                        }
                    }
                }
            }
        }
    }

    pending?.let { next ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.unsaved_title)) },
            text = { Text(stringResource(R.string.unsaved_message, state.file?.file?.name.orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    editor.save(project, then = next)
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pending = null }) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = {
                        pending = null
                        editor.discard()
                        next()
                    }) { Text(stringResource(R.string.discard)) }
                }
            },
        )
    }

    action?.let { (node, chosen) ->
        val target: File = node?.file ?: project.root
        when (chosen) {
            FileAction.DELETE -> ConfirmDialog(
                stringResource(R.string.delete_file_confirm, target.name),
                stringResource(R.string.delete),
                onConfirm = { editor.delete(project, target) },
                onDismiss = { action = null },
            )
            FileAction.RENAME -> NameDialog(
                stringResource(R.string.rename),
                initial = target.name,
                onConfirm = { name -> guard { editor.rename(project, target, name) } },
                onDismiss = { action = null },
            )
            else -> NameDialog(
                stringResource(chosen.label),
                onConfirm = { editor.create(project, target, it, chosen == FileAction.NEW_FOLDER) },
                onDismiss = { action = null },
            )
        }
    }
}
