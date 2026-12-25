package com.zxhhyj.sae.platform.audio

import com.zxhhyj.sae.platform.Equalizer
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 跨平台十段均衡器：Android 与 HarmonyOS 共用，替代 Android 系统 `audiofx.Equalizer`。
 * Cross-platform 10-band equalizer shared by Android and HarmonyOS; replaces the Android system equalizer.
 */
class EqualizerEffect : PcmEffect, Equalizer {

    companion object {
        const val ID: String = "equalizer"

        val BAND_FREQUENCIES: IntArray =
            intArrayOf(31, 63, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

        private const val Q: Double = 1.41
        private const val MIN_LEVEL: Int = -1_200
        private const val MAX_LEVEL: Int = 1_200

        val descriptor: EffectDescriptor = EffectDescriptor(
            id = ID,
            name = "Equalizer",
            params = BAND_FREQUENCIES.mapIndexed { index, frequency ->
                EffectParam(
                    key = "band$index",
                    label = "$frequency Hz",
                    min = MIN_LEVEL.toFloat(),
                    max = MAX_LEVEL.toFloat(),
                    default = 0f,
                    step = 10f,
                )
            },
        )
    }

    override val id: String = ID
    override val params: List<EffectParam> = descriptor.params

    @Volatile
    override var enabled: Boolean = true

    @Volatile
    private var sampleRate: Int = 44_100

    @Volatile
    private var channels: Int = 2
    private val levels = IntArray(BAND_FREQUENCIES.size)

    @Volatile
    private var coefficients = Array(BAND_FREQUENCIES.size) { BiquadCoefficients.IDENTITY }

    @Volatile
    private var states: Array<Array<BiquadState>> = emptyArray()

    override fun prepare(context: EffectContext) {
        sampleRate = context.sampleRate
        channels = context.channels
        states = Array(BAND_FREQUENCIES.size) { Array(channels) { BiquadState() } }
        coefficients = Array(BAND_FREQUENCIES.size) { index ->
            peaking(levels[index] / 100f, BAND_FREQUENCIES[index])
        }
    }

    override fun process(buffer: FloatArray, frames: Int) {
        if (!enabled || frames <= 0) return
        val localStates = states
        val localChannels = channels
        if (localStates.isEmpty() || localChannels <= 0 || localStates[0].size < localChannels) return
        val localCoefficients = coefficients

        for (frame in 0 until frames) {
            val base = frame * localChannels
            for (band in BAND_FREQUENCIES.indices) {
                val coefficient = localCoefficients[band]
                if (coefficient === BiquadCoefficients.IDENTITY) continue
                for (channel in 0 until localChannels) {
                    val position = base + channel
                    val input = buffer[position]
                    val state = localStates[band][channel]
                    val output = coefficient.b0 * input +
                        coefficient.b1 * state.x1 +
                        coefficient.b2 * state.x2 -
                        coefficient.a1 * state.y1 -
                        coefficient.a2 * state.y2
                    state.x2 = state.x1
                    state.x1 = input
                    state.y2 = state.y1
                    state.y1 = output
                    buffer[position] = output
                }
            }
        }
    }

    override fun setParam(key: String, value: Float) {
        if (!key.startsWith("band")) return
        val band = key.removePrefix("band").toIntOrNull() ?: return
        setBandLevel(band, value.toInt())
    }

    override fun setEnableEqualizer(enabled: Boolean) {
        val wasEnabled = this.enabled
        this.enabled = enabled
        if (wasEnabled && !enabled) reset()
    }

    override fun setBandLevel(band: Int, level: Int) {
        if (band !in levels.indices) return
        val clamped = level.coerceIn(MIN_LEVEL, MAX_LEVEL)
        levels[band] = clamped
        val updated = coefficients.copyOf()
        updated[band] = peaking(clamped / 100f, BAND_FREQUENCIES[band])
        coefficients = updated
    }

    override fun getBandLevel(band: Int): Int = levels.getOrElse(band) { 0 }

    override fun getBandRange(): IntRange = MIN_LEVEL..MAX_LEVEL

    override fun getNumberOfBands(): Int = BAND_FREQUENCIES.size

    override fun getBandFreqRange(band: Int): IntArray {
        val frequency = BAND_FREQUENCIES.getOrElse(band) { 0 }
        return intArrayOf(frequency * 1_000)
    }

    override fun getBand(frequency: Int): Int {
        val hz = if (frequency > 20_000) frequency / 1_000 else frequency
        return BAND_FREQUENCIES.indices.minByOrNull { abs(BAND_FREQUENCIES[it] - hz) } ?: 0
    }

    override fun reset() {
        for (band in states) {
            for (state in band) {
                state.reset()
            }
        }
    }

    override fun release() {
        states = emptyArray()
        coefficients = Array(BAND_FREQUENCIES.size) { BiquadCoefficients.IDENTITY }
    }

    private fun peaking(gainDb: Float, frequency: Int): BiquadCoefficients {
        if (gainDb == 0f || frequency <= 0 || sampleRate <= 0) return BiquadCoefficients.IDENTITY
        val amplitude = 10.0.pow(gainDb / 40.0)
        val omega = 2.0 * PI * frequency / sampleRate
        val alpha = sin(omega) / (2.0 * Q)
        val cosine = cos(omega)
        val b0 = 1.0 + alpha * amplitude
        val b1 = -2.0 * cosine
        val b2 = 1.0 - alpha * amplitude
        val a0 = 1.0 + alpha / amplitude
        val a1 = -2.0 * cosine
        val a2 = 1.0 - alpha / amplitude
        return BiquadCoefficients(
            b0 = (b0 / a0).toFloat(),
            b1 = (b1 / a0).toFloat(),
            b2 = (b2 / a0).toFloat(),
            a1 = (a1 / a0).toFloat(),
            a2 = (a2 / a0).toFloat(),
        )
    }

    private data class BiquadCoefficients(
        val b0: Float,
        val b1: Float,
        val b2: Float,
        val a1: Float,
        val a2: Float,
    ) {
        companion object {
            val IDENTITY = BiquadCoefficients(1f, 0f, 0f, 0f, 0f)
        }
    }

    private class BiquadState {
        var x1: Float = 0f
        var x2: Float = 0f
        var y1: Float = 0f
        var y2: Float = 0f

        fun reset() {
            x1 = 0f
            x2 = 0f
            y1 = 0f
            y2 = 0f
        }
    }
}
