package com.kaze.django.engine

import android.content.Context
import android.os.Message
import androidx.core.os.bundleOf
import com.kaze.django.domain.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

data class JobStatus(
    val running: Job? = null,
    val lastJob: Job? = null,
    val exitCode: Int? = null,
)

enum class EngineHealth { UNKNOWN, CHECKING, HEALTHY, FAILED }

/** Runs one job at a time in a fresh ":runner" process. */
class CommandRunner(private val context: Context, private val scope: CoroutineScope) {
    val log = LogBuffer()
    private val _status = MutableStateFlow(JobStatus())
    val status: StateFlow<JobStatus> = _status
    private val _health = MutableStateFlow(EngineHealth.UNKNOWN)
    val health: StateFlow<EngineHealth> = _health

    private var connection: EngineConnection? = null
    private var previousDeath: EngineConnection? = null

    /** Must be called on the main thread. Returns false if another job is running. */
    fun run(job: Job, projectDir: File?): Boolean {
        if (_status.value.running != null) return false
        _status.value = JobStatus(running = job, lastJob = job)
        if (job.kind == Job.Kind.DOCTOR) _health.value = EngineHealth.CHECKING
        log.line("$ ${job.display}")
        scope.launch {
            previousDeath?.let { old -> withTimeoutOrNull(3_000) { old.death.await() } }
            previousDeath = null
            if (_status.value.running !== job) return@launch // cancelled while waiting
            val next = EngineConnection(
                context,
                RunnerService::class.java,
                onConnected = {
                    it.send(
                        Protocol.RUN,
                        bundleOf(
                            Protocol.KEY_KIND to job.kind.name.lowercase(java.util.Locale.ROOT),
                            Protocol.KEY_ARGS to job.args.toTypedArray(),
                            Protocol.KEY_PROJECT_DIR to projectDir?.absolutePath,
                            Protocol.KEY_ENV to job.environment.map { (k, v) -> "$k=$v" }.toTypedArray(),
                        ),
                    )
                },
                onEvent = ::handleEvent,
                onDeath = { dead -> if (dead === connection) finish(-1) },
            )
            connection = next
            if (!next.bind()) finish(-1)
        }
        return true
    }

    fun sendInput(line: String, secret: Boolean = false) {
        val current = connection ?: return
        // The Python shell echoes its own input; prompts from commands do not.
        val isShell = _status.value.running?.isShell == true
        if (!isShell) {
            log.append((if (secret) "••••" else line) + "\n")
        }
        current.send(Protocol.INPUT, bundleOf(Protocol.KEY_TEXT to line))
    }

    fun cancel() {
        if (_status.value.running == null) return
        connection?.send(Protocol.STOP)
        finish(130)
    }

    private fun handleEvent(source: EngineConnection, message: Message) {
        if (source !== connection) return
        val data = message.data
        when (message.what) {
            Protocol.OUTPUT -> {
                val texts = data.getStringArray(Protocol.KEY_TEXTS) ?: return
                val errors = data.getBooleanArray(Protocol.KEY_ERRORS) ?: return
                texts.forEachIndexed { index, text -> log.append(text, errors.getOrElse(index) { false }) }
            }
            Protocol.DONE -> finish(data.getInt(Protocol.KEY_CODE, 1))
        }
    }

    private fun finish(code: Int) {
        val job = _status.value.running ?: return
        val current = connection
        connection = null
        previousDeath = current
        current?.release() // The service kills its process when unbound.
        if (job.kind == Job.Kind.DOCTOR) {
            _health.value = if (code == 0) EngineHealth.HEALTHY else EngineHealth.FAILED
        }
        log.line("[exit $code]", isError = code != 0)
        _status.value = JobStatus(running = null, lastJob = job, exitCode = code)
    }
}
