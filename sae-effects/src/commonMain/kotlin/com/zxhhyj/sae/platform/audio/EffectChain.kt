package com.zxhhyj.sae.platform.audio

import kotlin.math.roundToInt

/**
 * 不可变的效果链：成员变化通过 withEffect / withEffects 生成新链。
 * Immutable effect chain; membership changes produce a new chain via withEffect / withEffects.
 */
class EffectChain(private val effects: List<PcmEffect> = emptyList()) {

    val isEmpty: Boolean get() = effects.isEmpty()

    /** 链上所有启用效果的总延迟，用于进度和交叉淡化计时补偿。 / Total latency of enabled effects for progress and crossfade timing. */
    val latencyFrames: Int get() = effects.sumOf { if (it.enabled) it.latencyFrames else 0 }

    private var scratch: FloatArray = FloatArray(0)

    fun withEffect(effect: PcmEffect): EffectChain = EffectChain(effects + effect)

    /** 按 id 查找效果，供设置页直接控制。 / Find an effect by id for direct settings control. */
    fun find(id: String): PcmEffect? = effects.firstOrNull { it.id == id }

    fun withEffects(extra: List<PcmEffect>): EffectChain = EffectChain(effects + extra)

    /** 控制线程调用；空链不分配任何缓冲。 / Control thread; an empty chain allocates nothing. */
    fun prepare(context: EffectContext) {
        if (isEmpty) return
        val samples = context.maxBlockFrames * context.channels
        scratch = FloatArray(samples)
        effects.forEach { it.prepare(context) }
    }

    /** 音频线程调用；原地处理交错 f32 采样。 / Audio thread; in-place interleaved f32 samples. */
    fun process(buffer: FloatArray, frames: Int) {
        if (isEmpty || frames <= 0) return
        for (effect in effects) {
            if (effect.enabled) effect.process(buffer, frames)
        }
    }

    /**
     * s16 交错采样入口：空链直接返回，现有播放链路保持零转换开销。
     * s16 interleaved entry: an empty chain returns immediately, keeping the current playback path unchanged.
     */
    fun processPcm16(buffer: ShortArray, sampleCount: Int, channels: Int) {
        if (isEmpty || sampleCount <= 0) return
        require(channels > 0) { "channels must be positive" }
        val frames = sampleCount / channels
        if (frames <= 0) return
        val needed = frames * channels
        if (scratch.size < needed) scratch = FloatArray(needed)
        for (index in 0 until needed) {
            scratch[index] = buffer[index] * (1f / 32768f)
        }
        process(scratch, frames)
        for (index in 0 until needed) {
            val sample = scratch[index].takeIf { it.isFinite() } ?: 0f
            buffer[index] = (sample * 32768f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    fun reset() {
        if (isEmpty) return
        effects.forEach { it.reset() }
    }

    fun release() {
        if (isEmpty) return
        effects.forEach { it.release() }
        scratch = FloatArray(0)
    }

    companion object {
        val EMPTY: EffectChain = EffectChain()

        /** 按持久化配置重建效果链；未知 id 忽略，保证旧配置可降级。 / Rebuild from persisted configs and ignore unknown ids. */
        fun fromConfigs(configs: List<EffectConfig>): EffectChain {
            val effects = configs.mapNotNull { config ->
                EffectRegistry.create(config.id)?.apply {
                    enabled = config.enabled
                    config.params.forEach { (key, value) -> setParam(key, value) }
                }
            }
            return EffectChain(effects)
        }
    }
}
