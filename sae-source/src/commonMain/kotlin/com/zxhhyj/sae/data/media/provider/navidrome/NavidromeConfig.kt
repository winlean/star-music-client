package com.zxhhyj.sae.data.media.provider.navidrome

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** 媒体源类型标识；provider、界面与配置共用同一份字符串。 / Media source type shared by provider, UI and config. */
const val NAVIDROME_PROVIDER_TYPE: String = "navidrome"

/** Subsonic 协议版本；Navidrome 按它决定响应字段。 / Subsonic API version that decides the response shape. */
const val NAVIDROME_API_VERSION: String = "1.16.1"

/** 客户端标识，服务端日志与统计用。 / Client identifier used by server logs and statistics. */
const val NAVIDROME_CLIENT_NAME: String = "StarMusic"

/**
 * 一个 Navidrome（Subsonic 协议）服务端的连接配置。
 *
 * 配置类放在 `:sae-source` 而不是 provider 模块：添加来源的表单在所有端都要能序列化配置，
 * 而真正发请求的 provider 只编进原生端（浏览器端不注册 Navidrome 来源）。
 * The config lives in the shared source module because every client serializes it, while the
 * HTTP provider itself is only compiled into the native clients.
 */
@Serializable
data class NavidromeConfig(
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
)

/** 序列化到媒体源 config；凭据留在同一份配置里。 / Serialize into the media source config. */
fun NavidromeConfig.toJson(): JsonObject = buildJsonObject {
    put("baseUrl", baseUrl)
    put("username", username)
    put("password", password)
}

/** 解析媒体源配置；缺少服务器地址视为无效。 / Parse a media source config; a missing base URL is invalid. */
fun parseNavidromeConfig(json: JsonObject): NavidromeConfig? = runCatching {
    NavidromeConfig(
        baseUrl = json["baseUrl"]?.jsonPrimitive?.content.orEmpty(),
        username = json["username"]?.jsonPrimitive?.content.orEmpty(),
        password = json["password"]?.jsonPrimitive?.content.orEmpty(),
    )
}.getOrNull()?.takeIf { it.baseUrl.isNotBlank() }

/** API 根地址；接受裸域名、带尾斜杠或已含 `/rest` 的地址。 / API root; accepts an origin, a trailing slash, or an address already ending with /rest. */
fun NavidromeConfig.apiBase(): String {
    val trimmed = baseUrl.trim().trimEnd('/')
    val withRest = if (trimmed.endsWith("/rest", ignoreCase = true)) trimmed else "$trimmed/rest"
    // Navidrome 可以挂在子路径下（如 https://host/navidrome）；这里只补 /rest，不重写用户填的路径。
    // Navidrome may be mounted under a sub-path; append /rest without rewriting the user's path.
    return withRest
}

/**
 * 鉴权与协议参数。
 *
 * 使用 `p=enc:<hex>` 而非 `t=md5(password+salt)`：两者都要靠 HTTPS 保护，
 * 但前者不需要在 commonMain 里带一份 MD5 实现。
 * Auth and protocol params. `p=enc:<hex>` avoids shipping an MD5 implementation in commonMain;
 * both forms rely on HTTPS.
 */
fun NavidromeConfig.authParams(): List<Pair<String, String>> = listOf(
    "u" to username,
    "p" to "enc:" + hexEncode(password.encodeToByteArray()),
    "v" to NAVIDROME_API_VERSION,
    "c" to NAVIDROME_CLIENT_NAME,
    "f" to "json",
)

/** 构造一个 REST 端点 URL，所有取值按 query 规则编码。 / Build an endpoint URL with every query value percent-encoded. */
fun navidromeUrl(
    config: NavidromeConfig,
    endpoint: String,
    params: List<Pair<String, String>> = emptyList(),
): String {
    val query = (config.authParams() + params).joinToString("&") { (name, value) ->
        encodeQueryValue(name) + "=" + encodeQueryValue(value)
    }
    return config.apiBase() + "/" + endpoint + "?" + query
}

/** 小写十六进制编码；`p=enc:` 要求 UTF-8 字节的 hex。 / Lowercase hex encoding of UTF-8 bytes for `p=enc:`. */
internal fun hexEncode(bytes: ByteArray): String = buildString(bytes.size * 2) {
    bytes.forEach { byte ->
        val value = byte.toInt() and 0xFF
        append(HEX_DIGITS[value ushr 4])
        append(HEX_DIGITS[value and 0x0F])
    }
}

/** RFC 3986 的 query 编码；空格编码为 %20 而不是 +。 / RFC 3986 query encoding with %20 for spaces instead of +. */
fun encodeQueryValue(value: String): String = buildString {
    value.encodeToByteArray().forEach { byte ->
        val code = byte.toInt() and 0xFF
        val char = code.toChar()
        if (char.isAsciiUnreserved()) {
            append(char)
        } else {
            append('%')
            append(HEX_DIGITS[code ushr 4].uppercaseChar())
            append(HEX_DIGITS[code and 0x0F].uppercaseChar())
        }
    }
}

private const val HEX_DIGITS: String = "0123456789abcdef"

private fun Char.isAsciiUnreserved(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' ||
        this == '-' || this == '_' || this == '.' || this == '~'
