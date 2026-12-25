package com.zxhhyj.sae.platform.audio

import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * 零延迟峰值限幅器：attack/release 增益包络 + 硬 ceiling，作为链尾的 terminal effect。
 * Zero-latency peak limiter with an attack/release gain envelope and a hard ceiling; terminal effect.
 */
class LimiterEffect : PcmEffect {

    companion object {
        const val ID: String = "limiter"

        val descriptor: EffectDescriptor = EffectDescriptor(
            id = ID,
            name = "Limiter",
            params = listOf(
                EffectParam("ceilingDb", "Ceiling", -12f, 0f, -1f, 0.1f),
                EffectParam("attackMs", "Attack", 0.1f, 10f, 1f, 0.1f),
                EffectParam("releaseMs", "Release", 20f, 500f, 50f, 1f),
            ),
            terminal = true,
        )
    }

    override val id: String = ID
    override val params: List<EffectParam> = descriptor.params

    @Volatile
    override var enabled: Boolean = true
        set(value) {
            if (value) reset()
            field = value
        }

    @Volatile
    private var sampleRate: Int = 44_100

    @Volatile
    private var channels: Int = 2

    @Volatile
    private var ceilingDb: Float = -1f

    @Volatile
    private var attackMs: Float = 1f

    @Volatile
    private var releaseMs: Float = 50f

    @Volatile
    private var gain: Float = 1f

    @Volatile
    private var attackCoefficient: Float = 0f

    @Volatile
    private var releaseCoefficient: Float = 0f

    override fun prepare(context: EffectContext) {
        sampleRate = context.sampleRate
        channels = context.channels
        gain = 1f
        updateCoefficients()
    }

    override fun process(buffer: FloatArray, frames: Int) {
        if (!enabled || frames <= 0) return
        val localChannels = channels
        if (localChannels <= 0) return
        val ceiling = 10f.pow(ceilingDb / 20f)
        val localAttack = attackCoefficient
        val localRelease = releaseCoefficient
        var localGain = gain

        for (frame in 0 until frames) {
            val base = frame * localChannels
            var peak = 0f
            for (channel in 0 until localChannels) {
                val sample = abs(buffer[base + channel])
                if (sample > peak) peak = sample
            }

            val target = if (peak > ceiling) ceiling / peak else 1f
            val coefficient = if (target < localGain) localAttack else localRelease
            localGain += (target - localGain) * coefficient

            for (channel in 0 until localChannels) {
                val position = base + channel
                buffer[position] = (buffer[position] * localGain).coerceIn(-ceiling, ceiling)
            }
        }
        gain = localGain
    }

    override fun setParam(key: String, value: Float) {
        when (key) {
            "ceilingDb" -> ceilingDb = value.coerceIn(-24f, 0f)
            "attackMs" -> {
                attackMs = value.coerceIn(0.1f, 100f)
                updateCoefficients()
            }
            "releaseMs" -> {
                releaseMs = value.coerceIn(5f, 2_000f)
                updateCoefficients()
            }
        }
    }

    override fun reset() {
        gain = 1f
    }

    override fun release() = Unit

    private fun updateCoefficients() {
        attackCoefficient = 1f - exp(-1f / (attackMs * sampleRate / 1_000f))
        releaseCoefficient = 1f - exp(-1f / (releaseMs * sampleRate / 1_000f))
    }
}
