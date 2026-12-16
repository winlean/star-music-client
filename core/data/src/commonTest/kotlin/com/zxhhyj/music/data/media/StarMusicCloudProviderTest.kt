package com.zxhhyj.music.data.media

import com.zxhhyj.music.protocol.music.PlaybackResponse
import com.zxhhyj.music.protocol.music.SearchResponse
import com.zxhhyj.music.protocol.music.TrackDto
import com.zxhhyj.music.protocol.music.TrackListResponse
import com.zxhhyj.sae.data.media.provider.MediaPage
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.starmusic.cloud.CloudHttpException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 云曲库 provider 只负责两件事：把线上曲目映射成统一媒体条目，以及保证「来源 = 当前账号」。
 * 路径、游标与取流地址的校验在 SDK 里（见 `StarMusicCloudSdkTest`）。
 * The provider only maps wire tracks to media items and enforces "source == current account".
 * URL, cursor and stream validation live in the SDK.
 */
class StarMusicCloudProviderTest {
    private val serverUrl = "https://example.test"
    private val source = starMusicCloudSource("user-1", serverUrl)
    private val account = source.id to 1L

    internal class FakeMedia(
        var onTracks: suspend (String?) -> TrackListResponse = { error("Unexpected tracks call") },
        var onPlay: suspend (String) -> PlaybackResponse = { error("Unexpected play call") },
        var onDelete: suspend (String) -> Unit = { error("Unexpected delete call") },
    ) : CloudMediaSource {
        val cursors = mutableListOf<String?>()
        val played = mutableListOf<String>()
        val deleted = mutableListOf<String>()

        override suspend fun tracks(cursor: String?): TrackListResponse {
            cursors += cursor
            return onTracks(cursor)
        }

        override suspend fun play(trackId: String): PlaybackResponse {
            played += trackId
            return onPlay(trackId)
        }

        override suspend fun search(query: String): SearchResponse = SearchResponse(emptyList())

        override suspend fun lyrics(trackId: String): String? = null

        override suspend fun delete(trackId: String) {
            deleted += trackId
            onDelete(trackId)
        }
    }

    @Test
    fun mapsTracksAndPaginates() = runTest {
        val media = FakeMedia(
            onTracks = { cursor ->
                if (cursor == null) {
                    TrackListResponse(
                        tracks = listOf(
                            TrackDto(
                                id = "track-1",
                                title = "Song",
                                artist = "Artist",
                                album = "Album",
                                durationMs = 90_000,
                                sizeBytes = 2_048,
                                mime = "audio/mpeg",
                                createdAt = 42,
                                coverUrl = "https://example.test/api/v1/tracks/track-1/cover",
                            ),
                        ),
                        nextCursor = "next+/汉",
                    )
                } else {
                    TrackListResponse(
                        tracks = listOf(TrackDto(id = "track-2", sizeBytes = 2_048, mime = "audio/mpeg", createdAt = 43)),
                        nextCursor = null,
                    )
                }
            },
        )
        val provider = StarMusicCloudProvider(media) { account }
        val first = assertIs<ProviderResult.Success<MediaPage>>(provider.browse(source, null, null))
        val item = first.value.items.single()
        assertEquals("star-music-cloud:https%3A%2F%2Fexample.test:user-1", source.id)
        assertEquals(MediaItemRef(source.id, "track-1"), item.ref)
        assertEquals(MediaItemKind.AUDIO, item.kind)
        assertEquals("Song", item.name)
        assertEquals("Artist", item.audio?.artist)
        assertEquals("Album", item.audio?.album)
        assertEquals(90_000L, item.audio?.durationMs)
        assertEquals(2_048L, item.sizeBytes)
        assertEquals(42L, item.modifiedAtEpochMs)
        assertEquals("https://example.test/api/v1/tracks/track-1/cover", item.artworkKey)
        assertEquals("next+/汉", first.value.nextCursor)

        val second = assertIs<ProviderResult.Success<MediaPage>>(provider.browse(source, null, first.value.nextCursor))
        val last = second.value.items.single()
        assertEquals("track-2", last.name)
        assertNull(last.audio?.durationMs)
        assertNull(second.value.nextCursor)
        // provider 把游标原样交给 SDK，编码由 SDK 负责。 / The provider forwards the raw cursor; the SDK encodes it.
        assertEquals(listOf(null, "next+/汉"), media.cursors)
    }

    @Test
    fun resolvesPlaybackWithoutCachingUrls() = runTest {
        var calls = 0
        val media = FakeMedia(
            onPlay = {
                calls++
                PlaybackResponse("https://media-a.example.test/api/v1/stream?ticket=payload$calls.signature")
            },
        )
        val provider = StarMusicCloudProvider(media) { account }
        val ref = MediaItemRef(source.id, "track-1")
        val first = assertIs<ProviderResult.Success<PlaybackSource>>(provider.resolvePlayback(source, ref)).value
        val second = assertIs<ProviderResult.Success<PlaybackSource>>(provider.resolvePlayback(source, ref)).value
        assertEquals("https://media-a.example.test/api/v1/stream?ticket=payload1.signature", first.uri)
        assertEquals("https://media-a.example.test/api/v1/stream?ticket=payload2.signature", second.uri)
        assertEquals(first.cacheKey, second.cacheKey)
        assertEquals(source.id, first.sourceId)
        assertEquals(ref.itemKey, first.itemKey)
        assertTrue(first.headers.isEmpty() && second.headers.isEmpty())
        assertEquals(listOf("track-1", "track-1"), media.played)
    }

    @Test
    fun resolvesPlaybackKeepsServerExpiryAndFallsBackToTicketExpiry() = runTest {
        val media = FakeMedia(
            onPlay = {
                PlaybackResponse(
                    "https://media-a.example.test/api/v1/stream?ticket=payload.signature",
                    expiresAtEpochMs = 1_900_000_000_000L,
                )
            },
        )
        val provider = StarMusicCloudProvider(media) { account }
        val ref = MediaItemRef(source.id, "track-1")
        val first = assertIs<ProviderResult.Success<PlaybackSource>>(provider.resolvePlayback(source, ref)).value
        assertEquals(1_900_000_000_000L, first.expiresAtEpochMs)

        val payload = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("u1|track-1|play|320|1899999999000".toByteArray())
        val fallbackMedia = FakeMedia(
            onPlay = {
                PlaybackResponse("https://media-a.example.test/api/v1/stream?ticket=$payload.signature")
            },
        )
        val fallback = StarMusicCloudProvider(fallbackMedia) { account }
        val second = assertIs<ProviderResult.Success<PlaybackSource>>(fallback.resolvePlayback(source, ref)).value
        assertEquals(1_899_999_999_000L, second.expiresAtEpochMs)
    }

    @Test
    fun rejectsSourcesThatDoNotBelongToTheSignedInAccount() = runTest {
        val media = FakeMedia()
        val provider = StarMusicCloudProvider(media) { null }
        assertEquals(ProviderErrorCode.UNAUTHORIZED, assertIs<ProviderResult.Failure>(provider.test(source)).error.code)

        val otherAccount: Pair<String, Long>? = starMusicCloudSourceId("user-2", serverUrl) to 1L
        val otherProvider = StarMusicCloudProvider(media) { otherAccount }
        assertEquals(ProviderErrorCode.UNAUTHORIZED, assertIs<ProviderResult.Failure>(otherProvider.browse(source, null, null)).error.code)

        val otherServer: Pair<String, Long> = starMusicCloudSourceId("user-1", "https://other.example.test") to 1L
        val otherServerProvider = StarMusicCloudProvider(media) { otherServer }
        assertEquals(ProviderErrorCode.UNAUTHORIZED, assertIs<ProviderResult.Failure>(otherServerProvider.test(source)).error.code)
        assertTrue(media.cursors.isEmpty())
    }

    @Test
    fun detectsAccountChangeThatHappensDuringTheRequest() = runTest {
        var currentAccount: Pair<String, Long>? = account
        val media = FakeMedia(
            onTracks = {
                currentAccount = source.id to 2L
                TrackListResponse(tracks = emptyList(), nextCursor = null)
            },
        )
        val provider = StarMusicCloudProvider(media) { currentAccount }
        assertEquals(ProviderErrorCode.UNAUTHORIZED, assertIs<ProviderResult.Failure>(provider.browse(source, null, null)).error.code)
    }

    @Test
    fun mapsSdkFailuresAndPropagatesCancellation() = runTest {
        val unauthorized = FakeMedia(onTracks = { throw CloudHttpException(401) })
        assertEquals(
            ProviderErrorCode.UNAUTHORIZED,
            assertIs<ProviderResult.Failure>(StarMusicCloudProvider(unauthorized) { account }.browse(source, null, null)).error.code,
        )
        val throttled = FakeMedia(onTracks = { throw CloudHttpException(429) })
        assertEquals(
            ProviderErrorCode.RATE_LIMITED,
            assertIs<ProviderResult.Failure>(StarMusicCloudProvider(throttled) { account }.browse(source, null, null)).error.code,
        )
        val brokenPayload = FakeMedia(onTracks = { throw IllegalArgumentException("bad ticket") })
        assertEquals(
            ProviderErrorCode.IO,
            assertIs<ProviderResult.Failure>(StarMusicCloudProvider(brokenPayload) { account }.browse(source, null, null)).error.code,
        )
        val cancelled = FakeMedia(onPlay = { throw CancellationException("cancelled") })
        val provider = StarMusicCloudProvider(cancelled) { account }
        assertFailsWith<CancellationException> {
            provider.resolvePlayback(source, MediaItemRef(source.id, "track-1"))
        }
    }

    @Test
    fun sourceIdsAreUnambiguousAndSafeForSongKeys() {
        val first = starMusicCloudSourceId("a:b|c", serverUrl)
        val second = starMusicCloudSourceId("a%3Ab%7Cc", serverUrl)
        assertEquals("star-music-cloud:https%3A%2F%2Fexample.test:a%3Ab%7Cc", first)
        assertTrue(first != second)
        assertTrue('|' !in first)
    }

    @Test
    fun factoryDeclaresBrowseAndPlayForTheCloudForm() {
        val descriptor = StarMusicCloudProviderFactory().descriptor
        assertEquals("star-music-cloud", descriptor.type)
        assertEquals(
            setOf(
                MediaCapability.BROWSE,
                MediaCapability.PLAY,
                MediaCapability.SEARCH,
                MediaCapability.LYRICS,
                MediaCapability.ARTWORK,
                MediaCapability.DELETE,
            ),
            descriptor.capabilities,
        )
        assertEquals("star-music-cloud", descriptor.actions.single().formId)
    }
    @Test
    fun deleteSendsTrackKeyAndRequiresMatchingAccount() = runTest {
        val media = FakeMedia(onDelete = { })
        val provider = StarMusicCloudProvider(media) { account }
        assertEquals(
            ProviderResult.Success(Unit),
            provider.delete(source, MediaItemRef(source.id, "track-1")),
        )
        assertEquals(listOf("track-1"), media.deleted)

        // 切号后旧来源必须拒绝，且不发出删除请求。
        val stale = StarMusicCloudProvider(media) { "other-source" to 2L }
        val failure = assertIs<ProviderResult.Failure>(
            stale.delete(source, MediaItemRef(source.id, "track-1")),
        )
        assertEquals(ProviderErrorCode.UNAUTHORIZED, failure.error.code)
        assertEquals(1, media.deleted.size)
    }

    @Test
    fun deleteMapsHttpFailures() = runTest {
        val media = FakeMedia(onDelete = { throw CloudHttpException(500, "") })
        val provider = StarMusicCloudProvider(media) { account }
        val failure = assertIs<ProviderResult.Failure>(
            provider.delete(source, MediaItemRef(source.id, "track-1")),
        )
        assertEquals(ProviderErrorCode.NETWORK, failure.error.code)
    }

    @Test
    fun paginationFailureCancellationOfflineAndAccountSwitchAreIsolated() = runTest {
        val failedSecondPage = FakeMedia(
            onTracks = { cursor ->
                if (cursor == null) {
                    TrackListResponse(tracks = emptyList(), nextCursor = "page-2")
                } else {
                    throw CloudHttpException(500)
                }
            },
        )
        val failingProvider = StarMusicCloudProvider(failedSecondPage) { account }
        val first = assertIs<ProviderResult.Success<MediaPage>>(failingProvider.browse(source, null, null))
        assertEquals("page-2", first.value.nextCursor)
        assertEquals(
            ProviderErrorCode.NETWORK,
            assertIs<ProviderResult.Failure>(failingProvider.browse(source, null, first.value.nextCursor)).error.code,
        )

        val offline = StarMusicCloudProvider(FakeMedia(onTracks = { throw IllegalStateException("network down") })) { account }
        assertEquals(
            ProviderErrorCode.NETWORK,
            assertIs<ProviderResult.Failure>(offline.browse(source, null, "page-2")).error.code,
        )

        val cancelled = StarMusicCloudProvider(FakeMedia(onTracks = { throw CancellationException("user cancelled") })) { account }
        assertFailsWith<CancellationException> { cancelled.browse(source, null, "page-2") }

        var current = account
        val switched = StarMusicCloudProvider(
            FakeMedia(
                onTracks = {
                    // 第二页请求进行中账号切换，旧来源的结果必须被拒绝。
                    current = source.id to 2L
                    TrackListResponse(tracks = emptyList(), nextCursor = null)
                },
            ),
        ) { current }
        assertEquals(
            ProviderErrorCode.UNAUTHORIZED,
            assertIs<ProviderResult.Failure>(switched.browse(source, null, "page-2")).error.code,
        )
    }

}

// P2 离线复用：有显式下载副本时断网也应直接播放本地文件，而不是请求授权 URL。
class StarMusicCloudProviderOfflineTest {
    private val source = com.zxhhyj.sae.domain.model.media.MediaSource(
        id = "star-music-cloud:https%3A%2F%2Fmusic.example.test:user-1",
        providerType = StarMusicCloudProvider.TYPE,
        displayName = "cloud",
    )

    @Test
    fun `downloaded local copy plays while network is down`() = kotlinx.coroutines.test.runTest {
        val media = StarMusicCloudProviderTest.FakeMedia(onPlay = { throw IllegalStateException("network down") })
        val provider = StarMusicCloudProvider(
            media = media,
            currentAccount = { source.id to 1L },
            localCopy = { key ->
                com.zxhhyj.music.domain.library.DownloadedTrack(key, "/downloads/track-1.mp3", 10L, "Track")
            },
        )
        val result = provider.resolvePlayback(source, com.zxhhyj.sae.domain.model.media.MediaItemRef(source.id, "track-1"))
        val playback = assertIs<com.zxhhyj.sae.domain.model.media.ProviderResult.Success<com.zxhhyj.sae.domain.model.media.PlaybackSource>>(result).value
        kotlin.test.assertEquals("/downloads/track-1.mp3", playback.uri)
        kotlin.test.assertEquals(null, playback.expiresAtEpochMs)
        kotlin.test.assertTrue(media.played.isEmpty())
    }
}
