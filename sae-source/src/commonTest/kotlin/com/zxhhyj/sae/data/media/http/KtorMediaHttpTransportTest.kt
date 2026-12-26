package com.zxhhyj.sae.data.media.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KtorMediaHttpTransportTest {

    private fun TestScope.mockClient(
        configure: io.ktor.client.HttpClientConfig<*>.() -> Unit = {
            expectSuccess = false
        },
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): HttpClient {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler(handler)
        }
        return HttpClient(engine, configure)
    }

    @Test
    fun streamsResponseWithHeadersLengthAndProgress() = runTest {
        val payload = "hello streaming world".encodeToByteArray()
        val client = mockClient(
            configure = {
                expectSuccess = false
                install(HttpTimeout) {
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                }
            },
        ) { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("Bearer token", request.headers[HttpHeaders.Authorization])
            respond(
                content = ByteReadChannel(payload),
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentLength to listOf(payload.size.toString()),
                    "X-Test" to listOf("one", "two"),
                ),
            )
        }
        val transport = KtorMediaHttpTransport(client)
        val sink = Buffer()
        val progress = mutableListOf<Float?>()

        val info = transport.execute(
            MediaHttpRequest(
                method = "GET",
                url = "https://example.com/audio.flac",
                headers = mapOf("Authorization" to "Bearer token"),
            ),
            sink,
        ) { progress += it }

        assertEquals(200, info.status)
        assertEquals(payload.size.toLong(), info.bytesReceived)
        assertEquals(payload.size.toLong(), info.contentLength)
        assertEquals(listOf("one", "two"), info.headers["X-Test"])
        assertContentEquals(payload, sink.readByteArray())
        assertEquals(0f, progress.first())
        assertEquals(1f, progress.last())
        client.close()
    }

    @Test
    fun sendsJsonBodyWithoutDuplicateContentTypeHeader() = runTest {
        var seenContentType: ContentType? = null
        var seenBody: String? = null
        var headerCount = 0
        val client = mockClient { request ->
            val body = request.body as TextContent
            seenContentType = body.contentType
            seenBody = body.text
            headerCount = request.headers.getAll(HttpHeaders.ContentType).orEmpty().size
            respond(
                content = """{"ok":true}""",
                status = HttpStatusCode.Created,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val transport = KtorMediaHttpTransport(client)

        val response = transport.request(
            method = "POST",
            url = "https://example.com/api/v1/auth/login",
            headers = mapOf("content-type" to "application/json; charset=utf-8"),
            body = """{"email":"a@b.com"}""",
        )

        assertEquals(201, response.status)
        assertEquals("""{"ok":true}""", response.body)
        assertEquals(ContentType.Application.Json.withParameter("charset", "utf-8"), seenContentType)
        assertEquals("""{"email":"a@b.com"}""", seenBody)
        assertEquals(0, headerCount)
        client.close()
    }

    @Test
    fun supportsCustomMethodAndDefaultBodyContentType() = runTest {
        var seenMethod: HttpMethod? = null
        var seenContentType: ContentType? = null
        val client = mockClient { request ->
            seenMethod = request.method
            seenContentType = (request.body as TextContent).contentType
            respond(content = "<multistatus/>", status = HttpStatusCode.MultiStatus)
        }
        val transport = KtorMediaHttpTransport(client)

        val response = transport.request(
            method = "PROPFIND",
            url = "https://example.com/dav/",
            headers = mapOf("Depth" to "1"),
            body = "<propfind/>",
        )

        assertEquals(HttpMethod.parse("PROPFIND"), seenMethod)
        assertEquals(ContentType.Application.Xml.withParameter("charset", "utf-8"), seenContentType)
        assertEquals(207, response.status)
        assertEquals("<multistatus/>", response.body)
        client.close()
    }

    @Test
    fun returnsNon2xxStatusAndInvokesConfigureHook() = runTest {
        var configuredUrl: String? = null
        val client = mockClient {
            respond(content = "denied", status = HttpStatusCode.Unauthorized)
        }
        val transport = KtorMediaHttpTransport(client) { request ->
            configuredUrl = request.url
        }

        val response = transport.request("GET", "https://example.com/api/v1/quota")

        assertEquals("https://example.com/api/v1/quota", configuredUrl)
        assertEquals(401, response.status)
        assertEquals("denied", response.body)
        client.close()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun stalledReadTimesOutAsIoException() = runTest {
        val client = mockClient(
            configure = {
                expectSuccess = false
                install(HttpTimeout)
            },
        ) {
            val channel = io.ktor.utils.io.ByteChannel(autoFlush = true)
            backgroundScope.launch {
                channel.writeFully(byteArrayOf(1, 2, 3))
                awaitCancellation()
            }
            respond(content = channel, status = HttpStatusCode.OK)
        }
        val transport = KtorMediaHttpTransport(client)
        val sink = Buffer()
        val deferred = CompletableDeferred<Throwable?>()

        launch {
            val thrown = try {
                transport.execute(
                    MediaHttpRequest("GET", "https://example.com/slow", readTimeoutMs = 500L),
                    sink,
                )
                null
            } catch (e: CancellationException) {
                throw e
            } catch (error: Throwable) {
                error
            }
            deferred.complete(thrown)
        }

        runCurrent()
        advanceTimeBy(600L)
        runCurrent()

        val error = deferred.await()
        assertTrue(error is IOException, "Expected IOException, got $error")
        assertTrue(error.message.orEmpty().contains("timed out"))
        client.close()
    }

    @Test
    fun cancellationIsPropagatedAsCancellationException() = runTest {
        val started = CompletableDeferred<Unit>()
        val client = mockClient(
            configure = {
                expectSuccess = false
                install(HttpTimeout)
            },
        ) {
            val channel = io.ktor.utils.io.ByteChannel(autoFlush = true)
            backgroundScope.launch {
                started.complete(Unit)
                awaitCancellation()
            }
            respond(content = channel, status = HttpStatusCode.OK)
        }
        val transport = KtorMediaHttpTransport(client)
        var outcome: Throwable? = null
        val job = launch {
            try {
                transport.execute(
                    MediaHttpRequest("GET", "https://example.com/cancel", readTimeoutMs = 10_000L),
                    Buffer(),
                )
            } catch (error: Throwable) {
                outcome = error
                throw error
            }
        }

        started.await()
        job.cancel()
        job.join()

        assertTrue(outcome is CancellationException, "Expected CancellationException, got $outcome")
        client.close()
    }
}
