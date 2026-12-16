package com.zxhhyj.music.ui.screen.play

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.ui.basic.AppContinuousSlider
import com.zxhhyj.ui.basic.AppSliderColors

internal data class PlaybackScrubTrack(val song: PlaybackSongKey, val index: Int)

/** 同一首歌在队列中的不同位置是不同的拖动目标。 / Separate occurrences of a song are separate scrub targets. */
internal fun playbackScrubTrack(song: PlaybackSongKey?, index: Int): PlaybackScrubTrack? =
    song?.takeIf { index >= 0 }?.let { PlaybackScrubTrack(it, index) }

/** 局部拖动预览；完成后清空草稿，不能重复提交或应用到另一首歌。 / Local drag preview consumed once and never applied to a different track. */
internal class PlaybackScrubDraft(private val track: PlaybackScrubTrack?) {
    private var disposed = false
    var fraction by mutableStateOf<Float?>(null)
        private set

    fun preview(value: Float) {
        if (!disposed && track != null && value.isFinite()) fraction = value.coerceIn(0f, 1f)
    }

    fun discard() {
        fraction = null
    }

    fun dispose() {
        disposed = true
        discard()
    }

    fun finish(currentTrack: PlaybackScrubTrack?, durationMs: Int, enabled: Boolean): Int? {
        val target = fraction
        discard()
        if (target == null || !enabled || durationMs <= 0 || track != currentTrack) return null
        return target.toPositionMs(durationMs)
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
    fun Slider(modifier: Modifier, colors: AppSliderColors) {
        key(track, enabled) {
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
    DisposableEffect(draft) {
        onDispose { draft.dispose() }
    }
    val preview = draft.fraction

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

private fun Float.toPositionMs(durationMs: Int): Int = (toDouble() * durationMs).toInt().coerceIn(0, durationMs)
