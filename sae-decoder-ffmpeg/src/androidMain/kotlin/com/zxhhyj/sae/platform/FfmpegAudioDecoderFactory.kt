package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.Ffmpeg
import com.zxhhyj.ffmpeg.FfmpegPcm16Handle
import com.zxhhyj.sae.platform.audio.Pcm16Decoder
import com.zxhhyj.sae.platform.audio.Pcm16DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmFormat

class FfmpegAudioDecoderFactory : Pcm16DecoderFactory {
    override val available: Boolean get() = Ffmpeg.available
    override val unavailableReason: String? get() = Ffmpeg.unavailableReason

    override fun open(localPath: String): Pcm16Decoder? =
        Ffmpeg.openPcm16(localPath)?.let(::FfmpegPcm16Decoder)

    private class FfmpegPcm16Decoder(private val handle: FfmpegPcm16Handle) : Pcm16Decoder {
        override val format: PcmFormat
            get() = PcmFormat(sampleRate = handle.sampleRate, channels = handle.channels)
        override val durationMs: Long get() = handle.durationMs
        override fun read(target: ShortArray, maxShorts: Int): Int = handle.read(target, maxShorts).also {
            check(it >= 0) { "FFmpeg PCM read failed: $it" }
        }
        override fun seek(positionMs: Long): Boolean = handle.seek(positionMs)
        override fun close() = handle.close()
    }
}
