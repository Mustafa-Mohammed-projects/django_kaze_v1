package com.kaze.django.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kaze.django.R
import com.kaze.django.engine.LogBuffer
import com.kaze.django.engine.LogLine
import com.kaze.django.engine.ServerState
import com.kaze.django.ui.theme.CodeTextStyle
import com.kaze.django.ui.theme.LocalCodeColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Ltr(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = CardDefaults.outlinedCardBorder(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
fun StatusBadge(state: ServerState) {
    val code = LocalCodeColors.current
    val color by animateColorAsState(
        when (state) {
            ServerState.RUNNING -> code.running
            ServerState.STARTING, ServerState.RESTARTING -> code.busy
            ServerState.ERROR -> MaterialTheme.colorScheme.error
            ServerState.STOPPED -> MaterialTheme.colorScheme.outline
        },
        label = "status",
    )
    val label = stringResource(
        when (state) {
            ServerState.STOPPED -> R.string.state_stopped
            ServerState.STARTING -> R.string.state_starting
            ServerState.RUNNING -> R.string.state_running
            ServerState.RESTARTING -> R.string.state_restarting
            ServerState.ERROR -> R.string.state_error
        },
    )
    Surface(color = color.copy(alpha = 0.14f), shape = CircleShape) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Text(label, Modifier.padding(start = 8.dp), color = color, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun EmptyState(message: String, modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ConfirmDialog(message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun NameDialog(
    title: String,
    initial: String = "",
    hint: String? = null,
    isValid: (String) -> Boolean = { it.isNotBlank() && '/' !in it },
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                isError = value.isNotEmpty() && !isValid(value),
                supportingText = hint?.let { { Text(it) } },
            )
        },
        confirmButton = {
            TextButton(enabled = isValid(value), onClick = { onDismiss(); onConfirm(value) }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

/** Log panel with copy, export and clear. Follows new output unless the user scrolled up. */
@Composable
fun LogPanel(title: String, log: LogBuffer, lines: List<LogLine>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.copied)
    val exported = stringResource(R.string.exported)
    val failed = stringResource(R.string.error_generic)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = log.asText()
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
            }
            context.toast(result.fold({ exported }, { failed.format(it.message) }))
        }
    }
    val list = rememberLazyListState()
    val last = lines.lastOrNull()
    LaunchedEffect(last) {
        if (last == null) return@LaunchedEffect
        val visible = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (!list.isScrollInProgress && visible >= lines.size - 40) list.scrollToItem(lines.lastIndex)
    }

    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.medium) {
        Column {
            Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    // The clipboard travels through Binder, so keep only the newest part.
                    clipboard.setPrimaryClip(ClipData.newPlainText(title, log.asText().takeLast(100_000)))
                    context.toast(copied)
                }) { Icon(Icons.Outlined.ContentCopy, stringResource(R.string.copy)) }
                IconButton(onClick = { export.launch("django_kaze.log") }) {
                    Icon(Icons.Outlined.FileDownload, stringResource(R.string.export))
                }
                IconButton(onClick = log::clear) { Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.clear)) }
            }
            if (lines.isEmpty()) {
                EmptyState(stringResource(R.string.log_empty))
            } else {
                Ltr {
                    SelectionContainer {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            state = list,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            items(lines, key = { it.id }) { line ->
                                Text(
                                    line.text,
                                    Modifier.fillMaxWidth(),
                                    style = CodeTextStyle.copy(
                                        color = if (line.isError) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurface,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
