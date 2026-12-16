package com.zxhhyj.sae.domain.model.media

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 媒体条目内联歌词的编解码。
 *
 * 这里只保留**表示层**的约定：`extraJson` 里 `starMusic.embeddedLyrics` 这个命名空间的读与写。
 * 它属于 `MediaItem` 自身的数据格式，所以留在模型内核。
 * 音轨归一化属于 :sae:source；应用展示转换与刷新元数据合并策略由 core 持有。
 * Inline-lyrics codec. The source adapter normalizes track records; display conversion and
 * application-specific refresh policy stay in core.
 */
private const val EMBEDDED_LYRICS_EXTRA_KEY = "starMusic.embeddedLyrics"

/** 用内联歌词构造 `extraJson`；与服务端和索引无关，只是条目自身的编码方式。 / Build `extraJson` carrying inline lyrics. */
fun embeddedLyricsExtras(lyrics: String): String =
    JsonObject(mapOf(EMBEDDED_LYRICS_EXTRA_KEY to JsonPrimitive(lyrics))).toString()

/** 兼容旧扩展或损坏 JSON，只接受命名空间中的字符串。 / Tolerate legacy or malformed extras and accept only a namespaced string. */
fun String?.embeddedLyricsOrNull(): String? {
    if (this == null) return null
    val extras = try {
        Json.parseToJsonElement(this) as? JsonObject
    } catch (_: SerializationException) {
        return null
    }
    val lyrics = extras?.get(EMBEDDED_LYRICS_EXTRA_KEY) as? JsonPrimitive ?: return null
    return lyrics.takeIf { it.isString }?.content
}

/** 写入内联歌词，保留其它命名空间的扩展。 / Write inline lyrics while preserving extras from other namespaces. */
fun String?.withEmbeddedLyrics(lyrics: String): String {
    val extras = try {
        Json.parseToJsonElement(this ?: "{}") as? JsonObject
    } catch (_: SerializationException) {
        null
    }
    val fields = extras?.toMutableMap() ?: mutableMapOf()
    fields[EMBEDDED_LYRICS_EXTRA_KEY] = JsonPrimitive(lyrics)
    return JsonObject(fields).toString()
}
