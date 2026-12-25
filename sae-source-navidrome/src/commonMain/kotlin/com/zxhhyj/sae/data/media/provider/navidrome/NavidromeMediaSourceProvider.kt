package com.zxhhyj.sae.data.media.provider.navidrome

import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.provider.MediaPage
import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.MediaSourceProvider
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.SourceActionDescriptor
import com.zxhhyj.sae.data.media.provider.SourceActionKind
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult

/**
 * Navidrome 媒体源适配器。
 *
 * Navidrome 对外提供 Subsonic 协议，所以浏览走「艺人 → 专辑 → 歌曲」三级目录：
 * 根目录用 `getIndexes` 列艺人，`getMusicDirectory` 逐级下钻，播放走 `stream` 端点。
 * 同一份实现也能连 Gonic、Airsonic 这类兼容服务端，但入口只按 Navidrome 声明。
 * Navidrome speaks the Subsonic API, so browsing is artist → album → song: `getIndexes` lists
 * artists, `getMusicDirectory` drills down, and playback resolves through `stream`.
 */
class NavidromeMediaSourceProvider(
    private val http: MediaHttpTransport,
) : MediaSourceProvider {

    override val type: String = TYPE
    override val displayName: String = DISPLAY_NAME
    override val capabilities: Set<MediaCapability> = CAPABILITIES

    private val api = NavidromeApi(http)

    private fun config(source: MediaSource): NavidromeConfig? = parseNavidromeConfig(source.config)

    override suspend fun test(source: MediaSource): ProviderResult<Unit> {
        val config = config(source) ?: return invalidConfig()
        return when (val result = api.call(config, "ping.view")) {
            is ProviderResult.Success -> ProviderResult.Success(Unit)
            is ProviderResult.Failure -> result
        }
    }

    override suspend fun browse(
        source: MediaSource,
        parentKey: String?,
        cursor: String?,
    ): ProviderResult<MediaPage> {
        val config = config(source) ?: return invalidConfig()
        // 服务端一次返回整个目录，没有游标分页；空库时 Navidrome 对 getIndexes 返回 code 70，按空结果处理。
        // The server returns a whole directory at once; Navidrome reports code 70 for an empty root.
        val result = if (parentKey.isNullOrBlank()) {
            api.call(config, "getIndexes.view", toleratedErrorCodes = setOf(ERROR_CODE_NOT_FOUND))
        } else {
            api.call(
                config,
                "getMusicDirectory.view",
                params = listOf("id" to parentKey),
                toleratedErrorCodes = setOf(ERROR_CODE_NOT_FOUND),
            )
        }
        return when (result) {
            is ProviderResult.Failure -> result
            is ProviderResult.Success -> {
                val children = if (parentKey.isNullOrBlank()) {
                    navidromeIndexChildren(result.value)
                } else {
                    navidromeDirectoryChildren(result.value)
                }
                ProviderResult.Success(
                    MediaPage(
                        items = children.map { child ->
                            child.toMediaItem(sourceId = source.id, parentKey = parentKey, config = config)
                        },
                    )
                )
            }
        }
    }

    override suspend fun resolvePlayback(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<PlaybackSource> {
        val config = config(source) ?: return invalidConfig()
        return ProviderResult.Success(
            PlaybackSource(
                // 鉴权参数在 URL 里：很多播放内核加不了请求头，Navidrome 也支持这种传法。
                // Credentials ride in the URL: many playback kernels cannot add request headers.
                uri = navidromeUrl(config, "stream.view", listOf("id" to ref.itemKey)),
                sourceId = source.id,
                itemKey = ref.itemKey,
                cacheKey = "${source.id}:${ref.itemKey}",
            )
        )
    }

    override suspend fun search(
        source: MediaSource,
        query: String,
        cursor: String?,
    ): ProviderResult<MediaPage> {
        val config = config(source) ?: return invalidConfig()
        val keyword = query.trim()
        if (keyword.isEmpty()) return ProviderResult.Success(MediaPage(emptyList()))
        // Navidrome 的 search3 是 Subsonic 推荐的搜索端点；一次返回歌曲、专辑与艺人，这里只取歌曲。
        // `search3` is the recommended Subsonic search endpoint; we only keep song hits.
        val result = api.call(
            config,
            "search3.view",
            params = listOf(
                "query" to keyword,
                "songCount" to SEARCH_LIMIT.toString(),
                "albumCount" to "0",
                "artistCount" to "0",
            ),
        )
        return when (result) {
            is ProviderResult.Failure -> result
            is ProviderResult.Success -> ProviderResult.Success(
                MediaPage(
                    items = navidromeSearchSongs(result.value).map { child ->
                        child.toMediaItem(sourceId = source.id, parentKey = null, config = config)
                    },
                )
            )
        }
    }

    override suspend fun lyrics(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<String?> {
        val config = config(source) ?: return invalidConfig()
        // OpenSubsonic 的结构化歌词；老版本服务端只有按「艺人 + 曲名」查的 getLyrics，需要先取一次歌曲信息。
        // Prefer OpenSubsonic structured lyrics; older servers only have `getLyrics(artist, title)`.
        when (val structured = api.call(config, "getLyricsBySongId.view", listOf("id" to ref.itemKey))) {
            is ProviderResult.Success -> navidromeStructuredLyrics(structured.value)?.let {
                return ProviderResult.Success(it)
            }

            is ProviderResult.Failure -> Unit
        }
        val song = api.call(config, "getSong.view", listOf("id" to ref.itemKey))
        val child = (song as? ProviderResult.Success)?.let { navidromeSong(it.value) }
            ?: return ProviderResult.Success(null)
        val legacy = api.call(
            config,
            "getLyrics.view",
            params = listOfNotNull(
                child.artist?.let { "artist" to it },
                child.title?.let { "title" to it },
            ),
        )
        return when (legacy) {
            is ProviderResult.Failure -> ProviderResult.Success(null)
            is ProviderResult.Success -> ProviderResult.Success(navidromePlainLyrics(legacy.value))
        }
    }

    private fun invalidConfig(): ProviderResult.Failure = ProviderResult.Failure(
        ProviderError(code = ProviderErrorCode.INVALID_CONFIG, message = "Navidrome server URL is missing")
    )

    companion object {
        const val TYPE: String = NAVIDROME_PROVIDER_TYPE
        const val DISPLAY_NAME: String = "Navidrome"

        val CAPABILITIES: Set<MediaCapability> = setOf(
            MediaCapability.BROWSE,
            MediaCapability.PLAY,
            MediaCapability.SEARCH,
            MediaCapability.LYRICS,
            MediaCapability.ARTWORK,
        )

        /** search3 一次取的歌曲数；搜索页只做「够用」的即时结果。 / Song hits per search call. */
        private const val SEARCH_LIMIT = 50

        /** Subsonic 的「数据不存在」错误码；空库与空目录都用它表达。 */
        private const val ERROR_CODE_NOT_FOUND = 70
    }
}

/** provider 工厂。 / Provider factory. */
class NavidromeMediaSourceProviderFactory(
    private val http: () -> MediaHttpTransport,
) : MediaSourceProviderFactory {
    override val type: String = NavidromeMediaSourceProvider.TYPE
    override val displayName: String = NavidromeMediaSourceProvider.DISPLAY_NAME
    override val descriptor: MediaSourceDescriptor = MediaSourceDescriptor(
        type = type,
        displayName = displayName,
        capabilities = NavidromeMediaSourceProvider.CAPABILITIES,
        actions = listOf(
            SourceActionDescriptor(id = "navidrome", kind = SourceActionKind.CONFIGURE, formId = "navidrome"),
        ),
    )

    override fun create(): MediaSourceProvider = NavidromeMediaSourceProvider(http())
}

/** 把服务端目录子项转换成统一媒体条目。 / Convert a server entry into the unified media item. */
internal fun NavidromeChild.toMediaItem(
    sourceId: String,
    parentKey: String?,
    config: NavidromeConfig,
): MediaItem = MediaItem(
    ref = MediaItemRef(sourceId = sourceId, itemKey = id),
    parentKey = if (isDirectory) null else parentKey,
    name = title ?: id,
    kind = if (isDirectory) MediaItemKind.FOLDER else MediaItemKind.AUDIO,
    mimeType = contentType ?: suffix?.let(::audioMimeType),
    sizeBytes = sizeBytes ?: 0L,
    audio = if (isDirectory) {
        null
    } else {
        AudioMetadata(
            title = title,
            artist = artist,
            album = album,
            genre = genre,
            durationMs = durationSeconds?.toLong()?.times(1000L),
            bitrateKbps = bitrateKbps,
        )
    },
    // 封面同样走 Subsonic 端点，鉴权在 query 里，图片加载器直接取即可。
    // Covers use the same authenticated query URL, so the image loader can fetch them directly.
    artworkKey = coverArtId?.let { coverArt ->
        navidromeUrl(config, "getCoverArt.view", listOf("id" to coverArt, "size" to "300"))
    },
)

/** 由文件后缀推断 MIME；未知后缀返回 null。 / Infer a MIME type from the file suffix. */
internal fun audioMimeType(suffix: String): String? = when (suffix.lowercase()) {
    "mp3" -> "audio/mpeg"
    "flac" -> "audio/flac"
    "m4a", "mp4" -> "audio/mp4"
    "aac" -> "audio/aac"
    "ogg" -> "audio/ogg"
    "opus" -> "audio/opus"
    "wav" -> "audio/wav"
    "aiff", "aif" -> "audio/aiff"
    "mka" -> "audio/x-matroska"
    "ape" -> "audio/ape"
    "wv" -> "audio/wavpack"
    else -> null
}
