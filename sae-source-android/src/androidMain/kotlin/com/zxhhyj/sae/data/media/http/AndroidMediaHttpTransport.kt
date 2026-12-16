package com.zxhhyj.sae.data.media.http

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.asSource
import kotlinx.io.buffered
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class AndroidMediaHttpTransport : MediaHttpTransport {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): MediaHttpResponse = withResponse(MediaHttpRequest(method, url, headers, body)) { response ->
        MediaHttpResponse(response.code, response.body?.string().orEmpty(), response.headers.toMultimap())
    }

    override suspend fun execute(
        request: MediaHttpRequest,
        responseSink: Sink,
        onProgress: (Float?) -> Unit,
    ): MediaHttpResponseInfo = withResponse(request) { response ->
        val body = response.body
        val total = body?.contentLength()?.takeIf { it >= 0L }
        var written = 0L
        fun report() = onProgress(total?.takeIf { it > 0L }?.let { (written.toDouble() / it).toFloat().coerceIn(0f, 1f) })
        report()
        body?.byteStream()?.asSource()?.buffered()?.use { input ->
            val buffer = Buffer()
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.readAtMostTo(buffer, 64 * 1024L)
                if (count < 0L) break
                if (count == 0L) continue
                responseSink.write(buffer, count)
                written += count
                report()
            }
        }
        currentCoroutineContext().ensureActive()
        MediaHttpResponseInfo(response.code, written, total, response.headers.toMultimap())
    }

    private suspend fun <T> withResponse(
        request: MediaHttpRequest,
        consume: suspend (Response) -> T,
    ): T = withContext(Dispatchers.IO) {
        val contentType = request.headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value
            ?: "application/xml; charset=utf-8"
        val requestBody = request.body?.toRequestBody(contentType.toMediaType())
        val outgoing = Request.Builder()
            .url(request.url)
            .method(request.method, requestBody)
            .apply {
                request.headers.forEach { (name, value) ->
                    if (requestBody == null || !name.equals("Content-Type", ignoreCase = true)) addHeader(name, value)
                }
            }
            .build()
        val transport = request.readTimeoutMs?.let {
            client.newBuilder().readTimeout(it, TimeUnit.MILLISECONDS).build()
        } ?: client
        val call = transport.newCall(outgoing)
        try {
            currentCoroutineContext().ensureActive()
            call.execute().use { response -> consume(response) }.also { currentCoroutineContext().ensureActive() }
        } catch (error: Throwable) {
            call.cancel()
            currentCoroutineContext().ensureActive()
            throw error
        }
    }
}
