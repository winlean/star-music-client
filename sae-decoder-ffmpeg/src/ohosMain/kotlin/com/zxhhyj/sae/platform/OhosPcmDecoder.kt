package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.AVFormatContext
import com.zxhhyj.ffmpeg.AudioDecoder
import com.zxhhyj.ffmpeg.FFmpeg
import com.zxhhyj.ffmpeg.FFmpegException
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.platform.audio.AudioDecoderInfo
import com.zxhhyj.sae.platform.audio.PcmF32Decoder
import com.zxhhyj.sae.platform.audio.PcmF32DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmFormat

class OhosAudioDecoderFactory : PcmF32DecoderFactory {
    override val available: Boolean get() = FFmpeg.available
    override val unavailableReason: String?
        get() = if (FFmpeg.available) null else FfmpegDecoderCatalog.UNAVAILABLE_REASON
    override val info: AudioDecoderInfo get() = FfmpegDecoderCatalog.info()

    override fun open(localPath: String): PcmF32Decoder? = open(localPath, sampleRate = 48_000)

    // 原生库缺失或 FFmpeg 打开失败时统一返回不可用，需兜住链接错误在内的所有 Throwable。
    // Missing native libraries or FFmpeg open failures must yield null, including linkage errors; catch every Throwable.
    @Suppress("level:noCatchThrowable")
    override fun open(localPath: String, sampleRate: Int?): PcmF32Decoder? = try {
        val context = FFmpeg.openInput(localPath)
        openFromContext(context, sampleRate)
    } catch (_: Throwable) {
        null
    }

    override fun open(input: MediaInput, sampleRate: Int?): PcmF32Decoder? = when (input) {
        is MediaInput.LocalFile -> open(input.path, sampleRate)
        is MediaInput.Stream -> openFfmpegStream(input)?.let { openFromContext(it, sampleRate) }
    }

    private fun openFromContext(context: AVFormatContext, sampleRate: Int?): PcmF32Decoder? {
        try {
            if (context.bestAudioStream == null) {
                context.close()
                return null
            }
            val gainDb = parseReplayGainDb(context)
            val decoder = context.openAudioDecoder(sampleRate = sampleRate ?: 0, channels = 2)
            return OhosPcmDecoder(context, decoder, gainDb)
        } catch (_: FFmpegException) {
            context.close()
            return null
        } catch (error: Throwable) {
            context.close()
            throw error
        }
    }

    private class OhosPcmDecoder(
        private val context: AVFormatContext,
        private val decoder: AudioDecoder,
        override val replayGainDb: Float?,
    ) : PcmF32Decoder {
        override val sourceInfo = context.audioSourceInfo()
        override val format: PcmFormat
            get() = PcmFormat(sampleRate = decoder.sampleRate, channels = decoder.channels)
        override val durationMs: Long
            get() = (context.durationUs ?: context.bestAudioStream?.let { context.stream(it).durationUs })?.div(1000) ?: 0L

        override fun read(target: FloatArray, maxFrames: Int): Int = decoder.read(target, maxFrames)

        override fun seek(positionMs: Long): Boolean = try {
            decoder.seek(positionMs * 1000)
            true
        } catch (_: Exception) {
            false
        }

        override fun close() {
            decoder.close()
            context.close()
        }
    }
}
