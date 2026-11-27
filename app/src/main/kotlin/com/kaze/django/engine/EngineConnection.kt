package com.kaze.django.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import kotlinx.coroutines.CompletableDeferred

/**
 * One binding to one engine process. All callbacks arrive on the main thread.
 * [release] unbinds first, so that a process which then kills itself is not recreated.
 */
class EngineConnection(
    private val context: Context,
    private val serviceClass: Class<*>,
    private val onConnected: (EngineConnection) -> Unit,
    private val onEvent: (EngineConnection, Message) -> Unit,
    private val onDeath: (EngineConnection) -> Unit,
) : ServiceConnection {
    /** Completes when the engine process is gone. */
    val death = CompletableDeferred<Unit>()
    var isAlive = false
        private set
    private var bound = false
    private var remote: Messenger? = null
    private val handler = Handler(Looper.getMainLooper())
    private val replies = Messenger(
        Handler(Looper.getMainLooper()) { message ->
            onEvent(this, message)
            true
        },
    )

    fun bind(flags: Int = Context.BIND_AUTO_CREATE): Boolean {
        bound = context.bindService(Intent(context, serviceClass), this, flags)
        return bound
    }

    fun send(what: Int, data: Bundle? = null): Boolean {
        val target = remote ?: return false
        val message = Message.obtain(null, what)
        message.replyTo = replies
        if (data != null) message.data = data
        return runCatching { target.send(message) }.isSuccess
    }

    fun release() {
        if (bound) {
            bound = false
            runCatching { context.unbindService(this) }
        }
        // A process that never connected has nothing to wait for.
        if (!isAlive) death.complete(Unit)
    }

    override fun onServiceConnected(name: ComponentName?, service: IBinder) {
        remote = Messenger(service)
        isAlive = true
        runCatching { service.linkToDeath({ handler.post(::died) }, 0) }.onFailure { died() }
        if (!death.isCompleted) onConnected(this)
    }

    override fun onServiceDisconnected(name: ComponentName?) = died()

    private fun died() {
        if (death.isCompleted) return
        isAlive = false
        remote = null
        death.complete(Unit)
        onDeath(this)
    }
}
