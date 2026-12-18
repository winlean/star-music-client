package com.zxhhyj.music.ui.screen.play

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.ui.basic.AppContinuousSlider
import com.zxhhyj.ui.basic.AppSliderColors
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class PlaybackScrubTrack(val song: PlaybackSongKey, val index: Int)

/** 同一首歌在队列中的不同位置是不同的拖动目标。 / Separate occurrences of a song are separate scrub targets. */
internal fun playbackScrubTrack(song: PlaybackSongKey?, index: Int): PlaybackScrubTrack? =
    song?.takeIf { index >= 0 }?.let { PlaybackScrubTrack(it, index) }

/** 局部拖动预览；完成后清空草稿，不能重复提交或应用到另一首歌。 / Local drag preview consumed once and never applied to a different track. */
internal class PlaybackScrubDraft(private val track: PlaybackScrubTrack?) {
    private var disposed = false
    var fraction by mutableStateOf<Float?>(null)
        private set

    /** 松手后等待播放器把 progress 更新到目标值；期间继续显示目标位置，避免先弹回旧进度。 */
    var heldFraction by mutableStateOf<Float?>(null)
        private set

    fun preview(value: Float) {
        if (!disposed && track != null && value.isFinite()) {
            fraction = value.coerceIn(0f, 1f)
            heldFraction = null
        }
    }

    fun discard() {
        fraction = null
        heldFraction = null
    }

    fun dispose() {
        disposed = true
        discard()
    }

    fun finish(currentTrack: PlaybackScrubTrack?, durationMs: Int, enabled: Boolean): Int? {
        val target = fraction
        fraction = null
        if (target == null || !enabled || durationMs <= 0 || track != currentTrack) {
            heldFraction = null
            return null
        }
        heldFraction = target
        return target.toPositionMs(durationMs)
    }

    fun releaseHold(fraction: Float) {
        if (heldFraction == fraction) heldFraction = null
    }
}

internal class PlaybackScrubUi(
    val positionMs: Int,
    val durationMs: Int,
    private val track: PlaybackScrubTrack?,
    private val enabled: Boolean,
    private val fraction: Float,
    private val updatePreview: (Float) -> Unit,
    private val finish: () -> Unit,
    private val discard: () -> Unit,
) {
    @Composable
    fun Slider(
        modifier: Modifier,
        colors: AppSliderColors,
        legacyArtwork: Boolean = false,
    ) {
        key(track, enabled) {
            if (legacyArtwork) {
                LegacyArtworkSlider(
                    fraction = fraction,
                    enabled = enabled,
                    modifier = modifier,
                    colors = colors,
                    onValueChange = updatePreview,
                    onValueChangeFinished = finish,
                    onValueChangeCancelled = discard,
                )
            } else {
                AppContinuousSlider(
                    value = fraction,
                    enabled = enabled,
                    onValueChange = updatePreview,
                    onValueChangeFinished = finish,
                    onValueChangeCancelled = discard,
                    modifier = modifier,
                    colors = colors,
                )
            }
        }
    }
}

/** 全屏和宽屏播放栏只在拖动完成后跳转，不改变播放或暂停意图。 / Both player surfaces seek only on release without changing playback intent. */
@Composable
internal fun rememberPlaybackScrub(
    track: PlaybackScrubTrack?,
    progressMs: Int,
    durationMs: Int,
    active: Boolean = true,
): PlaybackScrubUi {
    val duration = durationMs.coerceAtLeast(0)
    val progress = progressMs.coerceIn(0, duration)
    val enabled = active && track != null && duration > 0
    val draft = remember(track, enabled) { PlaybackScrubDraft(track) }
    val latestTrack by rememberUpdatedState(track)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestProgress by rememberUpdatedState(progress)
    DisposableEffect(draft) {
        onDispose { draft.dispose() }
    }
    val held = draft.heldFraction
    LaunchedEffect(held, duration) {
        val target = held ?: return@LaunchedEffect
        val targetMs = target.toPositionMs(duration)
        if (abs(latestProgress - targetMs) <= HOLD_MATCH_TOLERANCE_MS) {
            draft.releaseHold(target)
            return@LaunchedEffect
        }
        withTimeoutOrNull(HOLD_TIMEOUT_MS) {
            snapshotFlow { latestProgress }
                .filter { abs(it - targetMs) <= HOLD_MATCH_TOLERANCE_MS }
                .first()
        }
        draft.releaseHold(target)
    }
    val preview = draft.fraction ?: held

    return PlaybackScrubUi(
        positionMs = preview?.toPositionMs(duration) ?: progress,
        durationMs = duration,
        track = track,
        enabled = enabled,
        fraction = preview ?: (progress.toDouble() / duration.coerceAtLeast(1)).toFloat(),
        updatePreview = { value ->
            if (latestEnabled && track == latestTrack) draft.preview(value)
        },
        finish = {
            // 渲染状态可能还未收到切歌通知；从播放队列核对最新的曲目和位置。 / The UI may not have observed a track change yet; validate against the live queue.
            val index = PlayerManager.index.value
            val ref = PlayerManager.currentQueue.value.getOrNull(index)?.ref
            val currentTrack = playbackScrubTrack(ref?.let { PlaybackSongKey(it.sourceId, it.itemKey) }, index)
            val canCommit = latestEnabled && track == latestTrack
            draft.finish(currentTrack, PlayerManager.duration.value, canCommit)?.let(PlayerManager::seekTo)
        },
        discard = draft::discard,
    )
}

/**
 * Gitee star-music 播放页的进度条外观：6dp 轨道、16dp 纯白滑块、2dp 阴影。
 * 交互和语义仍由透明的 [AppContinuousSlider] 负责；它原有 20dp 玻璃/按压光晕不用于播放页。
 */
@Composable
private fun LegacyArtworkSlider(
    fraction: Float,
    enabled: Boolean,
    modifier: Modifier,
    colors: AppSliderColors,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    onValueChangeCancelled: () -> Unit,
) {
    val value = fraction.coerceIn(0f, 1f)
    val thumbSize = 16.dp
    BoxWithConstraints(
        modifier = modifier.height(48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val thumbPx = with(LocalDensity.current) { thumbSize.toPx() }
        val travelPx = (constraints.maxWidth - thumbPx).coerceAtLeast(0f)
        val thumbColor = if (enabled) colors.thumb else colors.disabledThumb
        val activeColor = if (enabled) colors.activeTrack else colors.disabledActiveTrack
        val inactiveColor = if (enabled) colors.inactiveTrack else colors.disabledInactiveTrack

        Canvas(Modifier.matchParentSize()) {
            val radius = thumbPx / 2f
            val centerY = size.height / 2f
            val stroke = 6.dp.toPx()
            drawLine(inactiveColor, Offset(0f, centerY), Offset(size.width, centerY), stroke, StrokeCap.Round)
            if (enabled) {
                drawLine(
                    activeColor,
                    Offset(0f, centerY),
                    Offset(radius + travelPx * value, centerY),
                    stroke,
                    StrokeCap.Round,
                )
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset((travelPx * value).roundToInt(), 0) }
                .size(thumbSize)
                .shadow(2.dp, CircleShape, clip = false)
                .background(thumbColor, CircleShape),
        )
        AppContinuousSlider(
            value = value,
            enabled = enabled,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            onValueChangeCancelled = onValueChangeCancelled,
            colors = colors,
            modifier = Modifier.matchParentSize().alpha(0f),
        )
    }
}

private const val HOLD_MATCH_TOLERANCE_MS = 150
private const val HOLD_TIMEOUT_MS = 1_000L

private fun Float.toPositionMs(durationMs: Int): Int = (toDouble() * durationMs).toInt().coerceIn(0, durationMs)
