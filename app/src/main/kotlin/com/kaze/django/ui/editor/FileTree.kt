package com.kaze.django.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaze.django.R
import com.kaze.django.data.FileNode
import com.kaze.django.ui.components.Ltr
import com.kaze.django.ui.theme.CodeTextStyle

enum class FileAction(val label: Int) {
    NEW_FILE(R.string.new_file),
    NEW_FOLDER(R.string.new_folder),
    RENAME(R.string.rename),
    DELETE(R.string.delete),
}

@Composable
fun FileTree(
    nodes: List<FileNode>,
    onOpen: (FileNode) -> Unit,
    onAction: (FileNode, FileAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Ltr {
        LazyColumn(modifier) {
            items(nodes, key = { it.file.path }) { node ->
                var menu by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(node) }.heightIn(min = 44.dp)
                        .padding(start = (12 + node.depth * 16).dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val icon = when {
                        node.isDirectory && node.expanded -> Icons.Outlined.FolderOpen
                        node.isDirectory -> Icons.Outlined.Folder
                        node.file.extension in setOf("py", "html", "css", "js") -> Icons.Outlined.Code
                        node.file.extension == "json" -> Icons.Outlined.DataObject
                        else -> Icons.Outlined.Description
                    }
                    Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        node.file.name,
                        Modifier.weight(1f).padding(start = 10.dp),
                        style = CodeTextStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Outlined.MoreVert, stringResource(R.string.more), Modifier.size(18.dp))
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            FileAction.entries
                                .filter { node.isDirectory || it == FileAction.RENAME || it == FileAction.DELETE }
                                .forEach { action ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(action.label)) },
                                        onClick = {
                                            menu = false
                                            onAction(node, action)
                                        },
                                    )
                                }
                        }
                    }
                }
            }
        }
    }
}
