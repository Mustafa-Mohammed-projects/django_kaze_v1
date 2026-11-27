package com.kaze.django.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kaze.django.KazeApp
import com.kaze.django.data.Settings
import com.kaze.django.data.ThemeMode
import com.kaze.django.domain.Job
import com.kaze.django.domain.Project
import com.kaze.django.engine.ServerConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** App-wide state: settings, projects, the server and one-shot commands. */
class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as KazeApp).container
    val server = container.server
    val commands = container.commands

    /** Null until DataStore has been read, so the language gate never flashes. */
    val settings: StateFlow<Settings?> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val projects = container.projects.projects

    val activeProject: StateFlow<Project?> =
        combine(projects, container.settings.settings) { all, current ->
            all.firstOrNull { it.id == current.activeProjectId } ?: all.firstOrNull()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    /** Terminal history, newest last. Lines typed into running commands are never stored. */
    val history = mutableListOf<String>()

    init {
        viewModelScope.launch { container.projects.refresh() }
    }

    fun chooseLanguage() = launch { container.settings.markLanguageChosen() }
    fun setTheme(mode: ThemeMode) = launch { container.settings.setTheme(mode) }
    fun setPort(port: Int) = launch { container.settings.setPort(port) }
    fun setLan(lan: Boolean) = launch { container.settings.setLan(lan) }
    fun select(project: Project) = launch { container.settings.setActiveProject(project.id) }

    fun createProject(name: String) = longTask { select(container.projects.create(name)) }
    fun importZip(uri: Uri) = longTask { select(container.projects.importZip(uri)) }
    fun importFolder(uri: Uri) = longTask { select(container.projects.importFolder(uri)) }
    fun export(project: Project, uri: Uri) = longTask { container.projects.export(project, uri) }

    fun delete(project: Project) = longTask {
        if (server.status.value.projectId == project.id) server.stop()
        container.projects.delete(project)
    }

    fun startServer() {
        val project = activeProject.value ?: return
        val current = settings.value ?: return
        server.start(ServerConfig(project, current.port, current.lan))
    }

    /** Returns false when a job is already running. */
    fun run(job: Job): Boolean {
        val project = activeProject.value
        if (job.needsProject && project == null) return false
        return commands.run(job, project?.root)
    }

    fun clearError() {
        _error.value = null
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun longTask(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _error.value = error.message ?: error.javaClass.simpleName
            } finally {
                _busy.value = false
            }
        }
    }
}
