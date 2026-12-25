package com.zxhhyj.music.ui.component

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.ui.input.pointer.PointerEventType
import kotlin.math.abs

/**
 * Compose 默认会跳过滚轮的 fling。显式提供行为后，继续用系统的速度跟踪、
 * 减速曲线、嵌套滚动和中断机制，只限制离散滚轮事件产生的速度尖峰。
 */
internal class MusicFlingBehavior(
    private val platform: FlingBehavior,
    density: Float,
) : FlingBehavior {
    private val wheelSpeedLimit = 1_800f * density
    private var lastWheelDelta = 0f

    fun observe(type: PointerEventType, wheelDeltaY: Float) {
        when (type) {
            PointerEventType.Scroll -> if (wheelDeltaY != 0f) lastWheelDelta = wheelDeltaY
            PointerEventType.Press, PointerEventType.PanStart -> lastWheelDelta = 0f
        }
    }

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (!initialVelocity.isFinite()) return 0f
        // 触摸和独立的触控板平移手势保留原速度。浏览器的触控板也可能上报为滚轮。
        val velocity = when {
            lastWheelDelta == 0f -> initialVelocity
            // 快速反向时，速度估算可能仍指向上一段手势，避免停止后向旧方向回滑。
            initialVelocity * lastWheelDelta < 0f -> return 0f
            else -> initialVelocity / (1f + abs(initialVelocity) / wheelSpeedLimit)
        }
        return with(platform) { performFling(velocity) }
    }
}
