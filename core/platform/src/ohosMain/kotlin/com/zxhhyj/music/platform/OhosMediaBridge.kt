@file:OptIn(ExperimentalForeignApi::class)

package com.zxhhyj.music.platform

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.invoke
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The N-API invoker consumes exactly size bytes synchronously, without a trailing NUL. */
internal inline fun String.withBridgeBytes(send: (CPointer<ByteVar>, Int) -> Int): Boolean {
    val bytes = encodeToByteArray()
    return bytes.isNotEmpty() && bytes.usePinned { send(it.addressOf(0), bytes.size) != 0 }
}

internal class OhosRequestBridge {
    private val requests = BridgeRequests()
    private var invoker: CPointer<CFunction<(Int, CPointer<ByteVar>?, Int) -> Int>>? = null
    private var attached = CompletableDeferred<Unit>()

    fun attach(pointer: COpaquePointer?) {
        invoker = pointer?.reinterpret()
        if (pointer == null && attached.isCompleted) attached = CompletableDeferred()
        requests.disconnect()
        if (pointer != null) attached.complete(Unit)
    }

    suspend fun awaitAttached(timeoutMs: Long): Boolean = withContext(Dispatchers.Main.immediate) {
        if (invoker == null) withTimeoutOrNull(timeoutMs) { attached.await() }
        invoker != null
    }

    fun complete(requestId: Int, payload: String) = requests.complete(requestId, payload)

    suspend fun call(
        request: String,
        timeoutMs: Long = 60_000L,
        capture: ((String) -> Unit)? = null,
    ): String? = withContext(Dispatchers.Main.immediate) {
        val submit = invoker ?: return@withContext null
        requests.call(timeoutMs, capture) { id ->
            request.withBridgeBytes { bytes, size -> submit(id, bytes, size) }
        }
    }
}

internal val OhosMediaBridge = OhosRequestBridge()

fun attachLocalMediaPicker(invoker: COpaquePointer?) = OhosMediaBridge.attach(invoker)

fun deliverLocalMediaPickResult(requestId: Int, payload: String) = OhosMediaBridge.complete(requestId, payload)

suspend fun awaitOhosMediaBridgeReady(timeoutMs: Long = 10_000L): Boolean =
    OhosMediaBridge.awaitAttached(timeoutMs)
