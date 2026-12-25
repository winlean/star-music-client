package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.AVDataSource
import com.zxhhyj.ffmpeg.AVFormatContext
import com.zxhhyj.ffmpeg.FFmpeg
import com.zxhhyj.ffmpeg.FFmpegException
import com.zxhhyj.sae.data.media.MediaByteStream
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.platform.audio.ReplayGainParser

internal fun MediaByteStream.toAvDataSource(): AVDataSource = object : AVDataSource {
    override val size: Long? get() = this@toAvDataSource.size
    override val seekable: Boolean get() = this@toAvDataSource.seekable
    override fun readAt(offset: Long, buffer: ByteArray, length: Int): Int =
        this@toAvDataSource.readAt(offset, buffer, length)
    override fun close() = this@toAvDataSource.close()
}

/**
 * Opens [input] with FFmpeg, transferring stream ownership to FFmpeg (which closes it on failure).
 * Returns null only for FFmpeg/format failures; non-FFmpeg exceptions (cancellation, HTTP status,
 * I/O errors) propagate so playback retry and auth refresh remain intact.
 */
internal fun openFfmpegStream(input: MediaInput.Stream): AVFormatContext? {
    if (!FFmpeg.available) {
        input.close()
        return null
    }
    return try {
        FFmpeg.openInput(input.stream.toAvDataSource(), hint = input.hint)
    } catch (_: FFmpegException) {
        null
    }
}

/** 读取容器级与最佳音频流级 ReplayGain / R128 标签（音频流不含 AV_DISPOSITION_ATTACHED_PIC 封面）。 */
internal fun parseReplayGainDb(context: AVFormatContext): Float? = runCatching {
    val streamMetadata = context.bestAudioStream
        ?.let { runCatching { context.stream(it).metadata }.getOrNull() }
        .orEmpty()
    ReplayGainParser.parseDb(context.metadata, streamMetadata)
}.getOrNull()
