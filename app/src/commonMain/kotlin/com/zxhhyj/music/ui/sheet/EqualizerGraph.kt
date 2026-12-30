package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val graphHeight = 176.dp
private val inset = 14.dp

@Composable
internal fun EqualizerGraph(tuning: EqualizerTuning) {
    val colors = StarTheme.colors
    val range = tuning.range
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = StarTheme.spacing.sm)
                .padding(top = StarTheme.spacing.xs, bottom = StarTheme.spacing.md),
        ) {
            Box(
                modifier = Modifier.width(29.dp).height(graphHeight).padding(vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                val axis = StarTheme.typography.caption.copy(fontSize = 11.sp)
                Text("+${range.last / 100}", Modifier.align(Alignment.TopCenter), color = colors.onSurfaceVariant, style = axis)
                Text("0", color = colors.onSurfaceVariant, style = axis)
                Text("${range.first / 100}", Modifier.align(Alignment.BottomCenter), color = colors.onSurfaceVariant, style = axis)
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val count = tuning.frequencies.size
                val width = maxOf(maxWidth, 28.dp * count)
                Column(Modifier.horizontalScroll(rememberScrollState()).width(width)) {
                    Box(Modifier.fillMaxWidth().height(graphHeight)) {
                        GainCurve(tuning, Modifier.fillMaxSize())
                        Row(Modifier.fillMaxSize()) {
                            tuning.frequencies.forEachIndexed { index, hz ->
                                val level = tuning.levels[index]
                                val description = stringResource(eqBandDescription(hz))
                                Box(
                                    Modifier.weight(1f).fillMaxHeight()
                                        .semantics {
                                            contentDescription = "$hz Hz · $description"
                                            stateDescription = formatEqGainDb(level)
                                            selected = tuning.selected == index
                                            progressBarRangeInfo = ProgressBarRangeInfo(
                                                level / 100f, (range.first / 100f)..(range.last / 100f),
                                            )
                                            setProgress {
                                                tuning.adjust(index, (it * 10).roundToInt() * 10)
                                                tuning.commit()
                                                true
                                            }
                                        }
                                        .bandDrag(tuning, index)
                                        .clickable { tuning.select(index) },
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        tuning.frequencies.forEachIndexed { index, hz ->
                            Text(
                                text = shortFrequency(hz),
                                modifier = Modifier.weight(1f).clickable { tuning.select(index) }
                                    .padding(vertical = StarTheme.spacing.xs),
                                color = if (tuning.selected == index) colors.primary else colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.bandDrag(tuning: EqualizerTuning, band: Int) = pointerInput(tuning, band) {
    // Follow relative movement so touching a lane never jumps the gain to the finger position.
    val span = tuning.range.last - tuning.range.first
    var start = 0
    var travel = 0f
    try {
        detectVerticalDragGestures(
            onDragStart = {
                tuning.select(band)
                start = tuning.levels[band]
                travel = 0f
            },
            onDragEnd = tuning::commit,
            onDragCancel = tuning::commit,
        ) { change, delta ->
            change.consume()
            travel += delta
            val adjustment = -travel * span / (size.height - 2 * inset.toPx()).coerceAtLeast(1f)
            tuning.adjust(band, start + (adjustment / 10).roundToInt() * 10)
        }
    } finally {
        tuning.commit()
    }
}

@Composable
private fun GainCurve(tuning: EqualizerTuning, modifier: Modifier) {
    val colors = StarTheme.colors
    Canvas(modifier) {
        val range = tuning.range
        val levels = tuning.levels
        val step = size.width / levels.size
        val margin = inset.toPx()
        fun x(index: Int) = step * (index + 0.5f)
        fun y(level: Int) = margin + (size.height - 2 * margin) * (range.last - level) / (range.last - range.first)
        val zero = y(0)
        val accent = colors.primary
        val guide = colors.onSurface.copy(alpha = 0.09f)
        val hairline = 1.dp.toPx()
        for (level in listOf(range.last, range.last / 2, 0, range.first / 2, range.first)) {
            drawLine(
                if (level == 0) colors.onSurfaceVariant.copy(alpha = 0.42f) else guide,
                Offset(0f, y(level)), Offset(size.width, y(level)), hairline,
            )
        }
        levels.indices.forEach { i ->
            drawLine(guide, Offset(x(i), margin), Offset(x(i), size.height - margin), hairline)
        }
        val lane = minOf(26.dp.toPx(), step - 2.dp.toPx())
        drawRoundRect(
            accent.copy(alpha = 0.08f), Offset(x(tuning.selected) - lane / 2, 0f), Size(lane, size.height),
            androidx.compose.ui.geometry.CornerRadius(lane / 2),
        )
        val path = Path().apply {
            moveTo(x(0), y(levels.first()))
            for (i in 1..levels.lastIndex) lineTo(x(i), y(levels[i]))
        }
        drawPath(path, accent, style = Stroke(2.dp.toPx()))
        path.lineTo(x(levels.lastIndex), zero)
        path.lineTo(x(0), zero)
        path.close()
        drawPath(path, accent.copy(alpha = 0.10f))
        levels.forEachIndexed { index, gain ->
            val point = Offset(x(index), y(gain))
            val active = index == tuning.selected
            drawCircle(accent, (if (active) 8.dp else 5.dp).toPx(), point)
            drawCircle(if (active) colors.onPrimary else colors.surface, 3.dp.toPx(), point)
        }
    }
}
