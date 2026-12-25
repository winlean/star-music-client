package com.zxhhyj.sae.data.media.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.contentLength
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import kotlinx.io.Sink

const val DEFAULT_MEDIA_HTTP_CONNECT_TIMEOUT_MS: Long = 15_000L
const val DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS: Long = 90_000L

private const val DEFAULT_BODY_CONTENT_TYPE = "application/xml; charset=utf-8"
private const val STREAM_BUFFER_BYTES = 64 * 1024

/**
 * Shared Ktor client configuration used by all platforms (OkHttp on Android, Curl on OHOS,
 * Fetch/JS on Web). Keeps non-2xx responses as values so callers map HTTP statuses explicitly.
 */
fun <T : HttpClientEngineConfig> createMediaHttpClient(
    engineFactory: HttpClientEngineFactory<T>,
    configureEngine: T.() -> Unit = {},
): HttpClient = HttpClient(engineFactory) {
    expectSuccess = false
    followRedirects = true
    install(HttpTimeout) {
        connectTimeoutMillis = DEFAULT_MEDIA_HTTP_CONNECT_TIMEOUT_MS
        socketTimeoutMillis = DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS
        requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
    }
    engine(configureEngine)
}

/**
 * Unified [MediaHttpTransport] backed by Ktor [HttpClient].
 *
 * Streams response bytes into the caller-owned [Sink] with cancellation and per-read idle timeout
 * enforcement across all engines (including engines that lack native socket read timeouts).
 */
class KtorMediaHttpTransport(
    private val client: HttpClient,
    private val ioDispatcher: CoroutineDispatcher? = null,
    private val configureRequest: HttpRequestBuilder.(MediaHttpRequest) -> Unit = {},
) : MediaHttpTransport {

    override suspend fun execute(
        request: MediaHttpRequest,
        responseSink: Sink,
        onProgress: (Float?) -> Unit,
    ): MediaHttpResponseInfo {
        val run: suspend () -> MediaHttpResponseInfo = {
            executeStreaming(request, responseSink, onProgress)
        }
        return if (ioDispatcher != null) withContext(ioDispatcher) { run() } else run()
    }

    private suspend fun executeStreaming(
        request: MediaHttpRequest,
        responseSink: Sink,
        onProgress: (Float?) -> Unit,
    ): MediaHttpResponseInfo {
        val readTimeoutMs = request.readTimeoutMs?.takeIf { it > 0L } ?: DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS
        val builder = HttpRequestBuilder().apply {
            method = HttpMethod.parse(request.method)
            url(request.url)
            val contentTypeHeader = request.headers.entries
                .firstOrNull { it.key.equals(HttpHeaders.ContentType, ignoreCase = true) }
                ?.value
            request.headers.forEach { (name, value) ->
                if (request.body == null || !name.equals(HttpHeaders.ContentType, ignoreCase = true)) {
                    headers.append(name, value)
                }
            }
            request.body?.let { body ->
                val mediaType = ContentType.parse(contentTypeHeader ?: DEFAULT_BODY_CONTENT_TYPE)
                setBody(TextContent(body, mediaType))
            }
            timeout {
                connectTimeoutMillis = DEFAULT_MEDIA_HTTP_CONNECT_TIMEOUT_MS
                socketTimeoutMillis = readTimeoutMs
            }
            configureRequest(this, request)
        }
        currentCoroutineContext().ensureActive()
        return client.prepareRequest(builder).execute { response ->
            val total = response.contentLength()?.takeIf { it >= 0L }
            var written = 0L
            fun report() {
                onProgress(total?.takeIf { it > 0L }?.let { (written.toDouble() / it).toFloat().coerceIn(0f, 1f) })
            }
            report()
            val channel = response.bodyAsChannel()
            val chunk = ByteArray(STREAM_BUFFER_BYTES)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = readChunk(channel, chunk, readTimeoutMs)
                if (count < 0) break
                if (count == 0) continue
                responseSink.write(chunk, 0, count)
                written += count
                report()
            }
            currentCoroutineContext().ensureActive()
            MediaHttpResponseInfo(
                status = response.status.value,
                bytesReceived = written,
                contentLength = total,
                headers = response.headers.entries().associate { (key, values) -> key to values },
            )
        }
    }

    private suspend fun readChunk(
        channel: ByteReadChannel,
        buffer: ByteArray,
        readTimeoutMs: Long,
    ): Int {
        val callerContext = currentCoroutineContext()
        return try {
            withTimeout(readTimeoutMs) {
                channel.readAvailable(buffer, 0, buffer.size)
            }
        } catch (timeout: TimeoutCancellationException) {
            callerContext.ensureActive()
            throw IOException("HTTP read timed out after ${readTimeoutMs}ms", timeout)
        }
    }
}
