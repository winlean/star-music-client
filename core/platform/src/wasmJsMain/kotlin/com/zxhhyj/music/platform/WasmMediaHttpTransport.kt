@file:OptIn(ExperimentalWasmJsInterop::class)

package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.http.DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS
import com.zxhhyj.sae.data.media.http.KtorMediaHttpTransport
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.http.createMediaHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import io.ktor.client.fetchOptions
import io.ktor.client.plugins.timeout
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.toJsString

/** 创建浏览器端共享的 Ktor Fetch 客户端。 */
fun createWasmKtorHttpClient(): HttpClient = createMediaHttpClient(Js)

/**
 * 基于 Ktor Fetch (`Js`) 引擎的浏览器传输层。
 *
 * 对 `/api/v1/` 路径保持与原手写 `fetch` 实现相同的安全约束：禁止重定向并省略浏览器 Cookie。
 */
fun createWasmMediaHttpTransport(
    client: HttpClient = createWasmKtorHttpClient(),
): MediaHttpTransport = KtorMediaHttpTransport(
    client = client,
    configureRequest = { request ->
        val timeoutMs = request.readTimeoutMs?.takeIf { it > 0L } ?: DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS
        timeout {
            requestTimeoutMillis = timeoutMs
        }
        if (isApiV1Path(request.url)) {
            fetchOptions {
                redirect = "error".toJsString()
                credentials = "omit".toJsString()
            }
        }
    },
)

@JsFun("""(url) => {
  try {
    return new URL(url, window.location.href).pathname.startsWith('/api/v1/');
  } catch (_) {
    return false;
  }
}""")
private external fun isApiV1Path(url: String): Boolean
