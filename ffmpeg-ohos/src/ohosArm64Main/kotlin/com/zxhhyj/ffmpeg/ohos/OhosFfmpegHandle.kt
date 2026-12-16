@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.zxhhyj.ffmpeg.ohos

import cnames.structs.StarFfmpeg
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import com.zxhhyj.ffmpeg.ohos.bridge.ffmpeg_bridge_channels
import com.zxhhyj.ffmpeg.ohos.bridge.ffmpeg_bridge_close
import com.zxhhyj.ffmpeg.ohos.bridge.ffmpeg_bridge_duration_ms
import com.zxhhyj.ffmpeg.ohos.bridge.ffmpeg_bridge_open
import com.zxhhyj.ffmpeg.ohos.bridge.ffmpeg_bridge_read
import com.zxhhyj.ffmpeg.ohos.bridge.ffmpeg_bridge_sample_rate
import com.zxhhyj.ffmpeg.ohos.bridge.ffmpeg_bridge_seek

class OhosFfmpegHandle private constructor(private var pointer: CPointer<StarFfmpeg>?) : AutoCloseable {
    companion object {
        fun open(path: String): OhosFfmpegHandle? =
            ffmpeg_bridge_open(path)?.let(::OhosFfmpegHandle)
    }

    private fun requireOpen(): CPointer<StarFfmpeg> = checkNotNull(pointer) { "FFmpeg decoder is closed" }

    val durationMs: Long get() = ffmpeg_bridge_duration_ms(requireOpen())
    val sampleRate: Int get() = ffmpeg_bridge_sample_rate(requireOpen())
    val channels: Int get() = ffmpeg_bridge_channels(requireOpen())

    fun read(target: FloatArray, maxFrames: Int): Int {
        val handle = requireOpen()
        require(maxFrames in 0..target.size / channels)
        if (maxFrames == 0) return 0
        return target.usePinned { pinned ->
            ffmpeg_bridge_read(handle, pinned.addressOf(0), maxFrames)
        }
    }

    fun seek(positionMs: Long): Boolean = ffmpeg_bridge_seek(requireOpen(), positionMs) == 0

    override fun close() {
        val handle = pointer ?: return
        pointer = null
        ffmpeg_bridge_close(handle)
    }
}
