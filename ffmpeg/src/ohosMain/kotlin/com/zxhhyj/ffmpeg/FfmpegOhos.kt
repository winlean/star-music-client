package com.zxhhyj.ffmpeg

import com.zxhhyj.ffmpeg.ohos.OhosFfmpegHandle

actual object Ffmpeg {
    actual val available: Boolean get() = true
    actual val unavailableReason: String? get() = null

    actual fun open(path: String): FfmpegHandle? = openPcmF32(path)

    fun openPcmF32(path: String): FfmpegPcmF32Handle? =
        OhosFfmpegHandle.open(path)?.let(::OhosFfmpegPcmHandle)
}

private class OhosFfmpegPcmHandle(private val handle: OhosFfmpegHandle) : FfmpegPcmF32Handle {
    override val durationMs: Long get() = handle.durationMs
    override val sampleRate: Int get() = handle.sampleRate
    override val channels: Int get() = handle.channels
    override fun read(target: FloatArray, maxFrames: Int): Int = handle.read(target, maxFrames)
    override fun seek(positionMs: Long): Boolean = handle.seek(positionMs)
    override fun close() = handle.close()
}
