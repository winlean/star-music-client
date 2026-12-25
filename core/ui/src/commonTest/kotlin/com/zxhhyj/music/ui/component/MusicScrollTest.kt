package com.zxhhyj.music.ui.component

import androidx.compose.foundation.ScrollIndicatorState
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.ui.input.pointer.PointerEventType
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MusicScrollTest {
    private val scope = object : ScrollScope {
        override fun scrollBy(pixels: Float) = pixels
    }

    // 回传传给平台减速曲线的速度，模拟滚动已到边界。
    private val platform = object : FlingBehavior {
        override suspend fun ScrollScope.performFling(initialVelocity: Float) = initialVelocity
    }

    @Test
    fun wheelKeepsMomentumButLimitsSpikesInDensityIndependentUnits() = runTest {
        val fling = MusicFlingBehavior(platform, density = 2f)
        with(fling) {
            observe(PointerEventType.Scroll, 100f)
            val single = scope.performFling(1000f)
            val burst = scope.performFling(50_000f)
            assertTrue(single in 1f..1000f)
            assertTrue(burst > single && burst <= 3600f)
            observe(PointerEventType.Scroll, -100f)
            assertEquals(-single, scope.performFling(-1000f))
            assertEquals(0f, scope.performFling(Float.NaN))
        }
    }

    @Test
    fun reversalCancelsStaleVelocityWithoutAffectingTouchOrTrackpadPans() = runTest {
        with(MusicFlingBehavior(platform, density = 1f)) {
            observe(PointerEventType.Scroll, 100f)
            observe(PointerEventType.Scroll, -40f)
            observe(PointerEventType.Scroll, 0f)
            assertEquals(0f, scope.performFling(1200f))
            observe(PointerEventType.Press, 0f)
            assertEquals(4800f, scope.performFling(4800f))
            observe(PointerEventType.Scroll, 80f)
            observe(PointerEventType.PanStart, 0f)
            assertEquals(-4800f, scope.performFling(-4800f))
        }
    }

    @Test
    fun thumbAccountsForToolbarAndKeepsTheGrabPosition() {
        val state = ScrollableState { it }
        val indicator = object : ScrollIndicatorState {
            override val scrollOffset = 600
            override val contentSize = 1680
            override val viewportSize = 480
        }
        val thumb = state.thumb(indicator, track = 400f, minimum = 36f)
        assertEquals(100f, thumb.height)
        assertEquals(150f, thumb.top)
        assertEquals(0.5f, thumb.progressAt(thumb.top + 20, grab = 20f))
        assertEquals(0f, thumb.progressAt(0f, grab = 20f))
        assertEquals(1f, thumb.progressAt(399f, grab = thumb.height))
    }

    @Test
    fun veryShortTracksRemainDraggable() {
        val state = ScrollableState { it }
        val indicator = object : ScrollIndicatorState {
            override val scrollOffset = 0
            override val contentSize = 10000
            override val viewportSize = 20
        }
        val thumb = state.thumb(indicator, track = 20f, minimum = 36f)
        assertTrue(thumb.travel > 0f)
        assertEquals(1f, thumb.progressAt(20f, grab = thumb.height))
        assertEquals(0f, state.thumb(indicator, 0f, 36f).progressAt(0f, 0f))
    }
}
