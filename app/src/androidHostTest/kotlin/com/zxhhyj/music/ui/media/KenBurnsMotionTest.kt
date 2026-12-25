package com.zxhhyj.music.ui.media

import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KenBurnsMotionTest {

    @Test
    fun updateViewportPreservesFocusAndBoundsWithoutRandomJump() {
        val motion = KenBurnsMotion(drawableWidth = 150, drawableHeight = 150, random = Random(42))
        motion.updateViewport(Size(1600f, 900f))
        motion.advance(1200L)
        val before = motion.currentCrop()

        // 剧烈改变窗口宽高比（宽屏 -> 竖屏）：中心点应尽量保持连续且不越界，不重新随机跳切。
        motion.updateViewport(Size(420f, 900f))
        val after = motion.currentCrop()

        assertTrue(after.left >= 0f && after.top >= 0f)
        assertTrue(after.left + after.width <= 150.01f)
        assertTrue(after.top + after.height <= 150.01f)
        assertTrue(abs(after.centerX - before.centerX) <= 25f, "centerX jumped from ${before.centerX} to ${after.centerX}")
        assertTrue(abs(after.centerY - before.centerY) <= 25f, "centerY jumped from ${before.centerY} to ${after.centerY}")

        // 再次微小改窗时应几乎静止（无随机跳变）。
        motion.updateViewport(Size(430f, 900f))
        val micro = motion.currentCrop()
        assertEquals(after.centerX, micro.centerX, 1.5f)
        assertEquals(after.centerY, micro.centerY, 1.5f)
    }
}
