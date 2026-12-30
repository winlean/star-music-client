@file:OptIn(ExperimentalForeignApi::class)

package com.zxhhyj.music.platform

import com.zxhhyj.sae.platform.audio.SystemSpatialization
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CFunction
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.invoke
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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
    @Volatile
    var spatialization: SystemSpatialization? = null
        private set

    fun updateSpatialization(supported: Boolean?, enabled: Boolean?) {
        spatialization = if (supported == null && enabled == null) null else SystemSpatialization(supported, enabled)
    }

    private val json = Json { encodeDefaults = false }
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private const val MAX_PENDING_COMMANDS = 16
    private val pendingCommands = ArrayDeque<String>()
    private val playback = PlaybackBridgeState()
    private var pendingExternalUri: String? = null

    private var invoker: CPointer<CFunction<(CPointer<ByteVar>?, Int) -> Int>>? = null
    private var progressInvoker: CPointer<CFunction<(Long, Int, Double) -> Int>>? = null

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

    fun attach(pointer: COpaquePointer?, progress: COpaquePointer?) {
        invoker = pointer?.reinterpret()
        progressInvoker = progress?.reinterpret()
        playback.resetReceiver()
        if (pointer == null) {
            spatialization = null
            return
        }
        while (pendingCommands.isNotEmpty()) dispatchPayload(pendingCommands.removeFirst())
        playback.latest?.let(::publishPlayback)
    }

    internal fun send(command: OhosSystemCommand) {
        val payload = json.encodeToString(command)
        mainScope.launch {
            if (invoker == null) {
                if (pendingCommands.size >= MAX_PENDING_COMMANDS) pendingCommands.removeFirst()
                pendingCommands.addLast(payload)
            } else {
                dispatchPayload(payload)
            }
        }
    }

    private fun dispatchPayload(payload: String): Boolean {
        val submit = invoker ?: return false
        return payload.withBridgeBytes { bytes, size -> submit(bytes, size) }
    }

    private fun publishPlayback(update: BridgePlayback) {
        playback.publish(update, ::sendSnapshot) { state ->
            val submit = progressInvoker ?: return@publish false
            submit(state.positionMs, if (state.playing) 1 else 0, state.speed.toDouble()) != 0
        }
    }

    private fun sendSnapshot(state: BridgePlayback): Boolean {
        if (invoker == null) return false
        val track = state.track
        val command = OhosSystemCommand(
            op = "updatePlayback",
            hasSong = track != null,
            assetId = track?.assetId,
            title = track?.title,
            artist = track?.artist,
            album = track?.album,
            coverUrl = track?.coverUrl,
            durationMs = track?.durationMs,
            positionMs = state.positionMs,
            playing = state.playing,
            speed = state.speed,
        )
        return dispatchPayload(json.encodeToString(command))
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
        val track = if (hasSong) BridgeTrack(assetId, title, artist, album, coverUrl, durationMs.coerceAtLeast(0L)) else null
        val state = BridgePlayback(
            track, positionMs.coerceAtLeast(0L), playing,
            speed.takeIf { it.isFinite() && it > 0f } ?: 1.0f,
        )
        mainScope.launch { publishPlayback(state) }
    }

    fun dispatchMediaCommand(action: String, positionMs: Long) {
        mainScope.launch {
            mediaCommandHandler?.invoke(action, positionMs)
        }
    }
}

fun attachSystemBridge(invoker: COpaquePointer?, progress: COpaquePointer?) {
    OhosSystemBridge.attach(invoker, progress)
}

/** ArkTS 投递 AVSession 播控命令。 */
fun deliverMediaSessionCommand(action: String, positionMs: Long) {
    OhosSystemBridge.dispatchMediaCommand(action, positionMs)
}

/** ArkTS 投递外部打开音频文件（viewData）的 URI。 */
fun deliverOpenExternalUri(uri: String) {
    OhosSystemBridge.dispatchOpenExternalUri(uri)
}
