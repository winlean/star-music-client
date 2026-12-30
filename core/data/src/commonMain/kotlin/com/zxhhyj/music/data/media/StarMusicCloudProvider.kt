package com.zxhhyj.music.data.media

import com.zxhhyj.music.data.auth.MusicHttpResponse
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.domain.library.DownloadedTrack
import com.zxhhyj.music.domain.library.DownloadedTrackRegistry
import com.zxhhyj.music.domain.model.song.encodeSongKey
import com.zxhhyj.starmusic.cloud.CloudHttpException
import com.zxhhyj.starmusic.cloud.StarMusicCloudSdk
import com.zxhhyj.music.protocol.StarMusicApiPaths
import com.zxhhyj.music.protocol.StarMusicMediaUrls
import com.zxhhyj.music.protocol.music.CreateOrderResponse
import com.zxhhyj.music.protocol.music.PlaybackResponse
import com.zxhhyj.music.protocol.music.LyricsDto
import com.zxhhyj.music.protocol.music.OrderListResponse
import com.zxhhyj.music.protocol.music.PlanListResponse
import com.zxhhyj.music.protocol.music.QuotaDto
import com.zxhhyj.music.protocol.music.RestoreHuaweiIapResponse
import com.zxhhyj.music.protocol.music.SearchResponse
import com.zxhhyj.music.protocol.music.SubscriptionResponse
import com.zxhhyj.music.protocol.music.TrackDto
import com.zxhhyj.music.protocol.music.TrackListResponse
import com.zxhhyj.music.protocol.music.VerifyHuaweiIapResponse
import com.zxhhyj.sae.data.media.provider.MediaPage
import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.MediaSourceProvider
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.SourceActionDescriptor
import com.zxhhyj.sae.data.media.provider.SourceActionKind
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

fun starMusicCloudSourceId(userId: String, serverUrl: String): String =
    "${StarMusicCloudProvider.TYPE}:${encodeComponent(serverUrl)}:${encodeComponent(userId)}"

fun starMusicCloudSource(userId: String, serverUrl: String): MediaSource = MediaSource(
    id = starMusicCloudSourceId(userId, serverUrl),
    providerType = StarMusicCloudProvider.TYPE,
    displayName = StarMusicCloudProvider.DISPLAY_NAME,
)

/**
 * 云曲库要用的两个媒体接口；provider 只依赖这一层，测试可以给假实现。
 * The two media calls the provider needs; tests can substitute a fake.
 */
internal interface CloudMediaSource {
    suspend fun tracks(cursor: String?): TrackListResponse
    suspend fun play(trackId: String): PlaybackResponse
    suspend fun search(query: String): SearchResponse
    suspend fun lyrics(trackId: String): String?
    suspend fun delete(trackId: String)
}

/** 由云服务 SDK 提供实现；认证、令牌刷新与账号校验都在 SDK 内部。 / Backed by the cloud SDK. */
internal class SdkCloudMediaSource(private val sdk: StarMusicCloudSdk) : CloudMediaSource {
    override suspend fun tracks(cursor: String?): TrackListResponse = sdk.tracks(cursor)
    override suspend fun play(trackId: String): PlaybackResponse = sdk.play(trackId)
    override suspend fun search(query: String): SearchResponse = sdk.search(query)
    override suspend fun lyrics(trackId: String): String? = sdk.lyrics(trackId)
    override suspend fun delete(trackId: String) = sdk.deleteTrack(trackId)
}

/** 应用内其它模块（账号页、网页上传）用的便捷入口，统一走 SDK。 / Convenience entry points backed by the SDK. */
object StarMusicCloudApi {
    private val sdk: StarMusicCloudSdk get() = StarMusicAuthRepository.sdk

    suspend fun tracks(cursor: String? = null): TrackListResponse = sdk.tracks(cursor)
    suspend fun play(trackId: String): PlaybackResponse = sdk.play(trackId)
    suspend fun quota(): QuotaDto = sdk.quota()
    suspend fun usage(): com.zxhhyj.music.protocol.music.UsageResponse = sdk.usage()
    suspend fun download(trackId: String): String = sdk.download(trackId).url
    suspend fun deleteTrack(trackId: String) = sdk.deleteTrack(trackId)
    suspend fun plans(): PlanListResponse = sdk.plans()
    suspend fun subscription(): SubscriptionResponse = sdk.subscription()
    suspend fun createOrder(plan: String, channel: String): CreateOrderResponse = sdk.createOrder(plan, channel)
    suspend fun orders(): OrderListResponse = sdk.orders()
    suspend fun verifyHuaweiIap(orderId: String, purchaseData: String): VerifyHuaweiIapResponse =
        sdk.verifyHuaweiIap(orderId, purchaseData)
    suspend fun restoreHuaweiIap(purchases: List<String>): RestoreHuaweiIapResponse =
        sdk.restoreHuaweiIap(purchases)

    /** 上传结果解码；账号与代数的校验交给 [StarMusicAuthRepository.musicUploadRequest]。 */
    suspend fun upload(
        expectedServer: String,
        expectedGeneration: Long,
        sizeBytes: Long,
        send: suspend (url: String, authorization: String) -> MusicHttpResponse,
    ): TrackDto {
        val response = StarMusicAuthRepository.musicUploadRequest(
            expectedServer = expectedServer,
            expectedGeneration = expectedGeneration,
            sizeBytes = sizeBytes,
            send = send,
        )
        if (response.status !in 200..299) throw CloudHttpException(response.status, response.body)
        return json.decodeFromString(response.body)
    }

    private val json = Json { ignoreUnknownKeys = true }
}

class StarMusicCloudProvider internal constructor(
    private val media: CloudMediaSource,
    private val currentAccount: () -> Pair<String, Long>?,
    private val localCopy: (String) -> DownloadedTrack? = { DownloadedTrackRegistry.playable(it) },
) : MediaSourceProvider {
    internal constructor(
        media: CloudMediaSource,
        currentAccount: () -> Pair<String, Long>?,
    ) : this(media, currentAccount, { DownloadedTrackRegistry.playable(it) })

    override val type: String = TYPE
    override val displayName: String = DISPLAY_NAME
    override val capabilities: Set<MediaCapability> = CAPABILITIES

    override suspend fun test(source: MediaSource): ProviderResult<Unit> = withAccount(source) {
        media.tracks(null)
        Unit
    }

    override suspend fun browse(source: MediaSource, parentKey: String?, cursor: String?): ProviderResult<MediaPage> =
        withAccount(source) {
            if (parentKey != null) return@withAccount MediaPage(emptyList())
            val page = media.tracks(cursor)
            MediaPage(
                items = page.tracks.map { it.toMediaItem(source.id) },
                nextCursor = page.nextCursor?.takeIf { it.isNotBlank() },
            )
        }

    override suspend fun resolvePlayback(source: MediaSource, ref: MediaItemRef): ProviderResult<PlaybackSource> {
        if (ref.sourceId != source.id || ref.itemKey.isBlank()) {
            return failure(ProviderErrorCode.INVALID_CONFIG, "Invalid cloud track reference")
        }
        return withAccount(source) {
            val cacheKey = "${source.id}:${ref.itemKey}"
            val downloaded = localCopy(encodeSongKey(source.id, ref.itemKey))
            if (downloaded != null) {
                return@withAccount PlaybackSource(
                    uri = downloaded.location,
                    sourceId = source.id,
                    itemKey = ref.itemKey,
                    cacheKey = cacheKey,
                    expiresAtEpochMs = null,
                )
            }
            val playback = media.play(ref.itemKey)
            PlaybackSource(
                uri = playback.url,
                sourceId = source.id,
                itemKey = ref.itemKey,
                cacheKey = cacheKey,
                expiresAtEpochMs = playback.expiresAtEpochMs ?: ticketExpiresAtEpochMs(playback.url),
            )
        }
    }

    override suspend fun search(
        source: MediaSource,
        query: String,
        cursor: String?,
    ): ProviderResult<MediaPage> = withAccount(source) {
        if (query.isBlank()) return@withAccount MediaPage(emptyList())
        val page = media.search(query)
        MediaPage(items = page.tracks.map { it.toMediaItem(source.id) })
    }

    override suspend fun delete(source: MediaSource, ref: MediaItemRef): ProviderResult<Unit> {
        if (ref.sourceId != source.id || ref.itemKey.isBlank()) {
            return failure(ProviderErrorCode.INVALID_CONFIG, "Invalid cloud track reference")
        }
        return withAccount(source) { media.delete(ref.itemKey) }
    }

    override suspend fun lyrics(
        source: MediaSource,
        ref: MediaItemRef,
    ): ProviderResult<String?> {
        if (ref.sourceId != source.id || ref.itemKey.isBlank()) {
            return failure(ProviderErrorCode.INVALID_CONFIG, "Invalid cloud track reference")
        }
        return withAccount(source) { media.lyrics(ref.itemKey)?.takeIf { it.isNotBlank() } }
    }

    private suspend fun <T> withAccount(source: MediaSource, operation: suspend () -> T): ProviderResult<T> {
        if (source.providerType != type) return failure(ProviderErrorCode.INVALID_CONFIG, "Incorrect cloud source type")
        val account = currentAccount()
        if (account == null || source.id != account.first) return accountFailure()
        return try {
            val value = operation()
            if (currentAccount() != account) accountFailure() else ProviderResult.Success(value)
        } catch (error: CancellationException) {
            throw error
        } catch (error: CloudHttpException) {
            val code = when (error.status) {
                401, 403 -> ProviderErrorCode.UNAUTHORIZED
                404 -> ProviderErrorCode.NOT_FOUND
                429, 503 -> ProviderErrorCode.RATE_LIMITED
                in 500..599 -> ProviderErrorCode.NETWORK
                else -> ProviderErrorCode.IO
            }
            failure(code, "Star Music HTTP ${error.status}")
        } catch (_: SerializationException) {
            failure(ProviderErrorCode.IO, "Invalid Star Music response")
        } catch (_: IllegalArgumentException) {
            failure(ProviderErrorCode.IO, "Invalid Star Music response")
        } catch (_: Exception) {
            failure(ProviderErrorCode.NETWORK, "Star Music request failed")
        }
    }

    companion object {
        const val TYPE = "star-music-cloud"
        const val DISPLAY_NAME = "Star Music Cloud"
        internal val CAPABILITIES = setOf(
            MediaCapability.BROWSE,
            MediaCapability.PLAY,
            MediaCapability.SEARCH,
            MediaCapability.LYRICS,
            MediaCapability.ARTWORK,
            MediaCapability.DELETE,
        )
    }
}

class StarMusicCloudProviderFactory : MediaSourceProviderFactory {
    override val type: String = StarMusicCloudProvider.TYPE
    override val displayName: String = StarMusicCloudProvider.DISPLAY_NAME
    override val descriptor = MediaSourceDescriptor(
        type = type,
        displayName = displayName,
        capabilities = StarMusicCloudProvider.CAPABILITIES,
        actions = listOf(SourceActionDescriptor(id = type, kind = SourceActionKind.CONFIGURE, formId = type)),
    )

    override fun create(): MediaSourceProvider = StarMusicCloudProvider(
        media = SdkCloudMediaSource(StarMusicAuthRepository.sdk),
        currentAccount = {
            val user = StarMusicAuthRepository.user
            val serverUrl = StarMusicAuthRepository.sessionServerUrl
            if (user == null || serverUrl == null) null
            else starMusicCloudSourceId(user.sub, serverUrl) to StarMusicAuthRepository.sessionGeneration
        },
    )
}

private fun TrackDto.toMediaItem(sourceId: String): MediaItem {
    val name = title?.takeIf { it.isNotBlank() } ?: id
    return MediaItem(
        ref = MediaItemRef(sourceId, id),
        name = name,
        mimeType = mime,
        sizeBytes = sizeBytes,
        modifiedAtEpochMs = createdAt,
        artworkKey = coverUrl,
        audio = AudioMetadata(
            title = name,
            artist = artist,
            album = album,
            durationMs = durationMs?.toLong(),
        ),
    )
}

private fun accountFailure(): ProviderResult.Failure =
    failure(ProviderErrorCode.UNAUTHORIZED, "Star Music account does not match this cloud source")

private fun failure(code: ProviderErrorCode, message: String): ProviderResult.Failure =
    ProviderResult.Failure(ProviderError(code, message))

/**
 * 旧服务端未在响应里带 expiresAt 时的兜底：从签名票据 payload 中读取真实过期时间。
 * 只读 payload 的时间字段，不做验签；服务端仍是过期与否的最终权威。
 */
@OptIn(ExperimentalEncodingApi::class)
internal fun ticketExpiresAtEpochMs(url: String): Long? {
    val ticket = url.substringAfter("ticket=", "").substringBefore('&')
    val payload = ticket.substringBefore('.', "")
    if (payload.isEmpty()) return null
    val decoded = runCatching { Base64.UrlSafe.decode(payload).decodeToString() }.getOrNull() ?: return null
    val fields = decoded.split('|')
    if (fields.size !in 5..6) return null
    return fields[4].toLongOrNull()
}

private fun encodeComponent(value: String): String = buildString {
    val hex = "0123456789ABCDEF"
    for (byte in value.encodeToByteArray()) {
        val code = byte.toInt() and 0xff
        if (code in 'a'.code..'z'.code || code in 'A'.code..'Z'.code || code in '0'.code..'9'.code ||
            code == '-'.code || code == '.'.code || code == '_'.code || code == '~'.code
        ) {
            append(code.toChar())
        } else {
            append('%')
            append(hex[code shr 4])
            append(hex[code and 0xf])
        }
    }
}
