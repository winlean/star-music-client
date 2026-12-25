@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.zxhhyj.music.platform

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.experimental.ExperimentalNativeApi
import platform.posix.memcpy

/**
 * Kotlin → ArkTS 的本地媒体通道（请求/应答）。
 *
 * 系统 Picker 与文件 URI 授权只对 ArkTS 开放，Compose 侧无法直接调用：
 * 1. ArkTS 在页面出现时用 [attachLocalMediaPicker] 注册可原生调用的入口；
 * 2. Kotlin 发一个 JSON 请求（[LocalMediaRequest]），等待异步应答；
 * 3. ArkTS 处理完调用 [deliverLocalMediaPickResult] 把 JSON 应答交回。
 *
 * 往返都在 ArkUI 的 JS 线程上执行，因此待处理请求表不需要额外加锁。
 * Request/response channel to ArkTS, which owns the system picker and URI grants. ArkTS registers a
 * native-callable entry point once the page appears; Kotlin sends JSON requests and awaits the reply.
 */
internal object OhosMediaBridge {
    private val pending = mutableMapOf<Int, CompletableDeferred<String>>()
    private var nextRequestId = 0
    private var invoker: CPointer<CFunction<(Int, CPointer<ByteVar>?) -> Unit>>? = null
    private var attachedSignal = CompletableDeferred<Unit>()

    fun attach(pointer: COpaquePointer?) {
        invoker = pointer?.reinterpret()
        if (pointer != null) {
            attachedSignal.complete(Unit)
        } else if (attachedSignal.isCompleted) {
            attachedSignal = CompletableDeferred()
        }
    }

    suspend fun awaitAttached(timeoutMs: Long): Boolean {
        if (invoker != null) return true
        return withTimeoutOrNull(timeoutMs) {
            attachedSignal.await()
            true
        } ?: false
    }

    fun complete(requestId: Int, payload: String) {
        pending.remove(requestId)?.complete(payload)
    }

    /** 返回 null 表示当前进程里没有注册 ArkTS 侧通道。 */
    suspend fun call(request: String): String? = withContext(Dispatchers.Main) {
        val submit = invoker ?: return@withContext null
        val requestId = nextRequestId++
        val reply = CompletableDeferred<String>()
        pending[requestId] = reply
        try {
            // C 侧只接受 NUL 结尾的 const char*，Kotlin String 不能直接作为 C 参数传递。
            // 先补上结尾的 0，再整块拷进 C 数组，避免依赖指针下标运算符。
            // The C side needs a NUL-terminated const char*, so append the terminator and copy
            // the whole block in one go instead of relying on pointer subscript operators.
            val payload = request.encodeToByteArray()
            val terminated = ByteArray(payload.size + 1).also { payload.copyInto(it) }
            memScoped {
                val buffer = allocArray<ByteVar>(terminated.size)
                terminated.usePinned { pinned ->
                    memcpy(buffer, pinned.addressOf(0), terminated.size.convert())
                }
                submit(requestId, buffer)
            }
            reply.await()
        } finally {
            pending.remove(requestId)
        }
    }
}

/** ArkTS 注册入口：参数是 C++ 侧提供的 `void(int requestId, const char* request)` 函数指针。 */
fun attachLocalMediaPicker(invoker: COpaquePointer?) {
    OhosMediaBridge.attach(invoker)
}

/** ArkTS 汇报应答：请求号与 JSON 载荷。 */
fun deliverLocalMediaPickResult(requestId: Int, payload: String) {
    OhosMediaBridge.complete(requestId, payload)
}

/** 等待 ArkTS 本地媒体桥注册就绪（用于冷启动时消费外部 viewData URI）。 */
suspend fun awaitOhosMediaBridgeReady(timeoutMs: Long = 10_000L): Boolean =
    OhosMediaBridge.awaitAttached(timeoutMs)
