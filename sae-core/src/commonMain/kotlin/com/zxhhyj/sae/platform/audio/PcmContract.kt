package com.zxhhyj.sae.platform.audio

import com.zxhhyj.sae.platform.Equalizer
import com.zxhhyj.sae.platform.SpatialAudioControl

/** PCM 输出格式；解码器与输出端必须一致，引擎不做隐式重采样。 / PCM format; no implicit resampling. */
data class PcmFormat(
    val sampleRate: Int,
    val channels: Int,
)

/**
 * 可替换 PCM 解码器：打开本地文件、读取交错 PCM、seek、关闭。
 * 两种 typed 读取接口，分别对应现有原生输出格式：
 * - [Pcm16Decoder]：s16 交错（Android FFmpeg，44.1kHz stereo）；
 * - [PcmF32Decoder]：f32 交错（HarmonyOS FFmpeg，48kHz stereo）。
 *
 * Replaceable PCM decoder. Two typed read interfaces match the existing native output formats
 * (s16 44.1k stereo on Android, f32 48k stereo on HarmonyOS).
 */
interface AudioDecoder : AutoCloseable {
    val format: PcmFormat
    val durationMs: Long
    fun seek(positionMs: Long): Boolean
}

/** s16 交错解码器。 / s16 interleaved decoder. */
interface Pcm16Decoder : AudioDecoder {
    /** Reads up to [maxShorts] samples; zero means EOF, failures throw. */
    fun read(target: ShortArray, maxShorts: Int = target.size): Int
}

/** f32 交错解码器。 / f32 interleaved decoder. */
interface PcmF32Decoder : AudioDecoder {
    /** Reads up to [maxFrames] interleaved frames; zero means EOF, failures throw. */
    fun read(target: FloatArray, maxFrames: Int = target.size / format.channels): Int
}

/** 解码器工厂：平台入口把它注入播放器，播放器只依赖本契约。 / Decoder factory injected into players. */
interface AudioDecoderFactory {
    val available: Boolean
    val unavailableReason: String?

    fun open(localPath: String): AudioDecoder?
}

/** s16 解码器工厂。 / s16 decoder factory. */
interface Pcm16DecoderFactory : AudioDecoderFactory {
    override fun open(localPath: String): Pcm16Decoder?
}

/** f32 解码器工厂。 / f32 decoder factory. */
interface PcmF32DecoderFactory : AudioDecoderFactory {
    override fun open(localPath: String): PcmF32Decoder?
}

/**
 * 效果架：播放器唯一的 DSP 扩展点，默认实现仍为 EQ + 空间 + 限幅。
 * 输入/输出签名与现有 EffectChain 对齐（s16 交错或 f32 交错，原地处理）。
 * Effect rack: the player's only DSP extension point; the default implementation remains
 * EQ + spatial + limiter, matching the existing EffectChain signatures.
 */
interface EffectRack {
    fun prepare(sampleRate: Int, channels: Int, maxBlockFrames: Int)
    fun processPcm16(buffer: ShortArray, sampleCount: Int, channels: Int)
    fun process(buffer: FloatArray, frames: Int)
    fun reset()
    fun release()
}

/** 效果架 + 可选的均衡器/空间控制（供播放器实现 Equalizer / SpatialAudioControl）。 / Rack plus optional controls. */
class EffectRackComponents(
    val rack: EffectRack,
    val equalizer: Equalizer? = null,
    val spatialAudio: SpatialAudioControl? = null,
    /** Whether this rack actually contains a limiter. */
    val limiterAvailable: Boolean = false,
)

/** 效果架工厂；播放器构造参数可注入 fake/替代实现。 / Rack factory; players accept an injected implementation. */
fun interface EffectRackFactory {
    fun create(): EffectRackComponents
}
