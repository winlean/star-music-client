package com.zxhhyj.sae.platform

import com.zxhhyj.ffmpeg.Ffmpeg
import com.zxhhyj.ffmpeg.FfmpegPcmF32Handle
import com.zxhhyj.sae.platform.audio.PcmF32Decoder
import com.zxhhyj.sae.platform.audio.PcmF32DecoderFactory
import com.zxhhyj.sae.platform.audio.PcmFormat

class OhosAudioDecoderFactory : PcmF32DecoderFactory {
    override val available: Boolean get() = Ffmpeg.available
    override val unavailableReason: String? get() = Ffmpeg.unavailableReason

    override fun open(localPath: String): PcmF32Decoder? =
        Ffmpeg.openPcmF32(localPath)?.let(::OhosPcmDecoder)
}

private class OhosPcmDecoder(private val handle: FfmpegPcmF32Handle) : PcmF32Decoder {
    override val format: PcmFormat
        get() = PcmFormat(sampleRate = handle.sampleRate, channels = handle.channels)
    override val durationMs: Long get() = handle.durationMs
    override fun read(target: FloatArray, maxFrames: Int): Int = handle.read(target, maxFrames).also {
        check(it >= 0) { "FFmpeg PCM read failed: $it" }
    }
    override fun seek(positionMs: Long): Boolean = handle.seek(positionMs)
    override fun close() = handle.close()
}
