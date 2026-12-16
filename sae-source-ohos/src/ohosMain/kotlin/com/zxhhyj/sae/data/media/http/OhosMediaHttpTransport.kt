@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.zxhhyj.sae.data.media.http

import cnames.structs.Http_Headers
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.NativePtr
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.cValue
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.nativeHeap
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.rawValue
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.set
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException
import kotlinx.io.Sink
import platform.ohos.nethttp.Http_EventsHandler
import platform.ohos.nethttp.Http_OnDataReceiveCallback
import platform.ohos.nethttp.Http_OnVoidCallback
import platform.ohos.nethttp.Http_Request as HttpRequestType
import platform.ohos.nethttp.Http_RequestOptions as HttpRequestOptionsType
import platform.ohos.nethttp.Http_Response as HttpResponseType
import platform.ohos.nethttp.Http_ResponseCallback
import platform.ohos.nethttp.OH_Http_CreateHeaders
import platform.ohos.nethttp.OH_Http_CreateRequest
import platform.ohos.nethttp.OH_Http_Destroy
import platform.ohos.nethttp.OH_Http_DestroyHeaders
import platform.ohos.nethttp.OH_Http_Request as OHHttpRequest
import platform.ohos.nethttp.OH_Http_SetHeaderValue
import platform.posix.memset
import platform.posix.pthread_mutex_init
import platform.posix.pthread_mutex_lock
import platform.posix.pthread_mutex_t
import platform.posix.pthread_mutex_unlock
import kotlin.experimental.ExperimentalNativeApi

/** The native callbacks have no request context, so every consumer shares one request lane. */
object OhosMediaHttpTransport : MediaHttpTransport {
    private val requestMutex = Mutex()

    override suspend fun execute(
        request: MediaHttpRequest,
        responseSink: Sink,
        onProgress: (Float?) -> Unit,
    ): MediaHttpResponseInfo = requestMutex.withLock {
        // Network Kit's stable C API cannot send arbitrary request bodies; PROPFIND uses Depth alone.
        if (request.body != null && request.method != "PROPFIND") {
            throw UnsupportedOperationException("HarmonyOS native HTTP request bodies are not supported")
        }
        var session: OhosHttpSession? = null
        val response = try {
            suspendCancellableCoroutine<MediaHttpResponseInfo> { continuation ->
                val current = OhosHttpSession(request, responseSink, continuation)
                session = current
                withCallbackLock { activeSession = current }
                continuation.invokeOnCancellation { current.cancel() }
                current.start()
            }
        } finally {
            withContext(NonCancellable) { session?.awaitCleanup() }
            withCallbackLock { activeSession = null }
        }
        onProgress(1f)
        response
    }
}

private val callbackLock = nativeHeap.alloc<pthread_mutex_t>().ptr.also {
    check(pthread_mutex_init(it, null) == 0)
}

private inline fun <T> withCallbackLock(block: () -> T): T {
    pthread_mutex_lock(callbackLock)
    try {
        return block()
    } finally {
        pthread_mutex_unlock(callbackLock)
    }
}

private var activeSession: OhosHttpSession? = null

private class OhosHttpSession(
    private val outgoing: MediaHttpRequest,
    private val sink: Sink,
    private val continuation: CancellableContinuation<MediaHttpResponseInfo>,
) {
    private val allocations = mutableListOf<NativePtr>()
    private var request: CPointer<HttpRequestType>? = null
    private var headers: CPointer<Http_Headers>? = null
    private var status: Int? = null
    private var bytesReceived = 0L
    private var dataEnded = false
    private var starting = false
    private var finished = false
    private var completing = false
    private var result: Result<MediaHttpResponseInfo>? = null
    private val cleanupDone = CompletableDeferred<Unit>()

    suspend fun awaitCleanup() = cleanupDone.await()

    fun start() {
        if (!withCallbackLock {
                if (finished) false else {
                    starting = true
                    true
                }
            }) return
        try {
            val headerHandle = OH_Http_CreateHeaders() ?: error("OH_Http_CreateHeaders returned null")
            headers = headerHandle
            outgoing.headers.forEach { (name, value) ->
                val code = OH_Http_SetHeaderValue(headerHandle, name, value)
                if (code != 0u) error("OH_Http_SetHeaderValue failed: $code")
            }
            val requestHandle = OH_Http_CreateRequest(outgoing.url) ?: error("OH_Http_CreateRequest returned null")
            request = requestHandle
            val options = nativeHeap.alloc<HttpRequestOptionsType>()
            allocations += options.ptr.rawValue
            memset(options.ptr, 0, sizeOf<HttpRequestOptionsType>().toULong())
            options.method = nativeString(outgoing.method)
            options.headers = headerHandle
            options.readTimeout = (outgoing.readTimeoutMs ?: 30_000L).toUInt()
            options.connectTimeout = 15_000u
            requestHandle.pointed.options = options.ptr

            if (withCallbackLock { finished }) return
            val handler = cValue<Http_EventsHandler> {
                onDataReceive = onDataReceiveCallback
                onUploadProgress = null
                onDownloadProgress = null
                onHeadersReceive = null
                onDataEnd = onDataEndCallback
                onCanceled = onCanceledCallback
            }
            val code = OHHttpRequest(requestHandle, onResponseCallback, handler)
            if (code != 0) error("OH_Http_Request failed: $code")
        } catch (error: Throwable) {
            finish(Result.failure(error))
        } finally {
            val complete = withCallbackLock {
                starting = false
                reserveCompletion()
            }
            if (complete) complete()
        }
    }

    fun onData(data: CPointer<ByteVar>?, length: ULong) {
        val complete = withCallbackLock {
            if (!finished && data != null && length > 0uL) {
                try {
                    if (length > Int.MAX_VALUE.toULong()) throw IOException("HTTP chunk is too large")
                    sink.write(data.readBytes(length.toInt()))
                    bytesReceived += length.toLong()
                } catch (error: Throwable) {
                    finishLocked(Result.failure(error))
                }
            }
            reserveCompletion()
        }
        if (complete) complete()
    }

    fun onResponse(code: Int, errorCode: UInt) {
        val complete = withCallbackLock {
            if (!finished) {
                status = code
                if (errorCode != 0u) {
                    finishLocked(Result.failure(IOException("Network error: $errorCode")))
                } else if (dataEnded) {
                    finishLocked(Result.success(MediaHttpResponseInfo(code, bytesReceived)))
                }
            }
            reserveCompletion()
        }
        if (complete) complete()
    }

    fun onEnd() {
        val complete = withCallbackLock {
            if (!finished) {
                dataEnded = true
                status?.let { finishLocked(Result.success(MediaHttpResponseInfo(it, bytesReceived))) }
            }
            reserveCompletion()
        }
        if (complete) complete()
    }

    fun onCanceled() = finish(Result.failure(IOException("HTTP request canceled")))

    fun cancel() = finish(null)

    private fun finish(value: Result<MediaHttpResponseInfo>?) {
        val complete = withCallbackLock {
            finishLocked(value)
            reserveCompletion()
        }
        if (complete) complete()
    }

    private fun finishLocked(value: Result<MediaHttpResponseInfo>?) {
        if (finished) return
        finished = true
        result = value
    }

    private fun reserveCompletion(): Boolean {
        if (!finished || starting || completing) return false
        completing = true
        return true
    }

    private fun complete() {
        val outcome = try {
            // Destroy may call onCanceled synchronously; finished is set and no lock is held.
            request?.let { handle ->
                memScoped {
                    val pointer = alloc<CPointerVar<HttpRequestType>>()
                    pointer.value = handle
                    OH_Http_Destroy(pointer.ptr)
                }
            }
            headers?.let { handle ->
                memScoped {
                    val pointer = alloc<CPointerVar<Http_Headers>>()
                    pointer.value = handle
                    OH_Http_DestroyHeaders(pointer.ptr)
                }
            }
            allocations.forEach { nativeHeap.free(it) }
            result
        } catch (error: Throwable) {
            Result.failure(error)
        } finally {
            cleanupDone.complete(Unit)
        }
        if (continuation.isActive) outcome?.let { continuation.resumeWith(it) }
    }

    private fun nativeString(value: String): CPointer<ByteVar> {
        val bytes = value.encodeToByteArray()
        val pointer = nativeHeap.allocArray<ByteVar>(bytes.size + 1)
        bytes.forEachIndexed { index, byte -> pointer[index] = byte }
        pointer[bytes.size] = 0
        allocations += pointer.rawValue
        return pointer
    }
}

private val onDataReceiveCallback: Http_OnDataReceiveCallback = staticCFunction { data: CPointer<ByteVar>?, length: ULong ->
    withCallbackLock { activeSession }?.onData(data, length)
    Unit
}

private val onResponseCallback: Http_ResponseCallback = staticCFunction { response: CPointer<HttpResponseType>?, errorCode: UInt ->
    withCallbackLock { activeSession }?.onResponse(response?.pointed?.responseCode ?: 0, errorCode)
    Unit
}

private val onDataEndCallback: Http_OnVoidCallback = staticCFunction<Unit> {
    withCallbackLock { activeSession }?.onEnd()
    Unit
}

private val onCanceledCallback: Http_OnVoidCallback = staticCFunction<Unit> {
    withCallbackLock { activeSession }?.onCanceled()
    Unit
}
