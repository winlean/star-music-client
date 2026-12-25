package com.zxhhyj.music.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import com.zxhhyj.music.domain.playback.lyrics.ResolvedLyricSegment
import com.zxhhyj.ui.basic.Text
import kotlin.math.abs
import kotlinx.coroutines.flow.first

internal const val WORD_SWEEP_UNLIT_ALPHA_FACTOR = 0.42f

/**
 * 基于外部进度与帧时间戳的轻量单调插值时钟：
 * - 正常播放时按帧线性外推，保持零累计漂移与无回跳；
 * - 外部进度大幅跳变（seek / 缓冲纠正）时立即对齐；
 * - 外部进度停滞时在 [maxExtrapolationMs] 处封顶，避免失控前冲。
 */
internal class LyricPlaybackClock(
    private val resyncThresholdMs: Long = 350L,
    private val maxExtrapolationMs: Long = 500L,
) {
    private var anchorPlaybackMs: Long = 0L
    private var anchorFrameNanos: Long = -1L
    private var lastDisplayedMs: Long = 0L
    private var hasAnchor: Boolean = false

    fun updateAnchor(playbackMs: Long, frameNanos: Long, paused: Boolean): Long {
        val clamped = playbackMs.coerceAtLeast(0L)
        if (!hasAnchor || paused || frameNanos < 0L || anchorFrameNanos < 0L) {
            anchorPlaybackMs = clamped
            anchorFrameNanos = frameNanos
            lastDisplayedMs = clamped
            hasAnchor = true
            return clamped
        }
        val predicted = predictedMs(frameNanos)
        if (abs(clamped - predicted) > resyncThresholdMs || clamped < anchorPlaybackMs) {
            anchorPlaybackMs = clamped
            anchorFrameNanos = frameNanos
            lastDisplayedMs = clamped
            return clamped
        }
        anchorPlaybackMs = clamped
        anchorFrameNanos = frameNanos
        // 若外部报告略低于刚插值出的帧时间，短暂停住等待追上，避免往回抖动且不累积漂移。
        val next = maxOf(clamped, lastDisplayedMs)
        lastDisplayedMs = next
        return next
    }

    fun currentMs(frameNanos: Long, paused: Boolean): Long {
        if (!hasAnchor) return 0L
        if (paused || frameNanos < 0L || anchorFrameNanos < 0L) return lastDisplayedMs
        val next = maxOf(predictedMs(frameNanos), lastDisplayedMs)
        lastDisplayedMs = next
        return next
    }

    fun exhausted(frameNanos: Long): Boolean =
        hasAnchor && (frameNanos - anchorFrameNanos) / 1_000_000L >= maxExtrapolationMs

    private fun predictedMs(frameNanos: Long): Long {
        val elapsedMs = ((frameNanos - anchorFrameNanos).coerceAtLeast(0L) / 1_000_000L)
            .coerceAtMost(maxExtrapolationMs)
        return anchorPlaybackMs + elapsedMs
    }
}

/** 单个视觉行的字符区间与排版边界，供纯 Kotlin 扫光算法与绘制层复用。 */
internal data class LyricVisualLine(
    val startIndex: Int,
    val endIndex: Int,
    val left: Float,
    val right: Float,
    val clipTop: Float,
    val clipBottom: Float,
    val isRtl: Boolean,
)

internal sealed interface VisualLineSweep {
    val line: LyricVisualLine

    data class Full(override val line: LyricVisualLine) : VisualLineSweep

    data class Partial(
        override val line: LyricVisualLine,
        val solidCoord: Float,
        val fadeCoord: Float,
        val isRtl: Boolean,
    ) : VisualLineSweep
}

/** 文字位置和方向只随排版变化。跨行的逐字段按字符在各行的占比分配时间。 */
internal class LyricSweepLayout(
    private val line: LyricVisualLine,
    segments: List<ResolvedLyricSegment>,
    featherPx: Float,
    segmentBounds: (start: Int, end: Int) -> Pair<Float, Float>?,
    segmentIsRtl: (start: Int) -> Boolean = { line.isRtl },
) {
    private class Part(
        val segment: ResolvedLyricSegment,
        val startFraction: Float,
        val endFraction: Float,
        val bounds: Pair<Float, Float>?,
        val rtl: Boolean,
    )

    private val width = line.right - line.left
    private val feather = minOf(featherPx.coerceAtLeast(1f), width)
    private val full = VisualLineSweep.Full(line)
    private val parts = buildList {
        for (segment in segments) {
            if (segment.endIndex <= line.startIndex) continue
            if (segment.startIndex >= line.endIndex) break
            val start = maxOf(segment.startIndex, line.startIndex)
            val end = minOf(segment.endIndex, line.endIndex)
            if (start >= end) continue
            val length = (segment.endIndex - segment.startIndex).toFloat()
            add(Part(
                segment,
                (start - segment.startIndex) / length,
                (end - segment.startIndex) / length,
                segmentBounds(start, end),
                segmentIsRtl(start),
            ))
        }
    }

    fun sweepAt(playbackMs: Long): VisualLineSweep? {
        if (width <= 0f || parts.isEmpty()) return null
        var edge = Float.NaN
        var rtl = line.isRtl
        for (part in parts) {
            val segment = part.segment
            val duration = segment.endMs - segment.startMs
            val fraction = when {
                playbackMs < segment.startMs -> 0f
                duration <= 0 -> 1f
                else -> (playbackMs - segment.startMs).toFloat() / duration
            }
            val bounds = part.bounds
            if (fraction >= part.endFraction) {
                if (bounds != null) {
                    rtl = part.rtl
                    edge = if (rtl) bounds.first else bounds.second
                }
                continue
            }
            // 在段落间隙或空白字符处停在前一段的末尾。
            if (fraction > part.startFraction && bounds != null) {
                val progress = (fraction - part.startFraction) / (part.endFraction - part.startFraction)
                rtl = part.rtl
                val distance = (bounds.second - bounds.first) * progress
                edge = if (rtl) bounds.second - distance else bounds.first + distance
            }
            if (edge.isNaN()) return null
            val ratio = (if (rtl) line.right - edge else edge - line.left) / width
            if (ratio <= 0f) return null
            if (ratio >= 1f) return full
            val direction = if (rtl) -1f else 1f
            return VisualLineSweep.Partial(
                line, edge - direction * feather * (1f - ratio), edge + direction * feather * ratio, rtl,
            )
        }
        return full
    }
}

private val sweepColors = listOf(Color.White, Color.White.copy(alpha = 0f))
private val rtlSweepColors = sweepColors.reversed()

@Composable
internal fun WordSweepLyricText(
    modifier: Modifier,
    text: String,
    segments: List<ResolvedLyricSegment>,
    liveTimeMs: () -> Long,
    paused: Boolean,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight?,
) {
    val endMs = remember(segments) { segments.maxOf { it.endMs } }
    val smoothTimeMs = rememberSmoothLyricTimeMs(liveTimeMs, paused, endMs)
    var layoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        modifier = modifier.drawWithCache {
            val layout = layoutResult
            if (layout == null || size.width <= 0f || size.height <= 0f) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }
            val featherPx = fontSize.toPx() * 0.85f
            val lines = layout.extractVisualLines(size.height).map { line ->
                LyricSweepLayout(
                    line, segments, featherPx,
                    segmentBounds = { start, end -> layout.segmentHorizontalBounds(start, end, line) },
                    segmentIsRtl = { start -> layout.getBidiRunDirection(start) == ResolvedTextDirection.Rtl },
                )
            }
            onDrawWithContent {
                drawContent()
                val time = smoothTimeMs.value
                for (prepared in lines) {
                    val sweep = prepared.sweepAt(time) ?: continue
                    val line = sweep.line
                    if (line.clipBottom <= line.clipTop) continue
                    clipRect(0f, line.clipTop, size.width, line.clipBottom) {
                        when (sweep) {
                            is VisualLineSweep.Full -> drawText(layout, color = Color.White)
                            is VisualLineSweep.Partial -> {
                                // 渐变直接绘制到字形，省去每帧的离屏遮罩。
                                val brush = Brush.horizontalGradient(
                                    colors = if (sweep.isRtl) rtlSweepColors else sweepColors,
                                    startX = minOf(sweep.solidCoord, sweep.fadeCoord),
                                    endX = maxOf(sweep.solidCoord, sweep.fadeCoord),
                                )
                                drawText(layout, brush = brush, alpha = 1f)
                            }
                        }
                    }
                }
            }
        },
        text = text,
        color = Color.White.copy(alpha = WORD_SWEEP_UNLIT_ALPHA_FACTOR),
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        textAlign = TextAlign.Left,
        onTextLayout = { layoutResult = it },
    )
}

@Composable
private fun rememberSmoothLyricTimeMs(
    liveTimeMs: () -> Long,
    paused: Boolean,
    endMs: Long,
): State<Long> {
    if (paused) return rememberUpdatedState(liveTimeMs().coerceAtLeast(0L))
    val latestTime by rememberUpdatedState(liveTimeMs)
    val displayTimeMs = remember { mutableLongStateOf(liveTimeMs().coerceAtLeast(0L)) }

    LaunchedEffect(endMs) {
        val clock = LyricPlaybackClock()
        var lastReported = Long.MIN_VALUE
        while (true) {
            val idle = withFrameNanos { frameNanos ->
                val reported = latestTime().coerceAtLeast(0L)
                val next = if (reported != lastReported) {
                    lastReported = reported
                    clock.updateAnchor(reported, frameNanos, paused = false)
                } else {
                    clock.currentMs(frameNanos, paused = false)
                }
                displayTimeMs.longValue = minOf(next, endMs)
                next >= endMs || clock.exhausted(frameNanos)
            }
            // 间奏或缓冲时停止申请下一帧，进度跳转或恢复播放再唤醒。
            if (idle) {
                snapshotFlow { latestTime().coerceAtLeast(0L) }
                    .first { it != lastReported && it < endMs }
            }
        }
    }
    return displayTimeMs
}

private fun TextLayoutResult.extractVisualLines(viewportHeight: Float): List<LyricVisualLine> {
    val count = lineCount
    if (count == 0) return emptyList()
    val lines = ArrayList<LyricVisualLine>(count)
    for (index in 0 until count) {
        val start = getLineStart(index)
        val end = getLineEnd(index, visibleEnd = false)
        val clipTop = if (index == 0) {
            0f
        } else {
            (getLineBottom(index - 1) + getLineTop(index)) * 0.5f
        }
        val clipBottom = if (index == count - 1) {
            maxOf(getLineBottom(index), viewportHeight)
        } else {
            (getLineBottom(index) + getLineTop(index + 1)) * 0.5f
        }
        val dir = if (start < layoutInput.text.length) {
            getParagraphDirection(start)
        } else {
            ResolvedTextDirection.Ltr
        }
        lines += LyricVisualLine(
            startIndex = start,
            endIndex = end,
            left = getLineLeft(index),
            right = getLineRight(index),
            clipTop = clipTop,
            clipBottom = clipBottom,
            isRtl = dir == ResolvedTextDirection.Rtl,
        )
    }
    return lines
}

private fun TextLayoutResult.segmentHorizontalBounds(
    overlapStart: Int,
    overlapEnd: Int,
    line: LyricVisualLine,
): Pair<Float, Float>? {
    val textLength = layoutInput.text.length
    if (textLength == 0 || overlapStart >= overlapEnd) return null
    val start = overlapStart.coerceIn(0, textLength - 1)
    val endExclusive = overlapEnd.coerceIn(start + 1, textLength)
    var minLeft = Float.POSITIVE_INFINITY
    var maxRight = Float.NEGATIVE_INFINITY
    for (index in start until endExclusive) {
        val box = getBoundingBox(index)
        if (box.right > box.left && box.bottom > line.clipTop && box.top < line.clipBottom) {
            if (box.left < minLeft) minLeft = box.left
            if (box.right > maxRight) maxRight = box.right
        }
    }
    if (!minLeft.isFinite() || !maxRight.isFinite() || maxRight <= minLeft) return null
    return minLeft.coerceIn(line.left, line.right) to maxRight.coerceIn(line.left, line.right)
}
