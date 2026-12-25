package com.zxhhyj.sae.data.media.provider.navidrome

import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** provider 从服务端拿到的一个目录子项；文件夹与歌曲共用同一结构。 / One server entry; folders and songs share this shape. */
internal data class NavidromeChild(
    val id: String,
    val title: String?,
    val isDirectory: Boolean,
    val artist: String? = null,
    val album: String? = null,
    val genre: String? = null,
    val track: Int? = null,
    val durationSeconds: Int? = null,
    val bitrateKbps: Int? = null,
    val sizeBytes: Long? = null,
    val contentType: String? = null,
    val suffix: String? = null,
    val coverArtId: String? = null,
)

/**
 * Navidrome（Subsonic 协议）的 REST 调用与响应解析。
 *
 * 只负责「发请求、判定 envelope、把 JSON 转成 [NavidromeChild]」；不接触 UI、索引与播放器。
 * Requests, envelope checks and JSON-to-[NavidromeChild] conversion only; it never touches UI,
 * the index or the player.
 */
internal class NavidromeApi(private val http: MediaHttpTransport) {

    /**
     * 调用一个端点并校验 envelope 的 status。
     *
     * [toleratedErrorCodes] 里的业务错误码按空结果处理：Navidrome 在媒体库为空时对
     * `getIndexes` 返回 code 70（"data not found"），这是「还没有歌」而不是同步失败。
     * Calls an endpoint and verifies the envelope. Business codes in [toleratedErrorCodes] become an
     * empty result: Navidrome answers code 70 for `getIndexes` on an empty library.
     */
    suspend fun call(
        config: NavidromeConfig,
        endpoint: String,
        params: List<Pair<String, String>> = emptyList(),
        toleratedErrorCodes: Set<Int> = emptySet(),
    ): ProviderResult<JsonObject> {
        val response = try {
            http.request(
                method = "GET",
                url = navidromeUrl(config, endpoint, params),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return failure(ProviderErrorCode.NETWORK, e.message.orEmpty(), e)
        }
        if (response.status !in 200..299) {
            return failure(navidromeHttpErrorCode(response.status), "$endpoint HTTP ${response.status}")
        }
        val envelope = parseNavidromeEnvelope(response.body)
            ?: return failure(ProviderErrorCode.UNKNOWN, "$endpoint returned a non-JSON body")
        if (envelope.jsonString("status") != "ok") {
            val errorCode = (envelope["error"] as? JsonObject)?.jsonInt("code") ?: 0
            if (errorCode in toleratedErrorCodes) {
                return ProviderResult.Success(JsonObject(emptyMap()))
            }
            return failureFromServerError(envelope)
        }
        return ProviderResult.Success(envelope)
    }

    /** 服务端在 HTTP 200 里用 `status=failed` + `error.code` 表达失败。 / Servers report failures as HTTP 200 with status=failed. */
    private fun failureFromServerError(envelope: JsonObject): ProviderResult.Failure {
        val error = envelope["error"] as? JsonObject
        val code = error?.jsonInt("code") ?: 0
        // 数据层只保留服务端原始 message 与错误码；展示文案由 UI 按 ProviderErrorCode 映射。
        val serverMessage = error?.jsonString("message").orEmpty().trim()
        return failure(
            navidromeErrorCode(code),
            if (serverMessage.isEmpty()) "code $code" else "$serverMessage (code $code)",
        )
    }

    private fun failure(
        code: ProviderErrorCode,
        message: String,
        cause: Throwable? = null,
    ): ProviderResult.Failure = ProviderResult.Failure(
        ProviderError(code = code, message = message, cause = cause)
    )
}

/** 服务端错误码 → 结构化错误。 / Server error code to structured error. */
internal fun navidromeErrorCode(errorCode: Int): ProviderErrorCode = when (errorCode) {
    10 -> ProviderErrorCode.INVALID_CONFIG
    20, 30 -> ProviderErrorCode.UNSUPPORTED
    40, 41, 42, 43, 44, 50 -> ProviderErrorCode.UNAUTHORIZED
    70 -> ProviderErrorCode.NOT_FOUND
    else -> ProviderErrorCode.UNKNOWN
}

/** HTTP 状态 → 结构化错误；401/403 是鉴权问题，其余按 IO 处理。 / HTTP status to structured error. */
internal fun navidromeHttpErrorCode(status: Int): ProviderErrorCode = when (status) {
    401, 403 -> ProviderErrorCode.UNAUTHORIZED
    404 -> ProviderErrorCode.NOT_FOUND
    429 -> ProviderErrorCode.RATE_LIMITED
    else -> ProviderErrorCode.IO
}

/** `search3` 的歌曲命中：`searchResult3.song[]`。 / Song hits of `search3`. */
internal fun navidromeSearchSongs(envelope: JsonObject): List<NavidromeChild> {
    val result = envelope["searchResult3"] as? JsonObject ?: return emptyList()
    val songs = result["song"] as? JsonArray ?: return emptyList()
    return songs.mapNotNull { song -> (song as? JsonObject)?.toChild(defaultDirectory = false) }
}

/**
 * `getLyricsBySongId` 的结构化歌词：优先选同步条目并转为标准 LRC，否则退回纯文本换行。
 * Structured lyrics: prefer a synced entry converted to standard LRC, otherwise fall back to plain lines.
 */
internal fun navidromeStructuredLyrics(envelope: JsonObject): String? {
    val list = envelope["lyricsList"] as? JsonObject ?: return null
    val structured = list["structuredLyrics"] as? JsonArray ?: return null
    val candidates = structured.mapNotNull { entry ->
        val obj = entry as? JsonObject ?: return@mapNotNull null
        val lineArray = obj["line"] as? JsonArray ?: return@mapNotNull null
        val lines = lineArray.mapNotNull { line ->
            val lineObj = line as? JsonObject ?: return@mapNotNull null
            val value = lineObj.jsonString("value") ?: return@mapNotNull null
            NavidromeLyricLine(startMs = lineObj.jsonLong("start"), value = value)
        }
        val nonBlank = lines.filter { it.value.isNotBlank() }
        if (nonBlank.isEmpty()) return@mapNotNull null
        NavidromeStructuredLyrics(
            synced = obj.jsonBoolean("synced") == true,
            offsetMs = obj.jsonLong("offset") ?: 0L,
            lines = nonBlank,
            hasTimedLines = nonBlank.any { it.startMs != null },
        )
    }
    val chosen = candidates.firstOrNull { it.synced && it.hasTimedLines }
        ?: candidates.firstOrNull { it.hasTimedLines }
        ?: candidates.firstOrNull()
        ?: return null
    if (!chosen.hasTimedLines) {
        return chosen.lines.joinToString("\n") { it.value }.takeIf { it.isNotBlank() }
    }
    // OpenSubsonic 规范里正 offset 表示歌词提前出现、负值表示延后，直接换算进时间戳。
    // Per OpenSubsonic, positive offset shifts lyrics earlier and negative delays them; apply it directly.
    return chosen.lines.mapNotNull { line ->
        val startMs = line.startMs ?: return@mapNotNull null
        val text = line.value.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ').trim()
        if (text.isEmpty()) return@mapNotNull null
        "${formatLrcTimestamp(startMs - chosen.offsetMs)}$text"
    }.joinToString("\n").takeIf { it.isNotBlank() }
}

private fun formatLrcTimestamp(timeMs: Long): String {
    val clamped = timeMs.coerceAtLeast(0L)
    val totalSeconds = clamped / 1_000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val millis = clamped % 1_000L
    return "[${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}.${millis.toString().padStart(3, '0')}]"
}

private data class NavidromeLyricLine(val startMs: Long?, val value: String)

private data class NavidromeStructuredLyrics(
    val synced: Boolean,
    val offsetMs: Long,
    val lines: List<NavidromeLyricLine>,
    val hasTimedLines: Boolean,
)

/** `getSong` 返回的单个歌曲。 / The single song returned by `getSong`. */
internal fun navidromeSong(envelope: JsonObject): NavidromeChild? =
    (envelope["song"] as? JsonObject)?.toChild(defaultDirectory = false)

/** 旧版 `getLyrics` 的纯文本字段。 / Plain text of the legacy `getLyrics`. */
internal fun navidromePlainLyrics(envelope: JsonObject): String? =
    (envelope["lyrics"] as? JsonObject)?.jsonString("value")?.takeIf { it.isNotBlank() }

/** 解析 `{"subsonic-response": {...}}` 外壳。 / Parse the `{"subsonic-response": {...}}` envelope. */
internal fun parseNavidromeEnvelope(body: String): JsonObject? = try {
    (Json.parseToJsonElement(body) as? JsonObject)?.get("subsonic-response") as? JsonObject
} catch (_: Exception) {
    null
}

/** 根目录的艺人列表：`indexes.index[].artist[]`。 / Artists of the library root. */
internal fun navidromeIndexChildren(envelope: JsonObject): List<NavidromeChild> {
    val indexes = envelope["indexes"] as? JsonObject ?: return emptyList()
    val entries = indexes["index"] as? JsonArray ?: return emptyList()
    return entries.flatMap { entry ->
        val artists = (entry as? JsonObject)?.get("artist") as? JsonArray ?: return@flatMap emptyList()
        artists.mapNotNull { artist -> (artist as? JsonObject)?.toChild(defaultDirectory = true) }
    }
}

/** 目录子项：`directory.child[]`，可能是专辑也可能是歌曲。 / Directory entries: either albums or songs. */
internal fun navidromeDirectoryChildren(envelope: JsonObject): List<NavidromeChild> {
    val directory = envelope["directory"] as? JsonObject ?: return emptyList()
    val children = directory["child"] as? JsonArray ?: return emptyList()
    return children.mapNotNull { child -> (child as? JsonObject)?.toChild(defaultDirectory = null) }
}

private fun JsonObject.toChild(defaultDirectory: Boolean?): NavidromeChild? {
    val id = jsonString("id") ?: return null
    return NavidromeChild(
        id = id,
        title = jsonString("title") ?: jsonString("name") ?: jsonString("album"),
        isDirectory = jsonBoolean("isDir") ?: defaultDirectory ?: false,
        artist = jsonString("artist"),
        album = jsonString("album"),
        genre = jsonString("genre"),
        track = jsonInt("track"),
        durationSeconds = jsonInt("duration"),
        bitrateKbps = jsonInt("bitRate"),
        sizeBytes = jsonLong("size"),
        contentType = jsonString("contentType"),
        suffix = jsonString("suffix"),
        coverArtId = jsonString("coverArt"),
    )
}

internal fun JsonObject.jsonString(name: String): String? =
    (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.jsonInt(name: String): Int? =
    (this[name] as? JsonPrimitive)?.content?.toIntOrNull()

internal fun JsonObject.jsonLong(name: String): Long? =
    (this[name] as? JsonPrimitive)?.content?.toLongOrNull()

internal fun JsonObject.jsonBoolean(name: String): Boolean? =
    (this[name] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
