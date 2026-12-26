package com.zxhhyj.music.data.stats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.music.platform.PlatformLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * 播放记录仓库：内存里保留最近 [MAX_RECORDS] 条供 UI 同步读取，落盘走 Storm 的 `playback_record` 表。
 *
 * 读取时 `id DESC` 取最近若干条；只使用当前 Storm 基线，不导入任何历史 KV 数据。
 */
object PlaybackStatsRepository {

    /** 最多保留多少条记录；超出后丢弃最旧的。 / Maximum retained records; older ones are dropped. */
    const val MAX_RECORDS: Int = 1000

    private val store = StormPlaybackStatsStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val loadMutex = Mutex()
    private var loaded = false

    /** 最近记录，最新的在前；Compose 可直接观察。 / Recent records, newest first; observable by Compose. */
    var records: List<PlaybackRecord> by mutableStateOf(emptyList())
        private set

    /** 进入统计页时延迟加载；启动不再同步读取大量历史封面。 */
    suspend fun ensureLoaded() {
        if (loaded) return
        loadMutex.withLock {
            if (loaded) return
            try {
                val pending = records
                records = (pending + store.load()).distinct().take(MAX_RECORDS)
                loaded = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                PlatformLog.e("PlaybackStats", "preload failed", e)
            }
        }
    }

    /** 歌曲稳定键，与播放统计的聚合口径一致。 / Stable song key shared by the stats aggregation. */
    fun songKey(song: SongBean): String = song.storageKey()

    fun add(record: PlaybackRecord) {
        records = (listOf(record) + records).take(MAX_RECORDS)
        scope.launch {
            try {
                store.append(record)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                PlatformLog.e("PlaybackStats", "append failed", e)
            }
        }
    }

    fun clear() {
        records = emptyList()
        scope.launch {
            try {
                store.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                PlatformLog.e("PlaybackStats", "clear failed", e)
            }
        }
    }
}
