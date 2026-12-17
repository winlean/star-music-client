package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.AVFormatContext
import com.zxhhyj.ffmpeg.AudioDecoder
import com.zxhhyj.ffmpeg.FFmpeg
import com.zxhhyj.sae.platform.audio.Pcm16Decoder
import com.zxhhyj.sae.platform.audio.Pcm16DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmFormat

class FfmpegAudioDecoderFactory : Pcm16DecoderFactory {
    override val available: Boolean get() = FFmpeg.available
    override val unavailableReason: String?
        get() = if (FFmpeg.available) null else "FFmpeg native backend unavailable"

    override fun open(localPath: String): Pcm16Decoder? = try {
        val context = FFmpeg.openInput(localPath)
        try {
            val decoder = context.openAudioDecoder(sampleRate = 44_100, channels = 2)
            FfmpegPcm16Decoder(context, decoder)
        } catch (error: Throwable) {
            context.close()
            throw error
        }
    } catch (_: Throwable) {
        null
    }

    private class FfmpegPcm16Decoder(
        private val context: AVFormatContext,
        private val decoder: AudioDecoder,
    ) : Pcm16Decoder {
        private var floatBuffer = FloatArray(0)
        private val channels = decoder.channels

        override val format: PcmFormat
            get() = PcmFormat(sampleRate = decoder.sampleRate, channels = channels)
        override val durationMs: Long
            get() = (context.durationUs ?: context.bestAudioStream?.let { context.stream(it).durationUs })?.div(1000) ?: 0L

        override fun read(target: ShortArray, maxShorts: Int): Int {
            val frames = maxShorts / channels
            if (frames <= 0) return 0
            val needed = frames * channels
            if (floatBuffer.size < needed) floatBuffer = FloatArray(needed)
            val readFrames = decoder.read(floatBuffer, frames)
            if (readFrames <= 0) return 0
            val samples = readFrames * channels
            for (index in 0 until samples) {
                target[index] = (floatBuffer[index].coerceIn(-1f, 1f) * 32_767f).toInt().toShort()
            }
            return samples
        }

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
