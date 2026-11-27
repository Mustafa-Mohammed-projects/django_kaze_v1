package com.kaze.django.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaze.django.R
import com.kaze.django.domain.DjangoTemplates
import com.kaze.django.domain.Project
import com.kaze.django.ui.AppViewModel
import com.kaze.django.ui.components.ConfirmDialog
import com.kaze.django.ui.components.EmptyState
import com.kaze.django.ui.components.NameDialog
import com.kaze.django.ui.editor.EditorViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectsScreen(viewModel: AppViewModel, editor: EditorViewModel) {
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val active by viewModel.activeProject.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var creating by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Project?>(null) }
    // Saved across process death: the file picker may outlive this process.
    var exportingId by rememberSaveable { mutableStateOf<String?>(null) }

    val zip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        it?.let(viewModel::importZip)
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
        it?.let(viewModel::importFolder)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val project = projects.firstOrNull { it.id == exportingId }
        if (uri != null && project != null) viewModel.export(project, uri)
    }

    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = { creating = true }) { Text(stringResource(R.string.new_project)) }
            OutlinedButton(
                enabled = !busy,
                onClick = { zip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            ) { Text(stringResource(R.string.import_zip)) }
            OutlinedButton(enabled = !busy, onClick = { folder.launch(null) }) {
                Text(stringResource(R.string.import_folder))
            }
        }
        if (projects.isEmpty()) {
            EmptyState(stringResource(R.string.projects_empty))
        } else {
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(projects, key = { it.id }) { project ->
                    OutlinedCard(onClick = { viewModel.select(project) }) {
                        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = project.id == active?.id, onClick = { viewModel.select(project) })
                            Column(Modifier.weight(1f)) {
                                Text(project.name, style = MaterialTheme.typography.titleMedium)
                                if (project.id == active?.id) {
                                    Text(
                                        stringResource(R.string.active),
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            IconButton(
                                enabled = !busy,
                                onClick = {
                                    exportingId = project.id
                                    export.launch("${project.name}.zip")
                                },
                            ) { Icon(Icons.Outlined.FileDownload, stringResource(R.string.export_zip)) }
                            IconButton(enabled = !busy, onClick = { deleting = project }) {
                                Icon(Icons.Outlined.Delete, stringResource(R.string.delete))
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        NameDialog(
            title = stringResource(R.string.project_name),
            hint = stringResource(R.string.name_hint),
            isValid = DjangoTemplates::isValidName,
            onConfirm = viewModel::createProject,
            onDismiss = { creating = false },
        )
    }
    deleting?.let { project ->
        ConfirmDialog(
            message = stringResource(R.string.delete_project_confirm, project.name),
            confirm = stringResource(R.string.delete),
            onConfirm = {
                editor.forget(project)
                viewModel.delete(project)
            },
            onDismiss = { deleting = null },
        )
    }
}
