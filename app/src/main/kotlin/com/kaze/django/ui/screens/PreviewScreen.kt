package com.kaze.django.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaze.django.R
import com.kaze.django.engine.ServerState
import com.kaze.django.ui.AppViewModel
import com.kaze.django.ui.components.EmptyState
import com.kaze.django.ui.components.Ltr
import com.kaze.django.ui.theme.CodeTextStyle

private const val DESKTOP_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36"
private val LOCAL_HOSTS = setOf("127.0.0.1", "localhost")

@Composable
fun PreviewScreen(viewModel: AppViewModel) {
    val status by viewModel.server.status.collectAsStateWithLifecycle()
    var path by rememberSaveable { mutableStateOf("/") }
    var desktop by rememberSaveable { mutableStateOf(false) }

    if (status.state != ServerState.RUNNING) {
        if (status.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
        EmptyState(stringResource(R.string.preview_stopped))
        return
    }
    val base = status.localUrl.removeSuffix("/")
    Browser(
        base = base,
        path = path,
        generation = status.generation,
        desktop = desktop,
        onPath = { path = it },
        onDesktop = { desktop = it },
    )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Browser(
    base: String,
    path: String,
    generation: Int,
    desktop: Boolean,
    onPath: (String) -> Unit,
    onDesktop: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var address by remember(path) { mutableStateOf(path) }
    // Not named "progress": WebView has a property of that name which would win inside apply { }.
    var loadProgress by remember { mutableStateOf(100) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    // File uploads, for example in the Django admin.
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        fileCallback?.onReceiveValue(uris.toTypedArray())
        fileCallback = null
    }

    fun go(target: String) {
        val clean = "/" + target.trim().trimStart('/')
        onPath(clean)
        web?.loadUrl(base + clean)
    }

    BackHandler(enabled = canGoBack) { web?.goBack() }
    LaunchedEffect(generation) { web?.reload() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // Browser history is directional, so these controls stay left-to-right.
            Ltr {
                IconButton(enabled = canGoBack, onClick = { web?.goBack() }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                }
                IconButton(enabled = canGoForward, onClick = { web?.goForward() }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, stringResource(R.string.forward))
                }
            }
            IconButton(onClick = { web?.reload() }) { Icon(Icons.Outlined.Refresh, stringResource(R.string.reload)) }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                IconToggleButton(checked = desktop, onCheckedChange = onDesktop) {
                    Icon(
                        Icons.Outlined.DesktopWindows,
                        stringResource(R.string.desktop_view),
                        tint = if (desktop) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    )
                }
                IconButton(onClick = { openInBrowser(context, web?.url ?: (base + path)) }) {
                    Icon(Icons.Outlined.OpenInBrowser, stringResource(R.string.open_browser))
                }
            }
        }
        Ltr {
            Column(Modifier.padding(horizontal = 12.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = CodeTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    prefix = { Text(base.removePrefix("http://"), style = CodeTextStyle) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go(address) }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("/", "/admin/").forEach { route ->
                        AssistChip(onClick = { go(route) }, label = { Text(route, style = CodeTextStyle) })
                    }
                }
            }
        }
        if (loadProgress < 100) LinearProgressIndicator({ loadProgress / 100f }, Modifier.fillMaxWidth())
        AndroidView(
            modifier = Modifier.fillMaxSize().weight(1f),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (request.url.host in LOCAL_HOSTS) return false
                            // Only the local project stays inside the app.
                            if (request.isForMainFrame) openInBrowser(viewContext, request.url.toString())
                            return true
                        }

                        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = update(view)
                        override fun onPageFinished(view: WebView, url: String) = update(view)

                        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                            update(view)
                            val uri = Uri.parse(url)
                            if (uri.host in LOCAL_HOSTS) {
                                val query = uri.encodedQuery?.let { "?$it" }.orEmpty()
                                onPath((uri.encodedPath ?: "/") + query)
                            }
                        }

                        private fun update(view: WebView) {
                            canGoBack = view.canGoBack()
                            canGoForward = view.canGoForward()
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            loadProgress = newProgress
                        }

                        override fun onShowFileChooser(
                            view: WebView,
                            callback: ValueCallback<Array<Uri>>,
                            params: FileChooserParams,
                        ): Boolean {
                            fileCallback?.onReceiveValue(null)
                            fileCallback = callback
                            picker.launch("*/*")
                            return true
                        }
                    }
                    tag = desktop
                    applyViewport(this, desktop)
                    loadUrl(base + path)
                    web = this
                }
            },
            update = { view ->
                if (view.tag != desktop) {
                    view.tag = desktop
                    applyViewport(view, desktop)
                    view.reload()
                }
            },
            onRelease = { view ->
                web = null
                view.destroy()
            },
        )
    }
}

private fun applyViewport(view: WebView, desktop: Boolean) {
    view.settings.setUserAgentString(if (desktop) DESKTOP_AGENT else null)
    view.settings.useWideViewPort = true
    view.settings.loadWithOverviewMode = desktop
    view.setInitialScale(if (desktop) 1 else 0)
}
