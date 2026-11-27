package com.kaze.django.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaze.django.R
import com.kaze.django.domain.CommandLine
import com.kaze.django.domain.Job
import com.kaze.django.ui.AppViewModel
import com.kaze.django.ui.components.LogPanel
import com.kaze.django.ui.components.Ltr
import com.kaze.django.ui.components.Section
import com.kaze.django.ui.theme.CodeTextStyle

private val codeKeyboard = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = KeyboardType.Ascii,
    imeAction = ImeAction.Send,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConsoleScreen(viewModel: AppViewModel) {
    val status by viewModel.commands.status.collectAsStateWithLifecycle()
    val lines by viewModel.commands.log.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf(R.string.tab_commands, R.string.tab_shell).forEachIndexed { index, label ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(label)) })
            }
        }
        if (status.running != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        // While typing in a command field, the panel gets more of the space.
        val panelWeight = if (WindowInsets.isImeVisible) 2f else 1f
        if (tab == 0) CommandPanel(viewModel, Modifier.weight(panelWeight))
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val running = status.running
            val summary = when {
                running != null -> "${stringResource(R.string.job_running)}: ${running.display}"
                status.exitCode != null -> stringResource(R.string.job_exit, status.exitCode ?: 0)
                else -> ""
            }
            Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1)
            if (running != null) {
                TextButton(onClick = viewModel.commands::cancel) {
                    Icon(Icons.Outlined.Stop, null)
                    Text(stringResource(R.string.stop))
                }
            }
        }
        LogPanel(
            stringResource(R.string.tab_shell),
            viewModel.commands.log,
            lines,
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 12.dp),
        )
        InputRow(viewModel, running = status.running != null, lastOutput = lines.lastOrNull()?.text.orEmpty())
    }
}

@Composable
private fun InputRow(viewModel: AppViewModel, running: Boolean, lastOutput: String) {
    var text by rememberSaveable { mutableStateOf("") }
    var cursor by remember { mutableIntStateOf(viewModel.history.size) }
    val secret = running && lastOutput.trimStart().startsWith("Password")
    val log = viewModel.commands.log

    fun recall(step: Int) {
        cursor = (cursor + step).coerceIn(0, viewModel.history.size)
        text = viewModel.history.getOrElse(cursor) { "" }
    }

    fun submit() {
        if (running) {
            viewModel.commands.sendInput(text, secret)
            text = ""
            return
        }
        val line = text.trim()
        when (val result = CommandLine.parse(line)) {
            CommandLine.Result.Empty -> return
            CommandLine.Result.Clear -> log.clear()
            CommandLine.Result.Help -> log.line(CommandLine.HELP)
            is CommandLine.Result.Invalid -> log.line(result.reason, isError = true)
            is CommandLine.Result.Run -> if (!viewModel.run(result.job)) return
        }
        if (viewModel.history.lastOrNull() != line) viewModel.history.add(line)
        if (viewModel.history.size > 100) viewModel.history.removeAt(0)
        cursor = viewModel.history.size
        text = ""
    }

    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Ltr {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                placeholder = {
                    Text(
                        stringResource(if (running) R.string.input_hint else R.string.shell_hint),
                        maxLines = 1,
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = codeKeyboard,
                keyboardActions = KeyboardActions(onSend = { submit() }),
            )
        }
        IconButton(enabled = !running, onClick = { recall(-1) }) {
            Icon(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.history_prev))
        }
        IconButton(enabled = !running, onClick = { recall(1) }) {
            Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.history_next))
        }
        IconButton(onClick = { submit() }) {
            Icon(Icons.AutoMirrored.Outlined.Send, stringResource(R.string.send))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommandPanel(viewModel: AppViewModel, modifier: Modifier) {
    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val status by viewModel.commands.status.collectAsStateWithLifecycle()
    val idle = status.running == null
    val ready = idle && project != null
    var custom by rememberSaveable { mutableStateOf("") }
    var packageName by rememberSaveable { mutableStateOf("") }
    var superuser by rememberSaveable { mutableStateOf(false) }
    val field = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface)

    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (project == null) Text(stringResource(R.string.no_project), color = MaterialTheme.colorScheme.error)
        Section(stringResource(R.string.django_commands)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "makemigrations" to listOf("makemigrations"),
                    "migrate" to listOf("migrate"),
                    "showmigrations" to listOf("showmigrations"),
                    "check" to listOf("check"),
                    "collectstatic" to listOf("collectstatic", "--noinput"),
                ).forEach { (label, args) ->
                    AssistChip(
                        enabled = ready,
                        onClick = { viewModel.run(Job.manage(args)) },
                        label = { Text(label, style = CodeTextStyle) },
                    )
                }
                AssistChip(
                    enabled = ready,
                    onClick = { superuser = true },
                    label = { Text(stringResource(R.string.create_superuser)) },
                )
                AssistChip(
                    enabled = ready,
                    onClick = { viewModel.run(Job.manage("shell")) },
                    label = { Text(stringResource(R.string.python_shell)) },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ltr {
                    OutlinedTextField(
                        custom, { custom = it }, Modifier.weight(1f),
                        label = { Text(stringResource(R.string.custom_command)) },
                        singleLine = true, textStyle = field, keyboardOptions = codeKeyboard,
                    )
                }
                val args = CommandLine.tokenize(custom).orEmpty()
                TextButton(enabled = ready && args.isNotEmpty(), onClick = { viewModel.run(Job.manage(args)) }) {
                    Text(stringResource(R.string.run))
                }
            }
        }
        Section(stringResource(R.string.packages)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    enabled = ready,
                    onClick = { viewModel.run(Job.requirements()) },
                    label = { Text(stringResource(R.string.install_requirements)) },
                )
                AssistChip(
                    enabled = idle,
                    onClick = { viewModel.run(Job.pip(listOf("list"))) },
                    label = { Text(stringResource(R.string.list_packages)) },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ltr {
                    OutlinedTextField(
                        packageName, { packageName = it }, Modifier.weight(1f),
                        label = { Text(stringResource(R.string.package_name)) },
                        singleLine = true, textStyle = field, keyboardOptions = codeKeyboard,
                    )
                }
                val name = packageName.trim()
                TextButton(
                    // A single requirement, never an option such as "--target".
                    enabled = idle && name.isNotEmpty() && !name.startsWith("-"),
                    onClick = { viewModel.run(Job.pip(listOf("install", name))) },
                ) { Text(stringResource(R.string.install)) }
            }
        }
    }
    if (superuser) {
        SuperuserDialog(
            onCreate = { user, email, password -> viewModel.run(Job.createSuperuser(user, email, password)) },
            onDismiss = { superuser = false },
        )
    }
}

@Composable
private fun SuperuserDialog(onCreate: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var user by rememberSaveable { mutableStateOf("admin") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_superuser)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.username)) }, singleLine = true)
                OutlinedTextField(email, { email = it }, label = { Text(stringResource(R.string.email)) }, singleLine = true)
                OutlinedTextField(
                    password, { password = it },
                    label = { Text(stringResource(R.string.password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = user.isNotBlank() && password.isNotEmpty(),
                onClick = {
                    onCreate(user.trim(), email.trim(), password)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
