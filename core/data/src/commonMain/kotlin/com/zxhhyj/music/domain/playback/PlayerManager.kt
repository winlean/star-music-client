package com.zxhhyj.music.domain.playback

import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.music.domain.library.MediaDownloadController
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.model.media.toMediaItem
import com.zxhhyj.music.domain.model.media.toSongBean
import com.zxhhyj.sae.domain.playback.DefaultPlaybackEngine
import com.zxhhyj.sae.domain.model.playback.PlayMode
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.sae.domain.playback.PlaybackEngine
import com.zxhhyj.sae.platform.Equalizer
import com.zxhhyj.sae.platform.SpatialAudioControl
import com.zxhhyj.sae.platform.audio.AudioCapabilities
import com.zxhhyj.sae.platform.audio.AudioLevelSnapshot
import com.zxhhyj.sae.platform.audio.AudioPipelineInfo
import com.zxhhyj.music.platform.mediaDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.zxhhyj.sae.domain.playback.StarAudioEngine

/**
 * 播放器门面。
 *
 * 队列、播放模式和播放源解析已经下沉到 [PlaybackEngine]；这里只保留
 * 当前 UI 使用的 SongBean 适配层与现有公开 API。
 * Player facade; queue/mode/source-resolution live in the PlaybackEngine abstraction.
 */
object PlayerManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // SAE 组合入口：队列与媒体调度共用同一个 StarAudioEngine（由 core 的 SaeRuntime 构造）。    // SAE composition: the queue shares the same StarAudioEngine as media dispatch (built by core's SaeRuntime).
    private val engine: PlaybackEngine get() = SaeRuntime.engine.playbackEngine

    /** 平台能力；UI 用它 gate 入口。/ Platform capabilities for UI gating. */
    val capabilities: AudioCapabilities get() = engine.capabilities

    /** 可选均衡器能力；不支持时为 null。/ Optional equalizer capability; null when unsupported. */
    val equalizer: Equalizer? get() = engine.equalizer

    /** 可选空间音效控制。/ Optional spatial-audio controls. */
    val spatialAudio: SpatialAudioControl? get() = engine.spatialAudio

    /** 音频管线快照（输出参数、解码器能力）。/ Audio pipeline snapshot (output, decoder). */
    fun audioPipelineInfo(): AudioPipelineInfo? = engine.audioPipelineInfo()

    /** 实时输出电平快照（未播放或引擎不支持时为 null）。/ Live output level snapshot; null when idle or unsupported. */
    fun audioLevel(): AudioLevelSnapshot? = engine.audioLevel()

    /** 当前曲目的回放增益（dB；无标签或未加载时为 null）。/ Active track ReplayGain in dB; null if unavailable. */
    fun activeReplayGainDb(): Float? = engine.activeReplayGainDb()

    /** 输出参数设置变化后重新配置当前曲目。/ Reapplies output settings to the current track. */
    fun reconfigureOutput() = engine.reconfigureOutput()

    val playMode: StateFlow<PlayMode> get() = engine.playMode

    val currentSong: StateFlow<SongBean?> = engine.currentItem
        .map { it?.toSongBean() }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val playlist: StateFlow<List<SongBean>?> = engine.queue
        .map { items -> items.takeIf { it.isNotEmpty() }?.map { it.toSongBean() } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val currentQueue: StateFlow<List<MediaItem>> get() = engine.queue

    val index: StateFlow<Int> get() = engine.index
    val duration: StateFlow<Int> get() = engine.duration
    val progress: StateFlow<Int> get() = engine.progress
    val pause: StateFlow<Boolean> get() = engine.paused

    /**
     * 播放错误事件。领域层只负责上报，提示文案与展示方式由 UI 层决定（AppRoot 统一订阅）。     * Playback error events; the domain only reports them, while AppRoot subscribes and decides how to
     * present the message.
     */
    private val _errors = MutableSharedFlow<PlaybackError>(extraBufferCapacity = 8)
    val errors: SharedFlow<PlaybackError> = _errors.asSharedFlow()

    init {
        scope.launch {
            engine.errors.collect { error -> _errors.tryEmit(error) }
        }
        // 平台播放器只上报「文件已缓存」，标签回填由领域层处理。        // Platform players only report "file cached"; the domain layer performs the tag backfill.
        SaeRuntime.playbackHooks.onPlaybackFileCached = { _, _, sourceId, itemKey ->
            MediaDownloadController.onCached(sourceId, itemKey)
        }
        SaeRuntime.playbackHooks.onPlaybackDownloadProgress = { sourceId, itemKey, fraction ->
            MediaDownloadController.onPlaybackProgress(sourceId, itemKey, fraction)
        }
        SaeRuntime.playbackHooks.onPlaybackDownloadStopped = MediaDownloadController::onPlaybackStopped
    }

    /** 设置预载完成后再恢复 DSP，不能由系统冷启动提前读取设置。/ Restores DSP after settings preload, not when the OS first touches the player. */
    fun restoreAudioSettings() {
        applyStoredEqualizer()
        applyStoredSpatial()
    }

    private fun applyStoredSpatial() {
        if (!capabilities.spatial) return
        val spatial = spatialAudio ?: return
        spatial.setWidth(SettingsController.SpatialWidth)
        spatial.setEnableSpatial(SettingsController.EnableSpatialAudio)
    }

    private fun applyStoredEqualizer() {
        if (!capabilities.equalizer) return
        val equalizer = engine.equalizer ?: return
        equalizer.setEnableEqualizer(SettingsController.EnableEqualizer)
        val config = SettingsController.EqualizerConfig
        if (config != null && config.size == equalizer.getNumberOfBands()) {
            config.forEachIndexed { index, level ->
                equalizer.setBandLevel(index, level)
            }
        }
    }

    /**
     * 编辑云端标签前的下载：解析播放源并确保缓存落地，进度写入 [MediaDownloadController]。     * Pre-download for cloud tag editing: resolves the playback source, caches it, and reports progress.
     */
    suspend fun ensureCached(song: SongBean): String? {
        val ref = song.toMediaItem().ref
        val source = when (val result = MediaLibraryController.resolvePlayback(ref)) {
            is com.zxhhyj.sae.domain.model.media.ProviderResult.Success -> result.value
            is com.zxhhyj.sae.domain.model.media.ProviderResult.Failure -> {
                MediaDownloadController.onFailed(ref.sourceId, ref.itemKey, result.error.message)
                return null
            }
        }
        return try {
            mediaDataSource.localize(source) { fraction ->
                MediaDownloadController.onProgress(ref.sourceId, ref.itemKey, fraction)
            }.also {
                // TagEditingService updates the metadata after the edit. Avoid racing it with a second read.
                MediaDownloadController.markCached(ref.sourceId, ref.itemKey)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            MediaDownloadController.onEditCancelled(ref.sourceId, ref.itemKey)
            throw e
        } catch (e: Exception) {
            MediaDownloadController.onFailed(ref.sourceId, ref.itemKey, e.message)
            null
        }
    }

    fun setPlayMode(playMode: PlayMode) {
        engine.setPlayMode(playMode)
    }

    fun play(list: List<SongBean>, index: Int) {
        val items = list.map { it.toMediaItem() }
        engine.play(items, index)
    }

    fun install(list: List<SongBean>, index: Int) {
        val items = list.map { it.toMediaItem() }
        engine.install(items, index)
    }

    fun seekTo(position: Int) {
        engine.seekTo(position)
    }

    fun skipToPrevious() {
        engine.skipToPrevious()
    }

    fun skipToNext() {
        engine.skipToNext()
    }

    fun start() {
        engine.start()
    }

    fun pause() {
        engine.pause()
    }

    fun addNextPlay(song: SongBean) {
        engine.addNext(song.toMediaItem())
    }

    fun removeSong(song: SongBean) {
        engine.remove(MediaItemRef(song.sourceId ?: LOCAL_MEDIA_SOURCE_ID, song.data))
    }

    fun removeQueueOccurrence(index: Int, song: SongBean) =
        engine.removeAt(index, MediaItemRef(song.sourceId ?: LOCAL_MEDIA_SOURCE_ID, song.data))

    fun removePermanentlyDeleted(ref: MediaItemRef) = engine.remove(ref)

    /** 用回填后的条目替换队列与当前项，让播放层立即显示真实标签。/ Replace queue and current item with the enriched one so the player shows real tags immediately. */
    fun updateItem(item: MediaItem) = engine.updateItem(item)

    fun clearPlayList() {
        engine.clear()
    }
}
