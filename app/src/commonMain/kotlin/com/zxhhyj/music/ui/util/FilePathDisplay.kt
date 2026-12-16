package com.zxhhyj.music.ui.util

/**
 * 把媒体条目的原始路径转成可读文本：去掉 query/fragment，并按 UTF-8 解码 URL 百分号转义。
 *
 * 远程来源的 itemKey 可能是带百分号转义的 URL（如 `%E5%B0%81%E8%8C%97`），直接展示会像乱码；
 * 本地路径没有 `%` 时原样返回。只用于展示，不参与任何文件访问。
 * Turns a raw media key into readable text: strips query/fragment and percent-decodes it as UTF-8.
 * Remote keys may be percent-encoded URLs and look garbled when shown raw; local paths without
 * `%` are returned unchanged. Display only; never used for file access.
 */
fun displayFilePath(raw: String): String {
    if (raw.isBlank()) return raw
    val trimmed = raw.substringBefore('?').substringBefore('#')
    if ('%' !in trimmed) return trimmed
    return percentDecode(trimmed)
}

private fun percentDecode(value: String): String {
    val out = StringBuilder(value.length)
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 2 < value.length) {
            val bytes = ArrayList<Byte>(4)
            var cursor = index
            while (cursor + 2 < value.length && value[cursor] == '%') {
                val hex = value.substring(cursor + 1, cursor + 3).toIntOrNull(16) ?: break
                bytes += hex.toByte()
                cursor += 3
            }
            if (bytes.isNotEmpty()) {
                out.append(bytes.toByteArray().decodeToString())
                index = cursor
                continue
            }
        }
        out.append(char)
        index += 1
    }
    return out.toString()
}
