package com.zxhhyj.music.ui.media

import com.zxhhyj.music.domain.playback.lyrics.ResolvedLyricSegment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricWordHighlightTest {

    @Test
    fun clockInterpolatesSmoothlyWithoutDriftAndSnapsOnSeekOrPause() {
        val clock = LyricPlaybackClock(resyncThresholdMs = 350L, maxExtrapolationMs = 500L)

        assertEquals(1_000L, clock.updateAnchor(playbackMs = 1_000L, frameNanos = 0L, paused = false))
        assertEquals(1_120L, clock.currentMs(frameNanos = 120_000_000L, paused = false))
        assertEquals(1_260L, clock.currentMs(frameNanos = 260_000_000L, paused = false))

        // 外部进度略低于刚插值出的帧时间时保持单调不回跳，并重置锚点避免累计漂移。
        assertEquals(1_260L, clock.updateAnchor(playbackMs = 1_250L, frameNanos = 260_000_000L, paused = false))
        assertEquals(1_260L, clock.currentMs(frameNanos = 268_000_000L, paused = false))
        assertEquals(1_270L, clock.currentMs(frameNanos = 280_000_000L, paused = false))

        // 停滞超过 maxExtrapolationMs 时封顶。
        assertEquals(1_750L, clock.currentMs(frameNanos = 2_000_000_000L, paused = false))

        assertTrue(clock.exhausted(2_000_000_000L))

        // 前进 seek 与小幅回退 seek 均立即对齐。
        assertEquals(8_000L, clock.updateAnchor(playbackMs = 8_000L, frameNanos = 2_016_000_000L, paused = false))
        assertFalse(clock.exhausted(2_016_000_000L))
        assertEquals(7_900L, clock.updateAnchor(playbackMs = 7_900L, frameNanos = 2_032_000_000L, paused = false))

        // 暂停时冻结在外部进度，不再外推。
        assertEquals(7_950L, clock.updateAnchor(playbackMs = 7_950L, frameNanos = 2_048_000_000L, paused = true))
        assertEquals(7_950L, clock.currentMs(frameNanos = 3_000_000_000L, paused = true))
    }

    @Test
    fun ltrSweepStartsEmptyFeathersMidLineAndPromotesToFullWhenDone() {
        val line = LyricVisualLine(0, 6, left = 0f, right = 200f, clipTop = 0f, clipBottom = 40f, isRtl = false)
        val segments = listOf(
            ResolvedLyricSegment(0, 3, 1_000L, 1_500L),
            ResolvedLyricSegment(3, 6, 1_500L, 2_000L),
        )
        val layout = LyricSweepLayout(line, segments, 40f, segmentBounds = { start, _ ->
            if (start == 0) 0f to 100f else 100f to 200f
        })

        // 尚未开始或刚到起点时不产生绘制层。
        assertNull(layout.sweepAt(950L))
        assertNull(layout.sweepAt(1_000L))

        // 恰好位于整行中点（两段边界）时，羽化中心对称落在 100px。
        val mid = layout.sweepAt(1_500L)
        val partial = assertIs<VisualLineSweep.Partial>(mid)
        assertEquals(80f, partial.solidCoord, 0.001f)
        assertEquals(120f, partial.fadeCoord, 0.001f)
        assertEquals(false, partial.isRtl)

        // 靠近行首时羽化宽度保持 40px，且不会提前点亮左侧。
        val early = assertIs<VisualLineSweep.Partial>(
            layout.sweepAt(1_100L),
        )
        assertTrue(early.solidCoord < 0f)
        assertEquals(40f, early.fadeCoord - early.solidCoord, 0.001f)

        // 全部完成后使用整行高亮。
        assertEquals(
            VisualLineSweep.Full(line),
            layout.sweepAt(2_000L),
        )
    }

    @Test
    fun wrappedLinesAndSplitSegmentAdvancePerVisualLine() {
        val line0 = LyricVisualLine(0, 4, left = 0f, right = 100f, clipTop = 0f, clipBottom = 40f, isRtl = false)
        val line1 = LyricVisualLine(4, 8, left = 0f, right = 100f, clipTop = 40f, clipBottom = 80f, isRtl = false)
        // 单个长段 [0, 8) 跨越两行，时长 1000..1800ms：line0 对应 1000..1400ms，line1 对应 1400..1800ms。
        val segments = listOf(ResolvedLyricSegment(0, 8, 1_000L, 1_800L))
        var queries = 0
        val layouts = listOf(line0, line1).map { line ->
            LyricSweepLayout(line, segments, 20f, segmentBounds = { _, _ ->
                queries++
                line.left to line.right
            })
        }

        val onFirst = layouts.mapNotNull { it.sweepAt(1_200L) }
        assertEquals(1, onFirst.size)
        val firstPartial = assertIs<VisualLineSweep.Partial>(onFirst.single())
        assertEquals(line0, firstPartial.line)
        assertEquals(40f, firstPartial.solidCoord, 0.001f)
        assertEquals(60f, firstPartial.fadeCoord, 0.001f)

        val onSecond = layouts.mapNotNull { it.sweepAt(1_600L) }
        assertEquals(2, onSecond.size)
        assertEquals(VisualLineSweep.Full(line0), onSecond[0])
        val secondPartial = assertIs<VisualLineSweep.Partial>(onSecond[1])
        assertEquals(line1, secondPartial.line)
        assertEquals(40f, secondPartial.solidCoord, 0.001f)
        assertEquals(60f, secondPartial.fadeCoord, 0.001f)
        repeat(300) { tick -> layouts.forEach { it.sweepAt(tick * 16L) } }
        assertEquals(2, queries, "Each part of the wrapped segment is measured once")
    }

    @Test
    fun rtlLineSweepsFromRightToLeftAndRespectsGapAndZeroDuration() {
        val rtlLine = LyricVisualLine(0, 4, left = 0f, right = 100f, clipTop = 0f, clipBottom = 40f, isRtl = true)
        val segments = listOf(
            ResolvedLyricSegment(0, 2, 1_000L, 1_000L), // 零时长段
            ResolvedLyricSegment(2, 4, 1_200L, 1_600L),
        )
        val layout = LyricSweepLayout(rtlLine, segments, 20f, segmentBounds = { start, _ ->
            if (start == 0) 50f to 100f else 0f to 50f
        })

        // 段间空隙 1_100ms 保持停在第一段左边缘 50px。
        val gap = assertIs<VisualLineSweep.Partial>(
            layout.sweepAt(1_100L),
        )
        assertTrue(gap.isRtl)
        assertEquals(60f, gap.solidCoord, 0.001f)
        assertEquals(40f, gap.fadeCoord, 0.001f)

        // 第二段扫至一半时，坐标移至 25px（lineRatio = 0.75）。
        val midSecond = assertIs<VisualLineSweep.Partial>(
            layout.sweepAt(1_400L),
        )
        assertEquals(30f, midSecond.solidCoord, 0.001f)
        assertEquals(10f, midSecond.fadeCoord, 0.001f)
    }

    @Test
    fun seekingBackwardReusesBoundsAndPreservesGapsBetweenWords() {
        val line = LyricVisualLine(0, 3, 0f, 120f, 0f, 40f, isRtl = false)
        val segments = List(3) { i -> ResolvedLyricSegment(i, i + 1, i * 100L, (i + 1) * 100L) }
        var queries = 0
        val layout = LyricSweepLayout(line, segments, 12f, segmentBounds = { start, end ->
            queries++
            if (start == 1) null else start * 40f to end * 40f
        })
        val gap = assertIs<VisualLineSweep.Partial>(layout.sweepAt(150L))
        assertEquals(32f, gap.solidCoord, 0.001f)
        assertEquals(44f, gap.fadeCoord, 0.001f)
        assertEquals(VisualLineSweep.Full(line), layout.sweepAt(350L))
        assertEquals(gap, layout.sweepAt(150L))
        assertNull(layout.sweepAt(0L))
        assertEquals(3, queries)
    }

    private fun assertEquals(expected: Float, actual: Float, tolerance: Float) {
        assertTrue(
            kotlin.math.abs(expected - actual) <= tolerance,
            "Expected $expected ± $tolerance, got $actual",
        )
    }
}
