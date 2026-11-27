package com.kaze.django.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.os.bundleOf
import com.kaze.django.MainActivity
import com.kaze.django.R
import kotlin.concurrent.thread

/** Foreground service in the ":server" process. One process serves exactly one run. */
class ServerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val sink = PythonSink(onReadyCallback = { handler.post { publish(ServerState.RUNNING) } })
    private var client: Messenger? = null
    private var state = ServerState.STOPPED
    private var detail = ""
    private var config: Bundle? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var stopping = false

    private val messenger by lazy {
        Messenger(Handler(Looper.getMainLooper()) { message ->
            when (message.what) {
                Protocol.REGISTER -> {
                    client = message.replyTo
                    client?.let(sink::attach)
                    if (config != null) publish(state, detail)
                }
                Protocol.STOP -> shutdown(ServerState.STOPPED, "")
            }
            true
        })
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown(ServerState.STOPPED, "")
            return START_NOT_STICKY
        }
        val extras = intent?.extras
        if (extras == null || config != null || stopping) return START_NOT_STICKY
        config = extras
        goForeground(extras)
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "django_kaze:server")
            .apply { acquire(WAKE_LOCK_MS) }
        publish(ServerState.STARTING)
        thread(name = "django-server") { runPython(extras) }
        return START_NOT_STICKY
    }

    private fun runPython(extras: Bundle) {
        val error = runCatching {
            PythonRuntime.get(this).getModule("kaze.server").callAttr(
                "serve",
                sink,
                extras.getString(Protocol.KEY_PROJECT_DIR),
                PythonRuntime.userSite(this).absolutePath,
                extras.getString(Protocol.KEY_HOST),
                extras.getInt(Protocol.KEY_PORT),
                extras.getString(Protocol.KEY_EXTRA_HOSTS),
            ).toString()
        }.getOrElse { it.message ?: it.javaClass.simpleName }
        handler.post {
            if (!stopping) {
                shutdown(if (error.isEmpty()) ServerState.STOPPED else ServerState.ERROR, error)
            }
        }
    }

    private fun publish(newState: ServerState, message: String = "") {
        if (stopping && newState == ServerState.RUNNING) return
        state = newState
        detail = message
        val event = Message.obtain(null, Protocol.STATE)
        event.data = bundleOf(
            Protocol.KEY_STATE to newState.name,
            Protocol.KEY_TEXT to message,
            Protocol.KEY_PROJECT_ID to config?.getString(Protocol.KEY_PROJECT_ID),
            Protocol.KEY_HOST to config?.getString(Protocol.KEY_HOST),
            Protocol.KEY_PORT to (config?.getInt(Protocol.KEY_PORT) ?: 0),
        )
        runCatching { client?.send(event) }
    }

    private fun shutdown(finalState: ServerState, message: String) {
        if (stopping) return
        sink.flush()
        publish(finalState, message)
        stopping = true
        // Python gets a moment to close the socket; the process is killed regardless.
        if (finalState == ServerState.STOPPED && config != null) {
            thread(name = "django-stop") {
                runCatching { PythonRuntime.get(this).getModule("kaze.server").callAttr("stop") }
            }
        }
        handler.postDelayed({
            sink.flush()
            wakeLock?.takeIf { it.isHeld }?.release()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            Process.killProcess(Process.myPid())
        }, KILL_DELAY_MS)
    }

    private fun goForeground(extras: Bundle) {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    extras.getString(Protocol.KEY_CHANNEL),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_server)
            .setContentTitle(extras.getString(Protocol.KEY_TITLE))
            .setContentText("${extras.getString(Protocol.KEY_HOST)}:${extras.getInt(Protocol.KEY_PORT)}")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, extras.getString(Protocol.KEY_STOP_LABEL), stop)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private companion object {
        const val ACTION_STOP = "com.kaze.django.STOP_SERVER"
        const val CHANNEL_ID = "server"
        const val NOTIFICATION_ID = 1
        const val KILL_DELAY_MS = 500L
        const val WAKE_LOCK_MS = 6 * 60 * 60 * 1000L
    }
}
