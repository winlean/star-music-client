package com.zxhhyj.ffmpeg

import com.zxhhyj.music.platform.FfmpegDecoder
import java.io.File

actual object Ffmpeg {
    actual val available: Boolean get() = FfmpegDecoder.available
    actual val unavailableReason: String? get() = FfmpegDecoder.unavailableReason

    actual fun open(path: String): FfmpegHandle? = openPcm16(path)

    fun openPcm16(path: String): FfmpegPcm16Handle? =
        FfmpegDecoder.open(File(path))?.let(::AndroidFfmpegHandle)
}

private class AndroidFfmpegHandle(private val handle: FfmpegDecoder.Handle) : FfmpegPcm16Handle {
    override val durationMs: Long get() = handle.durationMs
    override val sampleRate: Int get() = handle.sampleRate
    override val channels: Int get() = handle.channels
    override fun read(target: ShortArray, maxShorts: Int): Int = handle.read(target, maxShorts)
    override fun seek(positionMs: Long): Boolean = handle.seek(positionMs)
    override fun close() = handle.close()
}
