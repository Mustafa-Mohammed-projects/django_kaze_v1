package com.kaze.django.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaze.django.R
import com.kaze.django.data.Settings
import com.kaze.django.engine.NetworkUtils
import com.kaze.django.engine.ServerState
import com.kaze.django.ui.AppViewModel
import com.kaze.django.ui.components.LogPanel
import com.kaze.django.ui.components.Ltr
import com.kaze.django.ui.components.Section
import com.kaze.django.ui.components.StatusBadge
import com.kaze.django.ui.components.toast
import com.kaze.django.ui.theme.CodeTextStyle

fun openInBrowser(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { context.toast(context.getString(R.string.no_browser)) }
}

@Composable
fun ServerScreen(viewModel: AppViewModel, settings: Settings, onChooseProject: () -> Unit) {
    val context = LocalContext.current
    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val status by viewModel.server.status.collectAsStateWithLifecycle()
    val lines by viewModel.server.log.state.collectAsStateWithLifecycle()
    val active = status.state == ServerState.RUNNING || status.isBusy
    var portText by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    val port = portText.toIntOrNull()?.takeIf { it in 1024..65535 }
    // The server starts whether or not the notification permission is granted.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.startServer()
    }

    fun start() {
        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        if (needsPermission) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.startServer()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(status.state)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onChooseProject) {
                    Text(project?.name ?: stringResource(R.string.choose_project))
                }
            }
            val running = projects.firstOrNull { it.id == status.projectId }
            if (active && running != null && running.id != project?.id) {
                Text(stringResource(R.string.running_other, running.name), color = MaterialTheme.colorScheme.error)
            }
            if (status.state == ServerState.ERROR) {
                Text(status.message, color = MaterialTheme.colorScheme.error)
            }
            if (status.state == ServerState.RUNNING) {
                val addresses = remember(status.generation) { NetworkUtils.localAddresses() }
                Section(status.localUrl) {
                    if (status.lan) {
                        Ltr {
                            SelectionContainer {
                                Column {
                                    addresses.forEach { Text("http://$it:${status.port}/", style = CodeTextStyle) }
                                }
                            }
                        }
                        Text(
                            stringResource(R.string.lan_hosts_hint, addresses.joinToString().ifEmpty { "IP" }),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    OutlinedButton(onClick = { openInBrowser(context, status.localUrl) }) {
                        Icon(Icons.Outlined.OpenInBrowser, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.open_browser))
                    }
                }
            }
            if (!active) {
                Section("${stringResource(R.string.host)} · ${if (settings.lan) "0.0.0.0" else "127.0.0.1"}") {
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { value ->
                            portText = value.filter(Char::isDigit).take(5)
                            portText.toIntOrNull()?.takeIf { it in 1024..65535 }?.let(viewModel::setPort)
                        },
                        label = { Text(stringResource(R.string.port)) },
                        isError = port == null,
                        supportingText = if (port == null) {
                            { Text(stringResource(R.string.invalid_port)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.lan_access), Modifier.weight(1f))
                        Switch(checked = settings.lan, onCheckedChange = viewModel::setLan)
                    }
                    if (settings.lan) {
                        Text(
                            stringResource(R.string.lan_warning),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                EngineSection(viewModel)
            }
        }
        Spacer(Modifier.height(10.dp))
        LogPanel(
            stringResource(R.string.server_log),
            viewModel.server.log,
            lines,
            Modifier.fillMaxWidth().weight(1f).heightIn(min = 140.dp),
        )
        Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val button = Modifier.weight(1f).height(52.dp)
            Button(onClick = ::start, modifier = button, enabled = !active && project != null && port != null) {
                Icon(Icons.Outlined.PlayArrow, null)
                Text(stringResource(R.string.start), maxLines = 1)
            }
            FilledTonalButton(onClick = { viewModel.server.stop() }, modifier = button, enabled = active) {
                Icon(Icons.Outlined.Stop, null)
                Text(stringResource(R.string.stop), maxLines = 1)
            }
            FilledTonalButton(
                onClick = { viewModel.server.restart() },
                modifier = button,
                enabled = status.state == ServerState.RUNNING || status.state == ServerState.ERROR,
            ) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.restart))
            }
        }
    }
}
