package com.zxhhyj.music.domain.stats

import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.currentDateParts
import com.zxhhyj.music.domain.playback.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import com.zxhhyj.music.data.stats.PlaybackStatsRepository

/**
 * 播放统计采集器：监听播放器状态，按「歌曲 + 实际收听时长」生成播放记录。
 *
 * 采集口径：
 * - 切歌时结算上一首；暂停超过 5 分钟也结算，恢复后算新的一次播放；
 * - 用进度增量累计收听时长，跳转（前进/后退）不计入；
 * - 一次播放至少听 5 秒才入库，避免快速切歌污染统计；
 * - 记录在本地日期（`currentDateParts`）落库，便于按天聚合。
 *
 * Playback statistics collector: watches the player and turns "song + actual listened time" into a
 * record. A record is settled when switching songs or after 5 minutes paused, progress deltas
 * accumulate listening time (seeks ignored), plays shorter than 5 seconds are dropped, and the local
 * date is captured for daily aggregation.
 */
object PlaybackStatsTracker {

    private const val MIN_LISTENED_MS = 5_000L
    private const val PAUSE_RESET_MS = 5 * 60_000L
    private const val MAX_PROGRESS_STEP_MS = 5_000

    private var started = false
    private var sessionSong: SongBean? = null
    private var sessionKey: String? = null
    private var listenedMs = 0L
    private var lastProgress = 0
    private var pausedAt = 0L

    fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        PlatformLog.d("PlaybackStats", "tracker started")
        scope.launch {
            while (true) {
                delay(1_000)
                try {
                    tick()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    PlatformLog.e("PlaybackStats", "tick failed", e)
                }
            }
        }
    }

    private fun tick() {
        val song = PlayerManager.currentSong.value
        val key = song?.let { PlaybackStatsRepository.songKey(it) }
        if (key != sessionKey) {
            finishSession()
            if (song != null && key != null) {
                sessionSong = song
                sessionKey = key
                listenedMs = 0
                lastProgress = 0
                pausedAt = 0
            }
            return
        }
        if (song == null || sessionSong == null) return

        val paused = PlayerManager.pause.value
        val progress = PlayerManager.progress.value
        if (paused) {
            if (pausedAt == 0L) {
                pausedAt = now()
            } else if (now() - pausedAt >= PAUSE_RESET_MS) {
                finishSession()
            }
            return
        }
        pausedAt = 0
        if (progress > lastProgress) {
            val delta = progress - lastProgress
            if (delta <= MAX_PROGRESS_STEP_MS) listenedMs += delta
        }
        lastProgress = progress
    }

    private fun finishSession() {
        val song = sessionSong
        val key = sessionKey
        sessionSong = null
        sessionKey = null
        if (song == null || key == null) return
        if (listenedMs < MIN_LISTENED_MS) return
        val duration = PlayerManager.duration.value
        val date = currentDateParts()
        PlaybackStatsRepository.add(
            PlaybackRecord(
                songKey = key,
                songName = song.songName,
                artistName = song.artistName,
                albumName = song.albumName,
                coverUrl = song.coverUrl,
                sourceId = song.sourceId,
                data = song.data,
                year = date.year,
                month = date.month,
                day = date.day,
                listenedMs = listenedMs,
                completed = duration > 0 && lastProgress >= duration - 3_000,
            )
        )
        listenedMs = 0
        lastProgress = 0
    }

    @OptIn(ExperimentalTime::class)
    private fun now(): Long = Clock.System.now().toEpochMilliseconds()
}
