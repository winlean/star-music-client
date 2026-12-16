package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.http.MediaHttpResponse
import kotlinx.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * HarmonyOS 的控制面 JSON HTTP。
 *
 * Network Kit 的稳定 C API 不能携带请求体，登录/刷新/曲库这些 JSON 接口只能走 ArkTS 的
 * `@kit.NetworkKit`。桥本身与本地媒体选择共用一条 napi 请求/应答通道（op=`http`）。
 */
internal object OhosJsonHttp {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    @Serializable
    private data class Payload(
        val op: String = "http",
        val method: String,
        val url: String,
        val headers: Map<String, String> = emptyMap(),
        val body: String? = null,
    )

    @Serializable
    private data class Reply(
        val status: String = "failed",
        val httpCode: Int = 0,
        val body: String = "",
        val message: String? = null,
    )

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String,
    ): MediaHttpResponse {
        val payload = json.encodeToString(
            Payload.serializer(),
            Payload(method = method, url = url, headers = headers, body = body),
        )
        val raw = OhosMediaBridge.call(payload)
            ?: throw IOException("HarmonyOS JSON HTTP bridge is unavailable")
        val reply = runCatching { json.decodeFromString(Reply.serializer(), raw) }.getOrNull()
            ?: throw IOException("HarmonyOS JSON HTTP bridge returned a malformed payload")
        if (reply.status != "ok") {
            throw IOException(reply.message ?: "HarmonyOS JSON HTTP request failed")
        }
        return MediaHttpResponse(status = reply.httpCode, body = reply.body)
    }
}
