package com.zxhhyj.music.domain.library

import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.platform.DownloadTargetFactory
import com.zxhhyj.music.platform.DownloadIntegrityException
import com.zxhhyj.music.platform.InsufficientSpaceException
import com.zxhhyj.music.platform.MAX_FILE_NAME_BYTES
import com.zxhhyj.music.platform.createDownloadTargetFactory
import com.zxhhyj.music.platform.truncateUtf8Bytes
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.util.StableHash
import com.zxhhyj.starmusic.cloud.CloudHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException

/** 显式下载的稳定错误分类；UI 据此给文案，不解析 message。 */
enum class DownloadErrorCode {
    UNSUPPORTED,
    INSUFFICIENT_SPACE,
    DENIED,
    NOT_FOUND,
    RATE_LIMITED,
    NETWORK,
    HTTP,
    INVALID_RESPONSE,
}

/** 一次显式下载的结果。 / Outcome of one explicit download. */
sealed interface TrackDownloadResult {
    data class Saved(val location: String) : TrackDownloadResult
    data class Failed(val code: DownloadErrorCode, val message: String? = null) : TrackDownloadResult

    /** 平台没有可写入的用户目录（浏览器、当前鸿蒙实现）。 */
    data object Unsupported : TrackDownloadResult
}

/**
 * 下载文件名规则：最终文件名包含来源与曲目标识的稳定哈希，避免同名歌曲互相覆盖，
 * 扩展名由媒体 MIME 推导（真实音频格式），不再固定 `.mp3`。
 */
object DownloadFileNames {

    fun extensionForMime(mimeType: String?): String {
        val normalized = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when (normalized) {
            "audio/mpeg", "audio/mp3", "audio/mpeg3" -> "mp3"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/aac", "audio/aacp" -> "aac"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/webm" -> "webm"
            "audio/aiff", "audio/x-aiff" -> "aiff"
            "audio/wma", "audio/x-ms-wma" -> "wma"
            "audio/amr" -> "amr"
            "audio/ape", "audio/x-ape" -> "ape"
            "audio/wavpack", "audio/x-wavpack" -> "wv"
            else -> {
                val subtype = normalized.substringAfter('/', "")
                    .filter { it in 'a'..'z' || it in '0'..'9' }
                if (normalized.startsWith("audio/") && subtype.isNotEmpty()) subtype else "audio"
            }
        }
    }

    fun uniqueFileName(displayName: String, sourceId: String, trackId: String, mimeType: String?): String {
        val identity = StableHash.sha256Hex("$sourceId\u0000$trackId")
        val suffix = "-$identity.${extensionForMime(mimeType)}"
        val sanitized = sanitize(displayName.ifBlank { trackId })
        val base = truncateUtf8Bytes(
            if (sanitized.isEmpty()) "audio" else sanitized,
            MAX_FILE_NAME_BYTES - suffix.encodeToByteArray().size,
        ).ifEmpty { "audio" }
        return "$base$suffix"
    }

    fun sanitize(value: String): String =
        value.replace(Regex("[^A-Za-z0-9._\\-\\u4e00-\\u9fa5]"), "_").trim('.')

}

/**
 * 显式下载：走下载授权 → 平台临时文件 → 完整性校验 → 原子提交到最终位置。
 *
 * 失败与取消只清理临时文件，不触碰已存在的同名历史文件；成功前不占用最终路径。
 */
class CloudTrackDownloader(
    private val transport: MediaHttpTransport,
    private val targetFactory: DownloadTargetFactory? = createDownloadTargetFactory(),
    /** 取下载授权地址；测试可注入，生产默认走 SDK。 */
    private val downloadUrl: suspend (String) -> String = { trackId -> StarMusicCloudApi.download(trackId) },
) {

    suspend fun download(
        trackId: String,
        sourceId: String,
        displayName: String,
        mimeType: String?,
        expectedBytes: Long,
        onProgress: (Float?) -> Unit = {},
    ): TrackDownloadResult {
        val factory = targetFactory ?: return TrackDownloadResult.Unsupported
        val url = try {
            downloadUrl(trackId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: CloudHttpException) {
            return TrackDownloadResult.Failed(mapStatus(error.status), error.message)
        } catch (error: IllegalArgumentException) {
            // SDK 对取流地址做了本站校验；非法地址按「响应不可信」处理。
            return TrackDownloadResult.Failed(DownloadErrorCode.INVALID_RESPONSE, error.message)
        } catch (error: Exception) {
            return TrackDownloadResult.Failed(DownloadErrorCode.NETWORK, error.message)
        }

        val fileName = DownloadFileNames.uniqueFileName(displayName, sourceId, trackId, mimeType)
        val target = try {
            factory.open(fileName, expectedBytes)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: InsufficientSpaceException) {
            return TrackDownloadResult.Failed(DownloadErrorCode.INSUFFICIENT_SPACE, error.message)
        } catch (error: Exception) {
            return TrackDownloadResult.Failed(DownloadErrorCode.NETWORK, error.message)
        } ?: return TrackDownloadResult.Unsupported

        return try {
            val response = transport.execute(
                MediaHttpRequest("GET", url, readTimeoutMs = 60_000L),
                target.sink,
                onProgress,
            )
            when {
                response.status !in 200..299 && response.status != 206 -> {
                    discard(target)
                    TrackDownloadResult.Failed(mapStatus(response.status), "HTTP ${response.status}")
                }

                else -> {
                    val problem = integrityProblem(response, expectedBytes)
                    if (problem != null) {
                        discard(target)
                        TrackDownloadResult.Failed(DownloadErrorCode.INVALID_RESPONSE, problem)
                    } else {
                        try {
                            target.finish(true)
                            TrackDownloadResult.Saved(target.location)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            discard(target)
                            TrackDownloadResult.Failed(DownloadErrorCode.INVALID_RESPONSE, error.message)
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            discard(target)
            throw cancelled
        } catch (error: IOException) {
            discard(target)
            TrackDownloadResult.Failed(DownloadErrorCode.NETWORK, error.message)
        } catch (error: Exception) {
            discard(target)
            TrackDownloadResult.Failed(DownloadErrorCode.HTTP, error.message)
        }
    }

    private fun integrityProblem(response: MediaHttpResponseInfo, expectedBytes: Long): String? {
        if (response.bytesReceived <= 0L) return "empty response"
        response.contentLength?.let { length ->
            if (length != response.bytesReceived) {
                return "incomplete response: content-length $length, received ${response.bytesReceived}"
            }
        }
        if (expectedBytes > 0L && response.bytesReceived != expectedBytes) {
            return "size mismatch: expected $expectedBytes, received ${response.bytesReceived}"
        }
        return null
    }

    private suspend fun discard(target: com.zxhhyj.music.platform.DownloadTarget) {
        try {
            target.finish(false)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Best-effort cleanup of failed download target.
        }
    }

    private fun mapStatus(status: Int): DownloadErrorCode = when (status) {
        401, 402, 403 -> DownloadErrorCode.DENIED
        404 -> DownloadErrorCode.NOT_FOUND
        429, 503 -> DownloadErrorCode.RATE_LIMITED
        else -> DownloadErrorCode.HTTP
    }
}
