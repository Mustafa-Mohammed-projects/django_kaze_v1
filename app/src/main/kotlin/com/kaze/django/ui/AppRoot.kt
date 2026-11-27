package com.kaze.django.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kaze.django.R
import com.kaze.django.data.Settings
import com.kaze.django.engine.ServerState
import com.kaze.django.ui.editor.EditorScreen
import com.kaze.django.ui.editor.EditorViewModel
import com.kaze.django.ui.screens.ConsoleScreen
import com.kaze.django.ui.screens.LanguageScreen
import com.kaze.django.ui.screens.PreviewScreen
import com.kaze.django.ui.screens.ProjectsScreen
import com.kaze.django.ui.screens.ServerScreen
import com.kaze.django.ui.screens.SettingsScreen

private enum class Destination(val route: String, @StringRes val label: Int, val icon: ImageVector) {
    SERVER("server", R.string.nav_server, Icons.Outlined.Dns),
    PROJECTS("projects", R.string.nav_projects, Icons.Outlined.Folder),
    FILES("files", R.string.nav_files, Icons.Outlined.Code),
    CONSOLE("console", R.string.nav_console, Icons.Outlined.Terminal),
    PREVIEW("preview", R.string.nav_preview, Icons.Outlined.Language),
}

private const val SETTINGS = "settings"

@Composable
fun AppRoot(viewModel: AppViewModel, settings: Settings?) {
    Surface(Modifier.fillMaxSize()) {
        when {
            settings == null -> Unit
            !settings.languageChosen -> LanguageScreen(onChosen = { viewModel.chooseLanguage() })
            else -> Workspace(viewModel, settings)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Workspace(viewModel: AppViewModel, settings: Settings) {
    val navigation = rememberNavController()
    val editor: EditorViewModel = composeViewModel()
    val entry by navigation.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val status by viewModel.server.status.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val errorTemplate = stringResource(R.string.error_generic)
    val reloaded = stringResource(R.string.server_reloaded)
    var announced by rememberSaveable { mutableStateOf(status.generation) }
    var sawRestart by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(error) {
        val message = error ?: return@LaunchedEffect
        snackbar.showSnackbar(errorTemplate.format(message), duration = SnackbarDuration.Long)
        viewModel.clearError()
    }
    LaunchedEffect(status.state, status.generation) {
        if (status.state == ServerState.RESTARTING) sawRestart = true
        if (status.state == ServerState.RUNNING && status.generation != announced) {
            announced = status.generation
            if (sawRestart) {
                sawRestart = false
                snackbar.showSnackbar(reloaded)
            }
        }
    }

    fun open(target: String) = navigation.navigate(target) {
        popUpTo(Destination.SERVER.route) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project?.name ?: "django_kaze", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (route == SETTINGS) {
                        IconButton(onClick = { navigation.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back))
                        }
                    }
                },
                actions = {
                    if (route != SETTINGS) {
                        IconButton(onClick = { navigation.navigate(SETTINGS) { launchSingleTop = true } }) {
                            Icon(Icons.Outlined.Settings, stringResource(R.string.settings))
                        }
                    }
                },
            )
        },
        bottomBar = {
            // Hidden while typing, to leave room for code and commands.
            if (!WindowInsets.isImeVisible && route != SETTINGS) {
                NavigationBar {
                    Destination.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = route == destination.route,
                            onClick = { open(destination.route) },
                            icon = { Icon(destination.icon, null) },
                            label = { Text(stringResource(destination.label), maxLines = 1) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            NavHost(navigation, startDestination = Destination.SERVER.route) {
                composable(Destination.SERVER.route) {
                    ServerScreen(viewModel, settings, onChooseProject = { open(Destination.PROJECTS.route) })
                }
                composable(Destination.PROJECTS.route) { ProjectsScreen(viewModel, editor) }
                composable(Destination.FILES.route) { EditorScreen(project, editor) }
                composable(Destination.CONSOLE.route) { ConsoleScreen(viewModel) }
                composable(Destination.PREVIEW.route) { PreviewScreen(viewModel) }
                composable(SETTINGS) { SettingsScreen(viewModel, settings) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}
