package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.AVFormatContext
import com.zxhhyj.ffmpeg.AudioDecoder
import com.zxhhyj.ffmpeg.FFmpeg
import com.zxhhyj.sae.platform.audio.PcmF32Decoder
import com.zxhhyj.sae.platform.audio.PcmF32DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmFormat

class OhosAudioDecoderFactory : PcmF32DecoderFactory {
    override val available: Boolean get() = FFmpeg.available
    override val unavailableReason: String?
        get() = if (FFmpeg.available) null else "FFmpeg native backend unavailable"

    override fun open(localPath: String): PcmF32Decoder? = try {
        val context = FFmpeg.openInput(localPath)
        try {
            val decoder = context.openAudioDecoder(sampleRate = 48_000, channels = 2)
            OhosPcmDecoder(context, decoder)
        } catch (error: Throwable) {
            context.close()
            throw error
        }
    } catch (_: Throwable) {
        null
    }

    private class OhosPcmDecoder(
        private val context: AVFormatContext,
        private val decoder: AudioDecoder,
    ) : PcmF32Decoder {
        override val format: PcmFormat
            get() = PcmFormat(sampleRate = decoder.sampleRate, channels = decoder.channels)
        override val durationMs: Long
            get() = (context.durationUs ?: context.bestAudioStream?.let { context.stream(it).durationUs })?.div(1000) ?: 0L

        override fun read(target: FloatArray, maxFrames: Int): Int = decoder.read(target, maxFrames)

        override fun seek(positionMs: Long): Boolean = try {
            decoder.seek(positionMs * 1000)
            true
        } catch (_: Throwable) {
            false
        }

        override fun close() {
            decoder.close()
            context.close()
        }
    }
}
