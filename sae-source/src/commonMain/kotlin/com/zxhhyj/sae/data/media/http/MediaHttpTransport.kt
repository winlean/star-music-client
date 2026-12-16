package com.zxhhyj.sae.data.media.http

import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.readByteArray

data class MediaHttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val readTimeoutMs: Long? = null,
)

data class MediaHttpResponseInfo(
    val status: Int,
    val bytesReceived: Long,
    val contentLength: Long? = null,
    val headers: Map<String, List<String>> = emptyMap(),
)

data class MediaHttpResponse(
    val status: Int,
    val body: String,
    val headers: Map<String, List<String>> = emptyMap(),
)

interface MediaHttpTransport {
    /** Streams response bytes to the caller-owned sink, which is not closed by the transport. */
    suspend fun execute(
        request: MediaHttpRequest,
        responseSink: Sink,
        onProgress: (Float?) -> Unit = {},
    ): MediaHttpResponseInfo

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
    ): MediaHttpResponse {
        val buffer = Buffer()
        val response = execute(MediaHttpRequest(method, url, headers, body), buffer)
        return MediaHttpResponse(response.status, buffer.readByteArray().decodeToString(), response.headers)
    }
}
