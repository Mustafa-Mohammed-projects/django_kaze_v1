package com.kaze.django.engine

import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import androidx.core.os.bundleOf
import java.util.concurrent.LinkedBlockingQueue

/**
 * The object Python talks to. Output is batched so that a chatty command cannot
 * flood the Binder transaction buffer.
 */
class PythonSink(private val onReadyCallback: () -> Unit = {}) {
    private class Chunk(val isError: Boolean, val text: StringBuilder)

    private val handler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val pending = ArrayDeque<Chunk>()
    private var pendingSize = 0
    private val backlog = ArrayDeque<Chunk>()
    private var backlogSize = 0
    private var client: Messenger? = null
    private var scheduled = false
    private val input = LinkedBlockingQueue<String>()

    /** Called from Python. */
    fun write(isError: Boolean, text: String) {
        synchronized(lock) {
            text.chunked(CHUNK).forEach { part ->
                val last = pending.lastOrNull()
                if (last != null && last.isError == isError && last.text.length + part.length <= CHUNK) {
                    last.text.append(part)
                } else {
                    pending.addLast(Chunk(isError, StringBuilder(part)))
                }
                pendingSize += part.length
            }
            // A runaway loop must not exhaust memory: the oldest output is dropped.
            while (pendingSize > PENDING_LIMIT && pending.size > 1) pendingSize -= pending.removeFirst().text.length
            schedule()
        }
    }

    /** Called from Python; blocks the Python thread until the user sends a line. */
    fun readLine(): String? = input.take()

    /** Called from Python once the server socket is listening. */
    fun onReady() = onReadyCallback()

    fun offerInput(line: String) {
        input.offer(line)
    }

    /** Attaches the UI and replays recent output (used when the app is reopened). */
    fun attach(target: Messenger) {
        synchronized(lock) {
            client = target
            val replay = backlog.toList()
            backlog.clear()
            backlogSize = 0
            replay.asReversed().forEach {
                pending.addFirst(it)
                pendingSize += it.text.length
            }
            schedule()
        }
    }

    private fun schedule() {
        if (!scheduled) {
            scheduled = true
            handler.postDelayed(::flush, FLUSH_MS)
        }
    }

    fun flush() {
        synchronized(lock) {
            scheduled = false
            while (pending.isNotEmpty()) {
                val batch = ArrayList<Chunk>()
                var size = 0
                while (pending.isNotEmpty() && size < CHUNK) {
                    val next = pending.removeFirst()
                    pendingSize -= next.text.length
                    size += next.text.length
                    batch.add(next)
                }
                send(batch)
                batch.forEach {
                    backlog.addLast(it)
                    backlogSize += it.text.length
                }
                while (backlogSize > BACKLOG && backlog.size > 1) backlogSize -= backlog.removeFirst().text.length
            }
        }
    }

    private fun send(batch: List<Chunk>) {
        val target = client ?: return
        val message = Message.obtain(null, Protocol.OUTPUT)
        message.data = bundleOf(
            Protocol.KEY_TEXTS to batch.map { it.text.toString() }.toTypedArray(),
            Protocol.KEY_ERRORS to batch.map { it.isError }.toBooleanArray(),
        )
        runCatching { target.send(message) }.onFailure { client = null }
    }

    private companion object {
        const val CHUNK = 16_000
        const val BACKLOG = 64_000
        const val PENDING_LIMIT = 512_000
        const val FLUSH_MS = 60L
    }
}
