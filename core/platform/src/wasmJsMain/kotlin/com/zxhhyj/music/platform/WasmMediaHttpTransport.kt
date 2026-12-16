@file:OptIn(ExperimentalWasmJsInterop::class)

package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponse
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import kotlinx.coroutines.delay
import kotlinx.io.Sink
import kotlin.js.ExperimentalWasmJsInterop

/**
 * 基于浏览器 `fetch` 的传输层。
 *
 * `fetch` 是异步的，而 Kotlin/Wasm 里没法直接 await 一个 Promise，所以这里沿用
 * sql.js 桥接的做法：JS 侧把整个响应体读进内存并置状态位，Kotlin 侧轮询状态后
 * 分块取回写入 [Sink]。
 *
 * 代价是响应体整体驻留内存——对小型 HTTP 请求无所谓，对大文件下载不合适，
 * 但 wasm 端本来也不做本地缓存。
 */
public class WasmMediaHttpTransport : MediaHttpTransport {

    override suspend fun execute(
        request: MediaHttpRequest,
        responseSink: Sink,
        onProgress: (Float?) -> Unit,
    ): MediaHttpResponseInfo {
        return fetch(request.method, request.url, request.headers, request.body,
            request.readTimeoutMs?.takeIf { it > 0 } ?: DEFAULT_TIMEOUT_MS) { handle ->
            val length = jsFetchLength(handle)
            var offset = 0
            while (offset < length) {
                val chunkSize = minOf(CHUNK_SIZE, length - offset)
                val chunk = jsFetchChunk(handle, offset, chunkSize)
                responseSink.write(ByteArray(chunk.length) { chunk[it].code.toByte() })
                offset += chunkSize
            }
            onProgress(1f)
            MediaHttpResponseInfo(
                status = jsFetchStatus(handle),
                bytesReceived = length.toLong(),
                contentLength = length.toLong(),
                headers = decodeHeaders(jsFetchHeaders(handle)),
            )
        }
    }

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): MediaHttpResponse {
        return fetch(method, url, headers, body, DEFAULT_TIMEOUT_MS) { handle ->
            val length = jsFetchLength(handle)
            val text = if (length == 0) "" else jsFetchChunk(handle, 0, length).let { chunk ->
                ByteArray(chunk.length) { chunk[it].code.toByte() }.decodeToString()
            }
            MediaHttpResponse(jsFetchStatus(handle), text, decodeHeaders(jsFetchHeaders(handle)))
        }
    }

    private suspend fun <T> fetch(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        timeout: Long,
        consume: (Int) -> T,
    ): T {
        val handle = nextHandle++
        try {
            jsFetchStart(handle, method, url, encodeHeaders(headers), body)
            var waited = 0L
            while (jsFetchState(handle) == 0) {
                if (waited > timeout) error("请求超时：$url")
                delay(10)
                waited += 10
            }
            if (jsFetchState(handle) == 2) error("请求失败：$url → ${jsFetchError(handle)}")
            return consume(handle)
        } finally {
            jsFetchDispose(handle)
        }
    }

    private var nextHandle: Int = 0

    private companion object {
        const val CHUNK_SIZE: Int = 16 * 1024
        const val DEFAULT_TIMEOUT_MS: Long = 60_000
    }
}

/** 请求头编码成 `k1:v1\u0001k2:v2`；响应头反向。 */
private fun encodeHeaders(headers: Map<String, String>): String =
    headers.entries.joinToString("\u0001") { "${it.key}:${it.value}" }

private fun decodeHeaders(encoded: String): Map<String, List<String>> {
    if (encoded.isEmpty()) return emptyMap()
    val result = mutableMapOf<String, MutableList<String>>()
    encoded.split('\u0001').forEach { entry ->
        val name = entry.substringBefore(':', missingDelimiterValue = "")
        val value = entry.substringAfter(':', missingDelimiterValue = "")
        if (name.isNotEmpty()) result.getOrPut(name) { mutableListOf() } += value
    }
    return result
}

// ---- JS 侧 ----

@JsFun("""(h, method, url, headers, body) => {
  globalThis.__smHttp = globalThis.__smHttp || new Map();
  const controller = new AbortController();
  const e = { state: 0, status: 0, bytes: null, headers: '', error: '', controller };
  globalThis.__smHttp.set(h, e);
  const init = { method: method, headers: {}, signal: controller.signal };
  if (headers) headers.split('\u0001').forEach((kv) => {
    const i = kv.indexOf(':');
    if (i > 0) init.headers[kv.slice(0, i)] = kv.slice(i + 1);
  });
  if (body !== null && body !== undefined && body !== '') init.body = body;
  if (new URL(url, window.location.href).pathname.startsWith('/api/v1/')) {
    init.redirect = 'error';
    init.credentials = 'omit';
  }
  fetch(url, init)
    .then(async (r) => {
      const buf = await r.arrayBuffer();
      e.bytes = new Uint8Array(buf);
      e.status = r.status;
      const parts = [];
      r.headers.forEach((v, k) => parts.push(k + ':' + v));
      e.headers = parts.join('\u0001');
      e.state = 1;
    })
    .catch((err) => { e.state = 2; e.error = String(err); });
}""")
private external fun jsFetchStart(h: Int, method: String, url: String, headers: String, body: String?)

@JsFun("(h) => globalThis.__smHttp.get(h).state")
private external fun jsFetchState(h: Int): Int

@JsFun("(h) => globalThis.__smHttp.get(h).error")
private external fun jsFetchError(h: Int): String

@JsFun("(h) => globalThis.__smHttp.get(h).status")
private external fun jsFetchStatus(h: Int): Int

@JsFun("(h) => globalThis.__smHttp.get(h).headers")
private external fun jsFetchHeaders(h: Int): String

@JsFun("(h) => globalThis.__smHttp.get(h).bytes.length")
private external fun jsFetchLength(h: Int): Int

@JsFun("""(h, off, len) => {
  const b = globalThis.__smHttp.get(h).bytes;
  const end = Math.min(off + len, b.length);
  let s = '';
  for (let i = off; i < end; i++) s += String.fromCharCode(b[i]);
  return s;
}""")
private external fun jsFetchChunk(h: Int, off: Int, len: Int): String

@JsFun("(h) => { const e = globalThis.__smHttp?.get(h); if (e) { e.controller.abort(); globalThis.__smHttp.delete(h); } }")
private external fun jsFetchDispose(h: Int)
