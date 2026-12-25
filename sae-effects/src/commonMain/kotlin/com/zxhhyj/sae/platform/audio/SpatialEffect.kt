package com.zxhhyj.sae.platform.audio

import com.zxhhyj.sae.platform.SpatialAudioControl
import kotlin.concurrent.Volatile

/**
 * 立体声空间化效果：M/S 声场展宽 + 交叉馈送，让耳机听感更宽、更有包围感。
 * Stereo spatializer: M/S width expansion plus crossfeed for a wider, more enveloping headphone image.
 *
 * 这是可插拔的立体声空间化，不是头部追踪；头部追踪需要传感器/HRTF，后续可替换实现。
 * This is pluggable stereo spatialization, not head tracking; head tracking needs sensors/HRTF later.
 */
class SpatialEffect : PcmEffect, SpatialAudioControl {

    companion object {
        const val ID: String = "spatial"

        val descriptor: EffectDescriptor = EffectDescriptor(
            id = ID,
            name = "Spatial audio",
            params = listOf(
                EffectParam("width", "Width", 0.5f, 2f, 1.35f, 0.05f),
                EffectParam("crossfeed", "Crossfeed", 0f, 0.5f, 0.12f, 0.01f),
            ),
        )
    }

    override val id: String = ID
    override val params: List<EffectParam> = descriptor.params

    @Volatile
    override var enabled: Boolean = false
        set(value) {
            field = value
            if (!value) reset()
        }

    @Volatile
    private var channels: Int = 2

    @Volatile
    private var width: Float = 1.35f

    @Volatile
    private var crossfeed: Float = 0.12f

    override fun prepare(context: EffectContext) {
        channels = context.channels
    }

    override fun process(buffer: FloatArray, frames: Int) {
        if (!enabled || frames <= 0) return
        val localChannels = channels
        if (localChannels < 2) return
        val sideGain = width
        val localCrossfeed = crossfeed
        val direct = 1f - localCrossfeed
        for (frame in 0 until frames) {
            val base = frame * localChannels
            val left = buffer[base]
            val right = buffer[base + 1]
            val mid = (left + right) * 0.5f
            val side = (left - right) * 0.5f * sideGain
            val widenedLeft = mid + side
            val widenedRight = mid - side
            buffer[base] = widenedLeft * direct + widenedRight * localCrossfeed
            buffer[base + 1] = widenedRight * direct + widenedLeft * localCrossfeed
        }
    }

    override fun setParam(key: String, value: Float) {
        when (key) {
            "width" -> width = value.coerceIn(0.5f, 2f)
            "crossfeed" -> crossfeed = value.coerceIn(0f, 0.5f)
        }
    }

    override fun setWidth(value: Float) {
        width = value.coerceIn(0.5f, 2f)
    }

    override fun setEnableSpatial(value: Boolean) {
        enabled = value
    }

    override fun reset() = Unit

    override fun release() = Unit
}
