package com.zxhhyj.music.data.settings

import kotlinx.serialization.json.Json

/**
 * 设置项使用的 JSON 编解码器。
 * JSON codec used by settings entries.
 */
val settingsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}
