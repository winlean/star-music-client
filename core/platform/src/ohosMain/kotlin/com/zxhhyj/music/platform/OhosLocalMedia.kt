@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.music.platform

import com.zxhhyj.sae.domain.playback.PlaybackFormats
import com.zxhhyj.sae.platform.LocalUriAccess
import com.zxhhyj.sae.platform.LocalUriEntry
import com.zxhhyj.sae.platform.LocalUriExpansion
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.posix.close
import platform.posix.dup

/**
 * 本地媒体在鸿蒙侧的落地：把 [LocalUriAccess] 与选择器都转成 ArkTS 请求。
 * 每次调用都是一次 napi 往返；ArkTS 侧负责系统 Picker、URI 授权和把 URI 打开成可读路径。
 * HarmonyOS implementation of [LocalUriAccess] plus the picker, both delegating to ArkTS over napi:
 * ArkTS owns the system picker, the URI grants, and opening a URI into a readable path.
 */
internal object OhosLocalMedia : LocalUriAccess {
    private const val PICK_TIMEOUT_MS = 15 * 60_000L
    private const val OP_PERSIST = "persist"
    private const val OP_ACTIVATE = "activate"
    private const val OP_EXPAND = "expand"
    private const val OP_FD = "fd"
    private const val OP_FD_BATCH = "fdBatch"

    private const val STATUS_OK = "ok"
    private const val STATUS_SELECTED = "selected"
    private const val STATUS_CANCELLED = "cancelled"

    private const val KIND_FILES = 0
    private const val KIND_DIRECTORY = 1

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    /** 选择器的三种结局；null 表示当前进程没有 ArkTS 通道。 */
    suspend fun pick(kind: MediaFilePickerKind): BridgeReply? =
        request(
            json.encodeToString(
                PickRequest.serializer(),
                PickRequest(kind = kind.toNativeKind(), suffixes = PlaybackFormats.supportedSuffixes),
            ),
            timeoutMs = PICK_TIMEOUT_MS,
        )

    /** 云盘上传专用：单选音频文件且不持久化到本地曲库根。 */
    suspend fun pickSingleAudioForUpload(suffixes: List<String>): BridgeReply? =
        request(
            json.encodeToString(
                PickRequest.serializer(),
                PickRequest(
                    kind = KIND_FILES,
                    suffixes = suffixes,
                    maxSelect = 1,
                ),
            ),
            timeoutMs = PICK_TIMEOUT_MS,
        )

    override suspend fun persist(uris: List<String>): Boolean =
        request(json.encodeToString(UrisRequest.serializer(), UrisRequest(op = OP_PERSIST, uris = uris)))
            ?.status == STATUS_OK

    override suspend fun activate(uris: List<String>): List<String> =
        request(json.encodeToString(UrisRequest.serializer(), UrisRequest(op = OP_ACTIVATE, uris = uris)))
            ?.takeIf { it.status == STATUS_OK }
            ?.missing
            // A detached bridge or failed/malformed response is not a successful activation.
            ?: uris

    override suspend fun expand(uris: List<String>): LocalUriExpansion {
        val reply = request(
            json.encodeToString(
                UrisRequest.serializer(),
                UrisRequest(op = OP_EXPAND, uris = uris, suffixes = PlaybackFormats.supportedSuffixes),
            ),
            timeoutMs = 5 * 60_000L,
        )?.takeIf { it.status == STATUS_OK } ?: return LocalUriExpansion(failed = uris)
        return LocalUriExpansion(
            entries = reply.entries.map { LocalUriEntry(uri = it.uri, name = it.name, sizeBytes = it.size, modifiedAtMs = it.mtime) },
            failed = reply.failed,
        )
    }

    override suspend fun openPath(uri: String): String? =
        request(json.encodeToString(UriRequest.serializer(), UriRequest(op = OP_FD, uri = uri)))
            ?.takeIf { it.status == STATUS_OK }
            ?.path

    override suspend fun withOpenPaths(
        uris: List<String>,
        read: suspend (Int, List<String?>) -> Unit,
    ) = withScanFileBatches(
        uris = uris,
        open = { batch, retain ->
            val request = json.encodeToString(UrisRequest.serializer(), UrisRequest(OP_FD_BATCH, batch))
            OhosMediaBridge.call(request) { raw ->
                val reply = json.decodeFromString(BridgeReply.serializer(), raw)
                if (reply.status == STATUS_OK) retain(reply.fds)
            } != null
        },
        duplicate = { dup(it) },
        release = { close(it) },
        read = read,
    )

    private suspend fun request(payload: String, timeoutMs: Long = 60_000L): BridgeReply? =
        OhosMediaBridge.call(payload, timeoutMs)?.let { raw ->
            runCatching { json.decodeFromString(BridgeReply.serializer(), raw) }.getOrNull()
        }

    private fun MediaFilePickerKind.toNativeKind(): Int = when (this) {
        MediaFilePickerKind.Files -> KIND_FILES
        MediaFilePickerKind.Directory -> KIND_DIRECTORY
    }

    internal fun isSelected(reply: BridgeReply): Boolean = reply.status == STATUS_SELECTED
    internal fun isCancelled(reply: BridgeReply): Boolean = reply.status == STATUS_CANCELLED
}

@Serializable
internal data class PickRequest(
    val op: String = "pick",
    val kind: Int,
    val suffixes: List<String> = emptyList(),
    val maxSelect: Int? = null,
)

@Serializable
internal data class UriRequest(val op: String, val uri: String)

@Serializable
internal data class UrisRequest(
    val op: String,
    val uris: List<String>,
    val suffixes: List<String> = emptyList(),
)

@Serializable
internal data class BridgeEntry(
    val uri: String,
    val name: String = "",
    val size: Long = 0,
    val mtime: Long = 0,
)

@Serializable
internal data class BridgeReply(
    val status: String = "failed",
    val paths: List<String> = emptyList(),
    val fds: List<Int> = emptyList(),
    val entries: List<BridgeEntry> = emptyList(),
    val missing: List<String>? = null,
    val failed: List<String> = emptyList(),
    val path: String? = null,
    val message: String? = null,
    val code: String? = null,
)
