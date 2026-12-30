package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.AVFormatContext
import com.zxhhyj.ffmpeg.AudioDecoder
import com.zxhhyj.ffmpeg.FFmpeg
import com.zxhhyj.ffmpeg.FFmpegException
import com.zxhhyj.sae.data.media.MediaInput
import com.zxhhyj.sae.platform.audio.AudioDecoderInfo
import com.zxhhyj.sae.platform.audio.Pcm16Decoder
import com.zxhhyj.sae.platform.audio.Pcm16DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmF32Decoder
import com.zxhhyj.sae.platform.audio.PcmF32DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmFormat

class FfmpegAudioDecoderFactory : Pcm16DecoderFactory {
    override val available: Boolean get() = FFmpeg.available
    override val unavailableReason: String?
        get() = if (FFmpeg.available) null else FfmpegDecoderCatalog.UNAVAILABLE_REASON
    override val info: AudioDecoderInfo get() = FfmpegDecoderCatalog.info()

    override fun open(localPath: String): Pcm16Decoder? = open(localPath, sampleRate = 44_100)

    // 原生库缺失或 FFmpeg 打开失败时统一返回不可用，需兜住链接错误在内的所有 Throwable。
    // Missing native libraries or FFmpeg open failures must yield null, including linkage errors; catch every Throwable.
    @Suppress("level:noCatchThrowable")
    override fun open(localPath: String, sampleRate: Int?): Pcm16Decoder? = try {
        val context = FFmpeg.openInput(localPath)
        openPcm16FromContext(context, sampleRate)
    } catch (_: Throwable) {
        null
    }

    override fun open(input: MediaInput, sampleRate: Int?): Pcm16Decoder? = when (input) {
        is MediaInput.LocalFile -> open(input.path, sampleRate)
        is MediaInput.Stream -> openFfmpegStream(input)?.let { openPcm16FromContext(it, sampleRate) }
    }

    private fun openPcm16FromContext(context: AVFormatContext, sampleRate: Int?): Pcm16Decoder? {
        try {
            if (context.bestAudioStream == null) {
                context.close()
                return null
            }
            val gainDb = parseReplayGainDb(context)
            val decoder = context.openAudioDecoder(sampleRate = sampleRate ?: 0, channels = 2)
            return FfmpegPcm16Decoder(context, decoder, gainDb)
        } catch (_: FFmpegException) {
            context.close()
            return null
        } catch (error: Throwable) {
            context.close()
            throw error
        }
    }

    private class FfmpegPcm16Decoder(
        private val context: AVFormatContext,
        private val decoder: AudioDecoder,
        override val replayGainDb: Float?,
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
        } catch (_: Exception) {
            false
        }

        override fun close() {
            decoder.close()
            context.close()
        }
    }
}

/** Android 32 位浮点 FFmpeg 解码器工厂：直接输出交错 f32 PCM，避免截断成 16 位整数。 */
class FfmpegPcmF32DecoderFactory : PcmF32DecoderFactory {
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
        openPcmF32FromContext(context, sampleRate)
    } catch (_: Throwable) {
        null
    }

    override fun open(input: MediaInput, sampleRate: Int?): PcmF32Decoder? = when (input) {
        is MediaInput.LocalFile -> open(input.path, sampleRate)
        is MediaInput.Stream -> openFfmpegStream(input)?.let { openPcmF32FromContext(it, sampleRate) }
    }

    private fun openPcmF32FromContext(context: AVFormatContext, sampleRate: Int?): PcmF32Decoder? {
        try {
            if (context.bestAudioStream == null) {
                context.close()
                return null
            }
            val gainDb = parseReplayGainDb(context)
            val decoder = context.openAudioDecoder(sampleRate = sampleRate ?: 0, channels = 2)
            return FfmpegPcmF32Decoder(context, decoder, gainDb)
        } catch (_: FFmpegException) {
            context.close()
            return null
        } catch (error: Throwable) {
            context.close()
            throw error
        }
    }

    private class FfmpegPcmF32Decoder(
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
