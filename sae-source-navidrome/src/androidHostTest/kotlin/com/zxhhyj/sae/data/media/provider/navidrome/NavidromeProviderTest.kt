package com.zxhhyj.sae.data.media.provider.navidrome

import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponse
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.provider.MediaPage
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import kotlinx.coroutines.runBlocking
import kotlinx.io.Sink
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Navidrome provider 的请求构造、目录映射、封面地址与错误码映射。 / Request building, directory mapping, artwork URLs and error codes. */
class NavidromeProviderTest {

    private class FakeClient(private val respond: (String) -> MediaHttpResponse) : MediaHttpTransport {
        val urls = mutableListOf<String>()
        val headers = mutableListOf<Map<String, String>>()

        override suspend fun execute(
            request: MediaHttpRequest,
            responseSink: Sink,
            onProgress: (Float?) -> Unit,
        ): MediaHttpResponseInfo {
            urls += request.url
            headers += request.headers
            val response = respond(request.url)
            val bytes = response.body.encodeToByteArray()
            responseSink.write(bytes)
            return MediaHttpResponseInfo(response.status, bytes.size.toLong(), headers = response.headers)
        }
    }

    private fun source(
        config: NavidromeConfig = NavidromeConfig("https://music.test/", "demo", "pass"),
    ): MediaSource = MediaSource(
        id = "navidrome-test",
        providerType = NavidromeMediaSourceProvider.TYPE,
        displayName = "Test",
        config = config.toJson(),
    )

    private fun ok(body: String): MediaHttpResponse =
        MediaHttpResponse(status = 200, body = """{"subsonic-response":$body}""")

    @Test
    fun normalizesRestBaseAndEncodesCredentials() {
        assertEquals("https://music.test/rest", NavidromeConfig(" https://music.test/// ").apiBase())
        assertEquals("https://music.test/rest", NavidromeConfig("https://music.test/rest").apiBase())
        // 反向代理把 Navidrome 挂在子路径时必须保留原路径。 / A reverse-proxied sub-path must survive.
        assertEquals("https://host/navidrome/rest", NavidromeConfig("https://host/navidrome").apiBase())

        val params = NavidromeConfig("https://music.test", "demo", "pass").authParams().toMap()
        assertEquals("demo", params["u"])
        assertEquals("enc:70617373", params["p"])
        assertEquals(NAVIDROME_API_VERSION, params["v"])
        assertEquals(NAVIDROME_CLIENT_NAME, params["c"])
        assertEquals("json", params["f"])
    }

    @Test
    fun encodesQueryValuesForOpaqueServerIds() {
        // 服务端 id 可能是 base64 风格，必须转义。 / Server ids may be base64-like and must be escaped.
        assertEquals("a%2Bb%2Fc%3D%3D", encodeQueryValue("a+b/c=="))
        val url = navidromeUrl(
            NavidromeConfig("https://music.test", "demo", "pass"),
            "getMusicDirectory.view",
            listOf("id" to "a+b/c=="),
        )
        assertTrue(url.startsWith("https://music.test/rest/getMusicDirectory.view?"))
        assertTrue(url.endsWith("id=a%2Bb%2Fc%3D%3D"))
        assertTrue(url.contains("p=enc%3A70617373"))
    }

    @Test
    fun configRoundTripsThroughSourceJson() {
        val config = NavidromeConfig("https://music.test/rest", "demo", "pass")
        assertEquals(config, parseNavidromeConfig(config.toJson()))
        assertNull(parseNavidromeConfig(buildJsonObject { }))
        assertNull(parseNavidromeConfig(NavidromeConfig("   ").toJson()))
    }

    @Test
    fun browsesRootAsArtistFolders() = runBlocking {
        val client = FakeClient {
            ok(
                """
                {"status":"ok","version":"1.16.1","indexes":{"index":[
                  {"name":"A","artist":[{"id":"ar-1","name":"Alpha","albumCount":3}]},
                  {"name":"B","artist":[{"id":"ar-2","name":"Beta"}]}
                ]}}
                """.trimIndent()
            )
        }
        val provider = NavidromeMediaSourceProvider(client)

        val result = provider.browse(source(), null, null)
        assertIs<ProviderResult.Success<MediaPage>>(result)
        val items = result.value.items
        assertEquals(listOf("Alpha", "Beta"), items.map { it.name })
        assertEquals(MediaItemKind.FOLDER, items.first().kind)
        assertEquals("navidrome-test", items.first().ref.sourceId)
        assertEquals("ar-1", items.first().ref.itemKey)
        assertTrue(client.urls.single().contains("/rest/getIndexes.view?"))
        assertTrue(client.headers.single().isEmpty(), "Subsonic auth travels in the query, not headers")
    }

    @Test
    fun treatsEmptyLibraryCode70AsEmptyRoot() = runBlocking {
        // Navidrome 空库对 getIndexes 返回 code 70，必须渲染成空列表而不是「同步失败」。
        // Navidrome reports code 70 for getIndexes on an empty library; it must render as empty, not failed.
        val client = FakeClient {
            ok("""{"status":"failed","version":"1.16.1","error":{"code":70,"message":"Library not found or empty"}}""")
        }
        val provider = NavidromeMediaSourceProvider(client)

        val result = provider.browse(source(), null, null)
        assertIs<ProviderResult.Success<MediaPage>>(result)
        assertTrue(result.value.items.isEmpty())
    }

    @Test
    fun browsesArtistIntoAlbumsAndAlbumIntoSongs() = runBlocking {
        var response = ok(
            """
            {"status":"ok","directory":{"id":"ar-1","name":"Alpha","child":[
              {"id":"al-1","parent":"ar-1","isDir":true,"title":"First Album","artist":"Alpha","year":2020,
               "coverArt":"al-1"}
            ]}}
            """.trimIndent()
        )
        val client = FakeClient { response }
        val provider = NavidromeMediaSourceProvider(client)

        val albums = provider.browse(source(), "ar-1", null)
        assertIs<ProviderResult.Success<MediaPage>>(albums)
        val album = albums.value.items.single()
        assertEquals(MediaItemKind.FOLDER, album.kind)
        assertEquals("al-1", album.ref.itemKey)
        val directoryUrl = client.urls.single()
        assertTrue(directoryUrl.contains("/rest/getMusicDirectory.view?"))
        assertTrue(directoryUrl.endsWith("id=ar-1"))

        response = ok(
            """
            {"status":"ok","directory":{"id":"al-1","child":[
              {"id":"tr-1","parent":"al-1","isDir":false,"title":"Track One","artist":"Alpha",
               "album":"First Album","genre":"Rock","duration":215,"bitRate":320,"size":123456,
               "suffix":"flac","contentType":"audio/flac","track":1,"coverArt":"al-1"}
            ]}}
            """.trimIndent()
        )
        val songs = provider.browse(source(), "al-1", null)
        assertIs<ProviderResult.Success<MediaPage>>(songs)
        val song = songs.value.items.single()
        assertEquals(MediaItemKind.AUDIO, song.kind)
        assertEquals("Track One", song.audio?.title)
        assertEquals("Alpha", song.audio?.artist)
        assertEquals("First Album", song.audio?.album)
        assertEquals("Rock", song.audio?.genre)
        assertEquals(215_000L, song.audio?.durationMs)
        assertEquals(320, song.audio?.bitrateKbps)
        assertEquals(123_456L, song.sizeBytes)
        assertEquals("audio/flac", song.mimeType)
        assertEquals("al-1", song.parentKey)
        // 封面走带鉴权参数的 getCoverArt URL，播放列表直接能取图。 / Cover art resolves through the authenticated URL.
        val artwork = song.artworkKey
        assertTrue(artwork != null && artwork.contains("/rest/getCoverArt.view?"))
        assertTrue(artwork.contains("id=al-1"))
        assertTrue(artwork.contains("size=300"))
    }

    @Test
    fun resolvesPlaybackToAuthenticatedStreamUrl() = runBlocking {
        val client = FakeClient { ok("""{"status":"ok"}""") }
        val provider = NavidromeMediaSourceProvider(client)

        val result = provider.resolvePlayback(source(), MediaItemRef("navidrome-test", "tr-1"))
        assertIs<ProviderResult.Success<PlaybackSource>>(result)
        val playback = result.value
        assertTrue(playback.uri.contains("/rest/stream.view?"))
        assertTrue(playback.uri.contains("id=tr-1"))
        assertTrue(playback.uri.contains("p=enc%3A70617373"))
        assertTrue(playback.headers.isEmpty(), "Navidrome playback must not require headers")
        assertEquals("navidrome-test:tr-1", playback.cacheKey)
        assertTrue(client.urls.isEmpty(), "Resolving playback must not hit the network")
    }

    @Test
    fun pingsTheServerOnTest() = runBlocking {
        val client = FakeClient { ok("""{"status":"ok","version":"1.16.1"}""") }
        val provider = NavidromeMediaSourceProvider(client)

        assertIs<ProviderResult.Success<Unit>>(provider.test(source()))
        assertTrue(client.urls.single().contains("/rest/ping.view?"))
    }

    @Test
    fun mapsServerAndHttpFailures() = runBlocking {
        val unauthorized = NavidromeMediaSourceProvider(
            FakeClient {
                ok("""{"status":"failed","version":"1.16.1","error":{"code":40,"message":"Wrong username or password"}}""")
            }
        )
        val failure = unauthorized.browse(source(), null, null)
        assertIs<ProviderResult.Failure>(failure)
        assertEquals(ProviderErrorCode.UNAUTHORIZED, failure.error.code)
        assertTrue(failure.error.message.contains("Wrong username or password"))

        val serverError = NavidromeMediaSourceProvider(
            FakeClient { MediaHttpResponse(status = 503, body = "") }
        )
        val httpFailure = serverError.browse(source(), null, null)
        assertIs<ProviderResult.Failure>(httpFailure)
        assertEquals(ProviderErrorCode.IO, httpFailure.error.code)

        assertEquals(ProviderErrorCode.UNAUTHORIZED, navidromeErrorCode(40))
        assertEquals(ProviderErrorCode.UNAUTHORIZED, navidromeErrorCode(50))
        assertEquals(ProviderErrorCode.NOT_FOUND, navidromeErrorCode(70))
        assertEquals(ProviderErrorCode.INVALID_CONFIG, navidromeErrorCode(10))
        assertEquals(ProviderErrorCode.UNSUPPORTED, navidromeErrorCode(20))
        assertEquals(ProviderErrorCode.UNKNOWN, navidromeErrorCode(999))
        assertEquals(ProviderErrorCode.UNAUTHORIZED, navidromeHttpErrorCode(401))
        assertEquals(ProviderErrorCode.RATE_LIMITED, navidromeHttpErrorCode(429))
        assertEquals(ProviderErrorCode.IO, navidromeHttpErrorCode(503))
    }

    @Test
    fun rejectsBlankConfigurationBeforeAnyRequest() = runBlocking {
        val client = FakeClient { ok("""{"status":"ok"}""") }
        val provider = NavidromeMediaSourceProvider(client)

        val result = provider.browse(source(NavidromeConfig(baseUrl = "   ")), null, null)
        assertIs<ProviderResult.Failure>(result)
        assertEquals(ProviderErrorCode.INVALID_CONFIG, result.error.code)
        assertTrue(client.urls.isEmpty())
    }

    @Test
    fun searchesThroughSearch3AndKeepsOnlySongs() = runBlocking {
        val client = FakeClient {
            ok(
                """
                {"status":"ok","searchResult3":{"song":[
                  {"id":"tr-9","isDir":false,"title":"Found","artist":"Alpha","album":"First Album",
                   "duration":100,"bitrate":320,"size":4096,"suffix":"mp3","coverArt":"al-1"}
                ]}}
                """.trimIndent()
            )
        }
        val provider = NavidromeMediaSourceProvider(client)

        val result = provider.search(source(), " found ", null)
        assertIs<ProviderResult.Success<MediaPage>>(result)
        val item = result.value.items.single()
        assertEquals("tr-9", item.ref.itemKey)
        assertEquals("Found", item.name)
        assertEquals("Alpha", item.audio?.artist)
        val url = client.urls.single()
        assertTrue(url.contains("/rest/search3.view?"))
        assertTrue(url.contains("query=found"))
    }

    @Test
    fun readsStructuredLyricsWithLegacyFallback() = runBlocking {
        var response = ok(
            """
            {"status":"ok","lyricsList":{"structuredLyrics":[
              {"synced":false,"line":[{"value":"line one"},{"value":"line two"}]}
            ]}}
            """.trimIndent()
        )
        val client = FakeClient { response }
        val provider = NavidromeMediaSourceProvider(client)

        val structured = provider.lyrics(source(), MediaItemRef("navidrome-test", "tr-1"))
        assertIs<ProviderResult.Success<String?>>(structured)
        assertEquals("line one\nline two", structured.value)
        assertTrue(client.urls.single().contains("/rest/getLyricsBySongId.view?"))

        // 老服务端没有结构化歌词：退回到 getSong + getLyrics(artist, title)。 / Older servers fall back to getSong + getLyrics.
        val legacyClient = FakeClient { url ->
            when {
                url.contains("getLyricsBySongId.view") ->
                    ok("""{"status":"failed","error":{"code":70,"message":"not found"}}""")

                url.contains("getSong.view") ->
                    ok("""{"status":"ok","song":{"id":"tr-1","title":"Track One","artist":"Alpha"}}""")

                url.contains("getLyrics.view") ->
                    ok("""{"status":"ok","lyrics":{"value":"legacy lyric"}}""")

                else -> error("Unexpected $url")
            }
        }
        val legacyProvider = NavidromeMediaSourceProvider(legacyClient)
        val legacy = legacyProvider.lyrics(source(), MediaItemRef("navidrome-test", "tr-1"))
        assertIs<ProviderResult.Success<String?>>(legacy)
        assertEquals("legacy lyric", legacy.value)
        assertTrue(legacyClient.urls.any { it.contains("artist=Alpha") && it.contains("title=Track%20One") })
    }

    @Test
    fun formatsSyncedStructuredLyricsAsLrcAndPrefersSyncedEntry() = runBlocking {
        val response = ok(
            """
            {"status":"ok","lyricsList":{"structuredLyrics":[
              {"synced":false,"line":[{"value":"plain fallback"}]},
              {"synced":true,"offset":500,"line":[
                {"start":400,"value":"intro"},
                {"start":12500,"value":"line one"},
                {"start":12500,"value":"翻译一"},
                {"start":65005,"value":"line\ntwo"},
                {"start":70000,"value":"   "}
              ]},
              {"synced":true,"line":[{"start":1000,"value":"secondary copy"}]}
            ]}}
            """.trimIndent()
        )
        val provider = NavidromeMediaSourceProvider(FakeClient { response })

        val result = provider.lyrics(source(), MediaItemRef("navidrome-test", "tr-1"))
        assertIs<ProviderResult.Success<String?>>(result)
        assertEquals(
            "[00:00.000]intro\n[00:12.000]line one\n[00:12.000]翻译一\n[01:04.505]line two",
            result.value,
        )

        val negativeOffsetResponse = ok(
            """
            {"status":"ok","lyricsList":{"structuredLyrics":[
              {"synced":true,"line":[{"start":1000,"value":"   "}]},
              {"synced":true,"offset":-500,"line":[{"start":1000,"value":"delayed"}]}
            ]}}
            """.trimIndent()
        )
        val negativeProvider = NavidromeMediaSourceProvider(FakeClient { negativeOffsetResponse })
        val negativeResult = negativeProvider.lyrics(source(), MediaItemRef("navidrome-test", "tr-1"))
        assertIs<ProviderResult.Success<String?>>(negativeResult)
        assertEquals("[00:01.500]delayed", negativeResult.value)

        val untimedFallbackResponse = ok(
            """
            {"status":"ok","lyricsList":{"structuredLyrics":[
              {"synced":true,"line":[{"start":1000,"value":"   "}]},
              {"synced":false,"line":[{"value":"plain one"},{"value":"plain two"}]},
              {"synced":false,"line":[{"value":"duplicate plain"}]}
            ]}}
            """.trimIndent()
        )
        val plainProvider = NavidromeMediaSourceProvider(FakeClient { untimedFallbackResponse })
        val plainResult = plainProvider.lyrics(source(), MediaItemRef("navidrome-test", "tr-1"))
        assertIs<ProviderResult.Success<String?>>(plainResult)
        assertEquals("plain one\nplain two", plainResult.value)
    }

    @Test
    fun factoryDeclaresBrowsePlayAndArtworkWithItsOwnForm() {
        val factory = NavidromeMediaSourceProviderFactory {
            error("Descriptor lookup must not create an HTTP transport")
        }
        assertEquals("navidrome", factory.type)
        assertEquals(
            listOf("navidrome"),
            factory.descriptor.actions.map { it.id },
        )
        assertEquals("navidrome", factory.descriptor.actions.single().formId)
        assertTrue(factory.descriptor.capabilities.containsAll(NavidromeMediaSourceProvider.CAPABILITIES))
        assertFalse(factory.descriptor.capabilities.isEmpty())
    }
}
