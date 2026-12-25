@file:OptIn(ExperimentalForeignApi::class)

package com.zxhhyj.music.platform

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.invoke
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.posix.memcpy
import kotlin.concurrent.Volatile

@Serializable
internal data class OhosSystemCommand(
    val op: String,
    val text: String? = null,
    val enabled: Boolean? = null,
    val navigationLight: Boolean? = null,
    val hasSong: Boolean? = null,
    val assetId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val coverUrl: String? = null,
    val durationMs: Long? = null,
    val positionMs: Long? = null,
    val playing: Boolean? = null,
    val speed: Float? = null,
)

/**
 * Kotlin ↔ ArkTS 系统能力与 AVSession 播控通道。
 *
 * 与 [OhosMediaBridge] 同一套 NAPI 转发模式，但命令是单向的（不需要请求号/应答表）；
 * 所有发往 ArkTS 的调用都切到 [Dispatchers.Main.immediate]（ArkUI JS 线程）执行。
 * One-way system and AVSession channel to ArkTS, sharing the same NAPI pattern as [OhosMediaBridge].
 */
object OhosSystemBridge {
    private val json = Json { encodeDefaults = false }
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private const val MAX_PENDING_COMMANDS = 16
    private val pendingCommands = ArrayDeque<String>()
    private var pendingPlayback: String? = null
    private var pendingExternalUri: String? = null

    @Volatile
    private var invoker: kotlinx.cinterop.CPointer<CFunction<(kotlinx.cinterop.CPointer<ByteVar>?) -> Unit>>? = null

    /** 由 app 层运行时注册，接收系统播控中心 / 锁屏 / 耳机按键命令。 */
    @Volatile
    var mediaCommandHandler: ((action: String, positionMs: Long) -> Unit)? = null

    @Volatile
    private var externalUriHandler: ((uri: String) -> Unit)? = null

    fun bindExternalUriHandler(handler: (uri: String) -> Unit) {
        externalUriHandler = handler
        mainScope.launch {
            val uri = pendingExternalUri ?: return@launch
            pendingExternalUri = null
            handler(uri)
        }
    }

    fun dispatchOpenExternalUri(uri: String) {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return
        mainScope.launch {
            val handler = externalUriHandler
            if (handler == null) {
                pendingExternalUri = trimmed
            } else {
                handler(trimmed)
            }
        }
    }

    fun attach(pointer: COpaquePointer?) {
        val next = pointer?.reinterpret<CFunction<(kotlinx.cinterop.CPointer<ByteVar>?) -> Unit>>()
        invoker = next
        if (next != null) {
            mainScope.launch {
                while (pendingCommands.isNotEmpty()) {
                    dispatchPayload(next, pendingCommands.removeFirst())
                }
                val playback = pendingPlayback
                pendingPlayback = null
                if (playback != null) {
                    dispatchPayload(next, playback)
                }
            }
        }
    }

    internal fun send(command: OhosSystemCommand) {
        val payload = json.encodeToString(command)
        mainScope.launch {
            val submit = invoker
            if (submit == null) {
                if (command.op == "updatePlayback") {
                    pendingPlayback = payload
                } else {
                    if (pendingCommands.size >= MAX_PENDING_COMMANDS) pendingCommands.removeFirst()
                    pendingCommands.addLast(payload)
                }
                return@launch
            }
            dispatchPayload(submit, payload)
        }
    }

    private fun dispatchPayload(
        submit: kotlinx.cinterop.CPointer<CFunction<(kotlinx.cinterop.CPointer<ByteVar>?) -> Unit>>,
        payload: String,
    ) {
        val bytes = payload.encodeToByteArray()
        val terminated = ByteArray(bytes.size + 1).also { bytes.copyInto(it) }
        memScoped {
            val buffer = allocArray<ByteVar>(terminated.size)
            terminated.usePinned { pinned ->
                memcpy(buffer, pinned.addressOf(0), terminated.size.convert())
            }
            submit(buffer)
        }
    }

    fun updatePlayback(
        hasSong: Boolean,
        assetId: String? = null,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        coverUrl: String? = null,
        durationMs: Long = 0L,
        positionMs: Long = 0L,
        playing: Boolean = false,
        speed: Float = 1.0f,
    ) {
        send(
            OhosSystemCommand(
                op = "updatePlayback",
                hasSong = hasSong,
                assetId = assetId,
                title = title,
                artist = artist,
                album = album,
                coverUrl = coverUrl,
                durationMs = durationMs.coerceAtLeast(0L),
                positionMs = positionMs.coerceAtLeast(0L),
                playing = playing,
                speed = speed.takeIf { it.isFinite() && it > 0f } ?: 1.0f,
            ),
        )
    }

    fun dispatchMediaCommand(action: String, positionMs: Long) {
        mainScope.launch {
            mediaCommandHandler?.invoke(action, positionMs)
        }
    }
}

/** ArkTS 注册系统桥入口：参数是 C++ 提供的 `void(const char* commandJson)` 函数指针。 */
fun attachSystemBridge(invoker: COpaquePointer?) {
    OhosSystemBridge.attach(invoker)
}

/** ArkTS 投递 AVSession 播控命令。 */
fun deliverMediaSessionCommand(action: String, positionMs: Long) {
    OhosSystemBridge.dispatchMediaCommand(action, positionMs)
}

/** ArkTS 投递外部打开音频文件（viewData）的 URI。 */
fun deliverOpenExternalUri(uri: String) {
    OhosSystemBridge.dispatchOpenExternalUri(uri)
}
