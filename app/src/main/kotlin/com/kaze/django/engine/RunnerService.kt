package com.kaze.django.engine

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import androidx.core.os.bundleOf
import kotlin.concurrent.thread

/** Bound service in the ":runner" process. Runs one job, reports the exit status, then dies. */
class RunnerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val sink = PythonSink()
    private var started = false

    private val messenger by lazy {
        Messenger(Handler(Looper.getMainLooper()) { message ->
            when (message.what) {
                Protocol.RUN -> if (!started) {
                    started = true
                    val client = message.replyTo
                    sink.attach(client)
                    run(message, client)
                }
                Protocol.INPUT -> sink.offerInput(message.data.getString(Protocol.KEY_TEXT).orEmpty())
                Protocol.STOP -> Process.killProcess(Process.myPid())
            }
            true
        })
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onUnbind(intent: Intent?): Boolean {
        // Nobody is listening any more: never leave an orphan interpreter behind.
        Process.killProcess(Process.myPid())
        return false
    }

    private fun run(message: Message, client: Messenger) {
        // Copy now: the Message is recycled when the handler returns.
        val kind = message.data.getString(Protocol.KEY_KIND).orEmpty()
        val args = message.data.getStringArray(Protocol.KEY_ARGS) ?: emptyArray()
        val projectDir = message.data.getString(Protocol.KEY_PROJECT_DIR)
        val environment = message.data.getStringArray(Protocol.KEY_ENV) ?: emptyArray()
        thread(name = "python-job") {
            val code = runCatching {
                PythonRuntime.get(this).getModule("kaze.runner").callAttr(
                    "run",
                    sink,
                    kind,
                    args,
                    projectDir,
                    PythonRuntime.userSite(this).absolutePath,
                    PythonRuntime.workDir(this).absolutePath,
                    environment,
                ).toInt()
            }.getOrElse {
                sink.write(true, "${it.message}\n")
                1
            }
            handler.post {
                sink.flush()
                val done = Message.obtain(null, Protocol.DONE)
                done.data = bundleOf(Protocol.KEY_CODE to code)
                runCatching { client.send(done) }
            }
        }
    }
}
