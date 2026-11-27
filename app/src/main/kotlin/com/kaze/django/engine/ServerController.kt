package com.kaze.django.engine

import android.content.Context
import android.content.Intent
import android.os.Message
import androidx.core.content.ContextCompat
import com.kaze.django.R
import com.kaze.django.domain.Project
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

enum class ServerState { STOPPED, STARTING, RUNNING, RESTARTING, ERROR }

data class ServerConfig(val project: Project, val port: Int, val lan: Boolean) {
    val host: String get() = if (lan) "0.0.0.0" else "127.0.0.1"
}

data class ServerStatus(
    val state: ServerState = ServerState.STOPPED,
    val projectId: String? = null,
    val port: Int = 8000,
    val lan: Boolean = false,
    val message: String = "",
    /** Incremented every time the server comes up; the preview reloads on change. */
    val generation: Int = 0,
) {
    val localUrl: String get() = "http://127.0.0.1:$port/"
    val isBusy: Boolean get() = state == ServerState.STARTING || state == ServerState.RESTARTING
}

/** Owns the server lifecycle in the UI process. Operations are serialized by a mutex. */
class ServerController(private val context: Context, private val scope: CoroutineScope) {
    val log = LogBuffer()
    private val _status = MutableStateFlow(ServerStatus())
    val status: StateFlow<ServerStatus> = _status

    private val mutex = Mutex()
    private var connection: EngineConnection? = null
    private var lastConfig: ServerConfig? = null
    private var restartQueued = false
    private var dying: EngineConnection? = null

    /** Reconnects to a server that outlived the UI process. Binding with 0 never creates it. */
    fun attach() {
        if (connection != null) return
        connection = newConnection().also { it.bind(0) }
    }

    fun start(config: ServerConfig) {
        scope.launch {
            mutex.withLock {
                if (_status.value.state == ServerState.RUNNING || _status.value.isBusy) return@withLock
                log.clear()
                launchServer(config, ServerState.STARTING)
            }
        }
    }

    fun stop() {
        scope.launch {
            mutex.withLock {
                shutdownProcess()
                _status.update { it.copy(state = ServerState.STOPPED, message = "") }
            }
        }
    }

    /** Several requests made while one restart is waiting collapse into a single restart. */
    fun restart(newConfig: ServerConfig? = null) {
        if (restartQueued) return
        restartQueued = true
        scope.launch {
            // Let a start in progress finish, so we never kill a half-initialised database.
            // This waits outside the mutex, so Stop stays responsive.
            withTimeoutOrNull(START_TIMEOUT_MS) { _status.first { !it.isBusy } }
            mutex.withLock {
                restartQueued = false
                if (_status.value.state == ServerState.STOPPED) return@withLock
                val config = newConfig ?: lastConfig ?: return@withLock
                _status.update { it.copy(state = ServerState.RESTARTING, message = "") }
                shutdownProcess()
                log.line("──────── restart ────────")
                launchServer(config, ServerState.RESTARTING)
            }
        }
    }

    /** Called after a file is saved. Returns true if a restart was requested. */
    fun reloadAfterSave(project: Project): Boolean {
        val current = _status.value
        if (current.projectId != project.id) return false
        // ERROR is included so that fixing a syntax error brings the server back.
        val shouldReload = current.state == ServerState.RUNNING || current.isBusy ||
            (current.state == ServerState.ERROR && lastConfig != null)
        if (!shouldReload) return false
        restart(ServerConfig(project, current.port, current.lan))
        return true
    }

    private suspend fun launchServer(config: ServerConfig, transientState: ServerState) {
        lastConfig = config
        connection?.release()
        connection = null
        // A finished process must be gone, or Android would hand it the new start request.
        dying?.let { old -> withTimeoutOrNull(STOP_TIMEOUT_MS) { old.death.await() } }
        dying = null
        _status.update {
            it.copy(state = transientState, projectId = config.project.id, port = config.port, lan = config.lan, message = "")
        }
        val strings = ContextCompat.getContextForLanguage(context)
        val intent = Intent(context, ServerService::class.java)
            .putExtra(Protocol.KEY_PROJECT_ID, config.project.id)
            .putExtra(Protocol.KEY_PROJECT_DIR, config.project.root.absolutePath)
            .putExtra(Protocol.KEY_HOST, config.host)
            .putExtra(Protocol.KEY_PORT, config.port)
            .putExtra(Protocol.KEY_EXTRA_HOSTS, if (config.lan) NetworkUtils.localAddresses().joinToString(",") else "")
            .putExtra(Protocol.KEY_TITLE, "${strings.getString(R.string.notification_running)} · ${config.project.name}")
            .putExtra(Protocol.KEY_STOP_LABEL, strings.getString(R.string.stop))
            .putExtra(Protocol.KEY_CHANNEL, strings.getString(R.string.notification_channel))
        runCatching {
            ContextCompat.startForegroundService(context, intent)
            val next = newConnection()
            connection = next
            check(next.bind()) { "Could not bind the server service" }
        }.onFailure { fail(it.message.orEmpty()) }

        scope.launch {
            val watched = connection
            delay(START_TIMEOUT_MS)
            if (watched != null && watched === connection && _status.value.isBusy) {
                fail("The server did not start in time")
                watched.send(Protocol.STOP)
                watched.release()
            }
        }
    }

    private suspend fun shutdownProcess() {
        val current = connection ?: return
        connection = null
        val wasAlive = current.isAlive
        current.send(Protocol.STOP)
        current.release()
        if (wasAlive) withTimeoutOrNull(STOP_TIMEOUT_MS) { current.death.await() }
        // Covers a service that was started but never connected.
        if (!wasAlive) context.stopService(Intent(context, ServerService::class.java))
    }

    private fun newConnection() = EngineConnection(
        context,
        ServerService::class.java,
        onConnected = { it.send(Protocol.REGISTER) },
        onEvent = ::handleEvent,
        onDeath = { dead ->
            if (dead === connection) {
                connection = null
                dead.release()
                if (_status.value.state != ServerState.STOPPED) {
                    fail(ContextCompat.getContextForLanguage(context).getString(R.string.crashed))
                }
            }
        },
    )

    private fun handleEvent(source: EngineConnection, message: Message) {
        if (source !== connection) return
        val data = message.data
        when (message.what) {
            Protocol.OUTPUT -> {
                val texts = data.getStringArray(Protocol.KEY_TEXTS) ?: return
                val errors = data.getBooleanArray(Protocol.KEY_ERRORS) ?: return
                texts.forEachIndexed { index, text -> log.append(text, errors.getOrElse(index) { false }) }
            }
            Protocol.STATE -> {
                val reported = ServerState.valueOf(data.getString(Protocol.KEY_STATE) ?: return)
                val restoring = lastConfig == null
                _status.update { old ->
                    val shown = if (reported == ServerState.STARTING && old.state == ServerState.RESTARTING) {
                        ServerState.RESTARTING
                    } else {
                        reported
                    }
                    old.copy(
                        state = shown,
                        projectId = data.getString(Protocol.KEY_PROJECT_ID) ?: old.projectId,
                        port = if (restoring) data.getInt(Protocol.KEY_PORT, old.port) else old.port,
                        lan = if (restoring) data.getString(Protocol.KEY_HOST) == "0.0.0.0" else old.lan,
                        message = data.getString(Protocol.KEY_TEXT).orEmpty(),
                        generation = if (reported == ServerState.RUNNING && old.state != ServerState.RUNNING) {
                            old.generation + 1
                        } else {
                            old.generation
                        },
                    )
                }
                if (reported == ServerState.STOPPED || reported == ServerState.ERROR) {
                    connection = null
                    dying = source
                    source.release()
                }
            }
        }
    }

    private fun fail(reason: String) {
        log.line(reason, isError = true)
        _status.update { it.copy(state = ServerState.ERROR, message = reason) }
    }

    private companion object {
        const val START_TIMEOUT_MS = 90_000L
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
