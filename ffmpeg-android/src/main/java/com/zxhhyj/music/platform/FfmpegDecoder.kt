package com.zxhhyj.music.platform

import java.io.File

/**
 * FFmpeg JNI 解码器：把任意受支持格式解成 PCM s16 / 44.1kHz / stereo。
 *
 * 包名固定为 `com.zxhhyj.music.platform`，与已发布的原生 ABI（`Java_com_zxhhyj_music_platform_FfmpegDecoder_*`）
 * 对齐；不要求重新编译 .so。
 * The package is pinned to `com.zxhhyj.music.platform` to match the already-shipped native ABI
 * (`Java_com_zxhhyj_music_platform_FfmpegDecoder_*`); rebuilding the .so is not required.
 */
object FfmpegDecoder {

    private val loadFailure: Throwable? by lazy { loadFfmpegLibrary() }

    val available: Boolean get() = loadFailure == null

    /** 加载失败原因；仅在 [available] 为 false 时有值，供播放错误 detail 使用。 / Load failure reason. */
    val unavailableReason: String? get() = loadFailure?.message ?: loadFailure?.toString()

    @JvmStatic
    external fun nativeOpen(path: String): Long

    @JvmStatic
    external fun nativeDurationMs(handle: Long): Long

    @JvmStatic
    external fun nativeSampleRate(handle: Long): Int

    @JvmStatic
    external fun nativeChannels(handle: Long): Int

    @JvmStatic
    external fun nativeRead(handle: Long, target: ShortArray, maxShorts: Int): Int

    @JvmStatic
    external fun nativeSeek(handle: Long, positionMs: Long): Boolean

    @JvmStatic
    external fun nativeClose(handle: Long)

    class Handle internal constructor(private var pointer: Long) : AutoCloseable {
        private fun requireOpen(): Long {
            check(pointer != 0L) { "FFmpeg decoder is closed" }
            return pointer
        }

        val durationMs: Long get() = nativeDurationMs(requireOpen())
        val sampleRate: Int get() = nativeSampleRate(requireOpen())
        val channels: Int get() = nativeChannels(requireOpen())

        fun read(target: ShortArray, maxShorts: Int = target.size): Int {
            require(maxShorts in 0..target.size)
            val handle = requireOpen()
            return if (maxShorts == 0) 0 else nativeRead(handle, target, maxShorts)
        }

        fun seek(positionMs: Long): Boolean = nativeSeek(requireOpen(), positionMs)

        override fun close() {
            val handle = pointer
            pointer = 0L
            if (handle != 0L) nativeClose(handle)
        }
    }

    fun open(file: File): Handle? {
        if (!available) return null
        val pointer = runCatching { nativeOpen(file.absolutePath) }.getOrDefault(0L)
        return if (pointer == 0L) null else Handle(pointer)
    }
}
