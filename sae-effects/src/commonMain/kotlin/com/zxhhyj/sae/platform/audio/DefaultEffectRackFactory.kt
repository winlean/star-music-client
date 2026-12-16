package com.zxhhyj.sae.platform.audio

/** 把不可变 [EffectChain] 适配成播放器可注入的 [EffectRack]。 / Adapts an immutable EffectChain to an injectable EffectRack. */
class EffectChainRack(private val chain: EffectChain) : EffectRack {

    override fun prepare(sampleRate: Int, channels: Int, maxBlockFrames: Int) =
        chain.prepare(EffectContext(sampleRate = sampleRate, channels = channels, maxBlockFrames = maxBlockFrames))

    override fun processPcm16(buffer: ShortArray, sampleCount: Int, channels: Int) =
        chain.processPcm16(buffer, sampleCount, channels)

    override fun process(buffer: FloatArray, frames: Int) = chain.process(buffer, frames)

    override fun reset() = chain.reset()

    override fun release() = chain.release()
}

/**
 * 默认效果架：EQ + 空间 + 限幅，与旧播放器的效果链完全一致；算法与顺序不变。
 * Default rack: EQ + spatial + limiter, identical to the players' previous chain (same algorithms and order).
 */
class DefaultEffectRackFactory : EffectRackFactory {

    override fun create(): EffectRackComponents {
        EffectRegistry.registerDefaults()
        val equalizer = EqualizerEffect()
        val spatial = SpatialEffect()
        val limiter = LimiterEffect()
        val chain = EffectChain()
            .withEffect(equalizer)
            .withEffect(spatial)
            .withEffect(limiter)
        return EffectRackComponents(
            rack = EffectChainRack(chain),
            equalizer = equalizer,
            spatialAudio = spatial,
            limiterAvailable = true,
        )
    }
}
