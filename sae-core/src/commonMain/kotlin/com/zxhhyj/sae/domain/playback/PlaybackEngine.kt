package com.zxhhyj.sae.domain.playback
import com.zxhhyj.sae.domain.model.playback.PlayMode

import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.model.playback.PlaybackErrorCode
import com.zxhhyj.sae.platform.Equalizer
import com.zxhhyj.sae.platform.MusicPlayer
import com.zxhhyj.sae.platform.SpatialAudioControl
import com.zxhhyj.sae.platform.audio.AudioCapabilities
import com.zxhhyj.sae.platform.audio.AudioLevelSnapshot
import com.zxhhyj.sae.platform.audio.AudioPipelineInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/**
 * 播放引擎抽象：队列、播放模式、播放源解析和进度统一在一个层次处理。
 * Playback engine abstraction that owns queue/mode/source-resolution state.
 */
interface PlaybackEngine {
    /** 平台能力；UI 用它 gate 入口。 / Platform capabilities for UI gating. */
    val capabilities: AudioCapabilities

    /** 可选均衡器能力；不支持时为 null。 / Optional equalizer capability; null when unsupported. */
    val equalizer: Equalizer?

    /** 可选空间音效控制；不支持时为 null。 / Optional spatial-audio controls; null when unsupported. */
    val spatialAudio: SpatialAudioControl? get() = null

    /** 音频管线快照；不支持时为 null。 / Audio pipeline snapshot; null when unsupported. */
    fun audioPipelineInfo(): AudioPipelineInfo? = null

    /** 当前输出电平快照。 / Live output level snapshot. */
    fun audioLevel(): AudioLevelSnapshot? = null

    /** 当前曲目回放增益（dB）。 / Active track ReplayGain in dB. */
    fun activeReplayGainDb(): Float? = null

    /** 输出参数设置变化后重新配置当前曲目。 / Reapplies output settings to the current track. */
    fun reconfigureOutput() {}

    val playMode: StateFlow<PlayMode>
    val queue: StateFlow<List<MediaItem>>
    val currentItem: StateFlow<MediaItem?>
    val index: StateFlow<Int>
    val duration: StateFlow<Int>
    val progress: StateFlow<Int>
    val paused: StateFlow<Boolean>
    val errors: SharedFlow<PlaybackError>

    fun setPlayMode(mode: PlayMode)
    fun play(items: List<MediaItem>, index: Int)
    fun install(items: List<MediaItem>, index: Int)
    fun start()
    fun pause()
    fun seekTo(positionMs: Int)
    fun skipToNext()
    fun skipToPrevious()
    fun addNext(item: MediaItem)
    fun remove(item: MediaItemRef)
    fun removeAt(index: Int, expected: MediaItemRef)
    fun updateItem(item: MediaItem)

    fun clear()
    fun release()
}

/**
 * 默认播放引擎。
 *
 * - 队列使用 MediaItemRef 作为身份；
 * - 播放前通过 resolver 向媒体引擎解析 PlaybackSource；
 * - 播放失败/Provider 失败通过 errors 流上报给 UI。
 * Default playback engine with provider-aware source resolution.
 */
@OptIn(kotlin.time.ExperimentalTime::class)
class DefaultPlaybackEngine(
    private val player: MusicPlayer,
    private val resolvePlayback: suspend (MediaItemRef) -> ProviderResult<PlaybackSource>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    /** 票据过期判定用的当前时间；测试可注入固定时钟。 */
    private val nowMillis: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
) : PlaybackEngine {

    private val _playMode = MutableStateFlow(PlayMode.LIST_LOOP)
    override val playMode: StateFlow<PlayMode> = _playMode.asStateFlow()

    private val _queue = MutableStateFlow<List<MediaItem>>(emptyList())
    override val queue: StateFlow<List<MediaItem>> = _queue.asStateFlow()

    private val _currentItem = MutableStateFlow<MediaItem?>(null)
    override val currentItem: StateFlow<MediaItem?> = _currentItem.asStateFlow()

    private val _index = MutableStateFlow(-1)
    override val index: StateFlow<Int> = _index.asStateFlow()

    override val duration: StateFlow<Int> = player.songDurationFlow
    override val progress: StateFlow<Int> = player.currentProgressFlow
    override val paused: StateFlow<Boolean> = player.pauseFlow

    private val _errors = MutableSharedFlow<PlaybackError>(extraBufferCapacity = 8)
    override val errors: SharedFlow<PlaybackError> = _errors.asSharedFlow()

    override val capabilities: AudioCapabilities get() = player.capabilities
    override val equalizer: Equalizer? get() = player.equalizer
    override val spatialAudio: SpatialAudioControl? get() = player.spatialAudio

    override fun audioPipelineInfo(): AudioPipelineInfo? = player.audioPipelineInfo()

    override fun audioLevel(): AudioLevelSnapshot? = player.audioLevel()

    override fun activeReplayGainDb(): Float? = player.activeReplayGainDb()

    override fun reconfigureOutput() = player.reconfigureOutput()

    private val controls = Mutex()
    private var loadJob: Job? = null
    private var pendingRequest: SourceRequest? = null
    private var preparedRef: MediaItemRef? = null
    private var preparedSource: PlaybackSource? = null
    private var desiredPlaying = false
    /** 下载失败重试一次后，尽量把播放位置恢复回来。 */
    private var pendingSeekMs: Int? = null
    private val retriedRefs = mutableSetOf<MediaItemRef>()

    private class SourceRequest(val ref: MediaItemRef)

    init {
        player.completionListener = {
            control {
                if (isCurrentSourcePrepared() && desiredPlaying) playbackCompleted()
            }
        }
        player.errorListener = { error ->
            control {
                val item = _currentItem.value
                val expiredConfirmed = preparedSource?.let { source ->
                    source.expiresAtEpochMs?.let { expires -> nowMillis() >= expires } == true
                } == true
                val retryable = error.code == PlaybackErrorCode.TICKET_EXPIRED && expiredConfirmed &&
                    item != null && isCurrentSourcePrepared() && retriedRefs.add(item.ref)
                if (retryable) {
                    // 票据可能在播放中途过期：重新解析一次，并只给这次请求恢复原位置。
                    val wasPlaying = desiredPlaying
                    preparedRef = null
                    load(item, wasPlaying, resumePositionMs = player.currentProgressFlow.value)
                } else if (isCurrentSourcePrepared()) {
                    desiredPlaying = false
                    // 播放器可能已经释放底层资源（例如 Web Audio 元素），失效缓存以便再次播放时重新解析。
                    preparedRef = null
                    preparedSource = null
                    _errors.tryEmit(error)
                }
            }
        }
    }

    /** 平台指令和解析结果共用串行边界，解析本身不占锁。 / Serializes platform commands and resolution handoff, without locking during resolution. */
    private fun control(action: () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            controls.withLock {
                ensureActive()
                action()
            }
        }
    }

    private fun isCurrentSourcePrepared(): Boolean =
        preparedRef != null && preparedRef == _currentItem.value?.ref

    override fun setPlayMode(mode: PlayMode) {
        _playMode.value = mode
    }

    override fun play(items: List<MediaItem>, index: Int) = control {
        select(items, index, playWhenReady = true)
    }

    override fun install(items: List<MediaItem>, index: Int) = control {
        select(items, index, playWhenReady = false)
    }

    private fun select(items: List<MediaItem>, index: Int, playWhenReady: Boolean) {
        if (items.isEmpty()) {
            clearSelection()
            return
        }
        val safeIndex = index.coerceIn(0, items.lastIndex)
        retriedRefs.clear()
        _queue.value = items
        _index.value = safeIndex
        _currentItem.value = items[safeIndex]
        load(items[safeIndex], playWhenReady, resumePositionMs = null)
    }

    private fun load(item: MediaItem, playWhenReady: Boolean, resumePositionMs: Int? = null) {
        desiredPlaying = playWhenReady
        // 恢复位置属于当前这次请求；切歌、清空队列或取消解析后不得继承。
        pendingSeekMs = resumePositionMs
        loadJob?.cancel()
        preparedRef = null
        preparedSource = null
        val request = SourceRequest(item.ref)
        pendingRequest = request
        loadJob = scope.launch {
            val result = try {
                resolveWithFreshTicket(request.ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                controls.withLock {
                    ensureActive()
                    if (pendingRequest === request) resolutionFailed(PlaybackError(PlaybackErrorCode.UNKNOWN, failure.message))
                }
                return@launch
            }
            controls.withLock {
                ensureActive()
                if (pendingRequest !== request) return@withLock
                loadJob = null
                pendingRequest = null
                when (result) {
                    is ProviderResult.Failure -> resolutionFailed(
                        if (result.error.code == ProviderErrorCode.LOCAL_FILE_UNAVAILABLE) {
                            PlaybackError(PlaybackErrorCode.LOCAL_FILE_UNAVAILABLE)
                        } else if (result.error.code == ProviderErrorCode.UNSUPPORTED) {
                            PlaybackError(PlaybackErrorCode.UNSUPPORTED_FORMAT, result.error.message)
                        } else {
                            PlaybackError(PlaybackErrorCode.UNKNOWN, result.error.message)
                        },
                    )
                    is ProviderResult.Success -> {
                        preparedRef = request.ref
                        preparedSource = result.value
                        player.prepare(result.value, desiredPlaying)
                        pendingSeekMs?.let { position ->
                            pendingSeekMs = null
                            player.seekTo(position)
                        }
                    }
                }
            }
        }
    }

    /**
     * 解析播放源；票据已过期时只重取一次。
     *
     * 认证过期、账号切换、套餐拒绝仍由 provider 的账号校验兜底：这里只处理"签名 URL 快到期/已过期"，
     * 不把 401 当成可重试错误无限循环。
     */
    private suspend fun resolveWithFreshTicket(ref: MediaItemRef): ProviderResult<PlaybackSource> {
        val first = resolvePlayback(ref)
        if (first !is ProviderResult.Success || !isTicketExpired(first.value)) return first
        val second = resolvePlayback(ref)
        return if (second is ProviderResult.Success && !isTicketExpired(second.value)) second
        else ProviderResult.Failure(ProviderError(ProviderErrorCode.UNAUTHORIZED, "playback ticket expired"))
    }

    private fun isTicketExpired(source: PlaybackSource): Boolean {
        val expires = source.expiresAtEpochMs ?: return false
        return nowMillis() >= expires - TICKET_REFRESH_SKEW_MS
    }

    private fun resolutionFailed(error: PlaybackError) {
        loadJob = null
        pendingRequest = null
        preparedSource = null
        pendingSeekMs = null
        desiredPlaying = false
        player.pause()
        _errors.tryEmit(error)
    }

    override fun start() = control {
        val item = _currentItem.value ?: return@control
        desiredPlaying = true
        when {
            isCurrentSourcePrepared() -> player.start()
            loadJob?.isActive == true -> Unit
            else -> load(item, playWhenReady = true)
        }
    }

    override fun pause() = control {
        desiredPlaying = false
        player.pause()
    }

    override fun seekTo(positionMs: Int) = control {
        // 解析完成前平台可能仍持有上一首歌；忽略这次跳转而非发给旧源。 / Until handoff the platform may still hold the previous track; never seek that source.
        if (isCurrentSourcePrepared()) player.seekTo(positionMs.coerceAtLeast(0))
    }

    override fun skipToNext() = control {
        when (_playMode.value) {
            PlayMode.RANDOM -> playRandom()
            PlayMode.SINGLE_LOOP, PlayMode.LIST_LOOP -> {
                val items = _queue.value
                if (items.isEmpty()) return@control
                val next = if (_index.value >= items.lastIndex) 0 else _index.value + 1
                select(items, next, playWhenReady = true)
            }
        }
    }

    override fun skipToPrevious() = control {
        val items = _queue.value
        if (items.isEmpty()) return@control
        when (_playMode.value) {
            PlayMode.RANDOM -> playRandom()
            PlayMode.SINGLE_LOOP, PlayMode.LIST_LOOP -> {
                val previous = if (_index.value <= 0) items.lastIndex else _index.value - 1
                select(items, previous, playWhenReady = true)
            }
        }
    }

    private fun playRandom() {
        val items = _queue.value
        if (items.isEmpty()) return
        val next = if (items.size == 1) {
            0
        } else {
            val picked = Random.nextInt(items.size - 1)
            if (picked >= _index.value) picked + 1 else picked
        }
        select(items, next, playWhenReady = true)
    }

    private fun playbackCompleted() {
        when (_playMode.value) {
            PlayMode.SINGLE_LOOP -> {
                player.seekTo(0)
                player.start()
            }

            PlayMode.LIST_LOOP -> {
                val items = _queue.value
                if (items.isEmpty()) return
                val next = if (_index.value >= items.lastIndex) 0 else _index.value + 1
                select(items, next, playWhenReady = true)
            }

            PlayMode.RANDOM -> playRandom()
        }
    }

    override fun addNext(item: MediaItem) = control {
        val items = _queue.value
        if (items.isEmpty()) {
            select(listOf(item), 0, playWhenReady = true)
            return@control
        }
        val insertion = (_index.value + 1).coerceIn(0, items.size)
        _queue.value = items.toMutableList().apply { add(insertion, item) }
    }

    override fun updateItem(item: MediaItem) = control {
        _queue.update { queue ->
            queue.map { if (it.ref == item.ref) item else it }
        }
        _currentItem.update { current ->
            if (current?.ref == item.ref) item else current
        }
    }

    override fun remove(item: MediaItemRef) = control {
        val items = _queue.value
        removeOccurrences(items) { index -> items[index].ref == item }
    }

    override fun removeAt(index: Int, expected: MediaItemRef) = control {
        val items = _queue.value
        if (items.getOrNull(index)?.ref != expected) return@control
        removeOccurrences(items) { it == index }
    }

    private inline fun removeOccurrences(items: List<MediaItem>, remove: (Int) -> Boolean) {
        val current = _index.value
        val kept = items.indices.filterNot(remove)
        if (kept.size == items.size) return
        if (kept.isEmpty()) {
            clearSelection()
            return
        }

        val currentPosition = kept.indexOf(current)
        val next = currentPosition.takeIf { it >= 0 }
            ?: kept.indexOfFirst { it > current }.takeIf { it >= 0 }
            ?: kept.lastIndex
        val updated = kept.map(items::get)
        _queue.value = updated
        _index.value = next
        if (currentPosition < 0) {
            _currentItem.value = updated[next]
            load(updated[next], playWhenReady = desiredPlaying)
        }
    }

    override fun clear() = control(::clearSelection)

    private fun clearSelection() {
        pendingRequest = null
        loadJob?.cancel()
        loadJob = null
        preparedRef = null
        desiredPlaying = false
        player.clearSource()
        _queue.value = emptyList()
        _currentItem.value = null
        _index.value = -1
    }

    override fun release() = control {
        clearSelection()
        player.release()
        scope.cancel()
    }
}

/** 提前多久把票据视为过期（秒级网络与解码启动余量）。 */
private const val TICKET_REFRESH_SKEW_MS: Long = 30_000L
