package com.zxhhyj.ffmpeg

interface FfmpegHandle : AutoCloseable {
    val durationMs: Long
    val sampleRate: Int
    val channels: Int
    fun seek(positionMs: Long): Boolean
}

interface FfmpegPcm16Handle : FfmpegHandle {
    /** Reads interleaved PCM and returns the number of shorts written. */
    fun read(target: ShortArray, maxShorts: Int = target.size): Int
}

interface FfmpegPcmF32Handle : FfmpegHandle {
    /** Reads interleaved PCM and returns the number of frames written. */
    fun read(target: FloatArray, maxFrames: Int = target.size / channels): Int
}

expect object Ffmpeg {
    val available: Boolean
    val unavailableReason: String?
    fun open(path: String): FfmpegHandle?
}
