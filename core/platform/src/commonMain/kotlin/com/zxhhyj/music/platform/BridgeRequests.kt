package com.zxhhyj.music.platform

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Confined to the bridge thread. Request ids survive reattachment so stale replies are ignored. */
internal class BridgeRequests {
    private class Pending(val capture: ((String) -> Unit)?) {
        val result = CompletableDeferred<String?>()
    }

    private val pending = mutableMapOf<Int, Pending>()
    private var nextId = 0

    suspend fun call(
        timeoutMs: Long,
        capture: ((String) -> Unit)? = null,
        submit: (Int) -> Boolean,
    ): String? {
        val id = nextId++
        val request = Pending(capture)
        pending[id] = request
        try {
            if (!submit(id)) return null
            return withTimeoutOrNull(timeoutMs) { request.result.await() }
        } finally {
            pending.remove(id)
        }
    }

    fun complete(id: Int, payload: String) {
        val request = pending.remove(id) ?: return
        try {
            // Borrowed resources must be retained before returning to the caller.
            request.capture?.invoke(payload)
            request.result.complete(payload)
        } catch (error: Exception) {
            request.result.completeExceptionally(error)
        }
    }

    fun disconnect() {
        val waiting = pending.values.toList()
        pending.clear()
        waiting.forEach { it.result.complete(null) }
    }
}
