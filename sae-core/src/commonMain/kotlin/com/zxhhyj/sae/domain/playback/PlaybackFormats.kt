package com.zxhhyj.sae.domain.playback

/**
 * 客户端可播放的音频格式能力表。
 *
 * 与 FFmpeg 原生构建启用的 demuxer/decoder 保持一致；选择器过滤、本地扫描和播放校验
 * 都使用这一份表，避免把实际不能播放的格式暴露成“系统缺少解码器”。
 * Keep this list aligned with the enabled demuxers/decoders in the FFmpeg native build.
 */
object PlaybackFormats {
    private data class Format(
        val suffixes: List<String>,
        val mimeTypes: List<String>,
    )

    private val formats = listOf(
        Format(listOf("mp3"), listOf("audio/mpeg", "audio/mp3", "audio/mpeg3")),
        Format(listOf("m4a"), listOf("audio/mp4", "audio/x-m4a", "audio/m4a")),
        Format(listOf("aac"), listOf("audio/aac", "audio/aacp")),
        Format(listOf("flac"), listOf("audio/flac", "audio/x-flac")),
        Format(listOf("wav"), listOf("audio/wav", "audio/x-wav", "audio/wave")),
        Format(listOf("ogg"), listOf("audio/ogg")),
        Format(listOf("opus"), listOf("audio/opus")),
        Format(listOf("aiff", "aif"), listOf("audio/aiff", "audio/x-aiff")),
        Format(listOf("mka"), listOf("audio/x-matroska", "audio/matroska")),
    )

    private val suffixSet = formats.flatMap { it.suffixes }.toSet()
    private val mimeTypeSet = formats.flatMap { it.mimeTypes }.toSet()

    val supportedSuffixes: List<String> = formats.flatMap { it.suffixes }.distinct()
    val supportedMimeTypes: List<String> = formats.flatMap { it.mimeTypes }.distinct()

    fun supportsFileName(fileName: String): Boolean {
        val name = fileName.substringBefore('?').substringBefore('#')
            .substringAfterLast('/').substringAfterLast('\\')
        val suffix = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return suffix.isNotEmpty() && suffix in suffixSet
    }

    fun supportsMimeType(mimeType: String?): Boolean =
        mimeType?.substringBefore(';')?.trim()?.lowercase() in mimeTypeSet
}
