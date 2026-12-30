package com.zxhhyj.music.app.startup

import androidx.compose.runtime.snapshotFlow
import com.zxhhyj.music.app.preloadKeyValueStores
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.StarMusicCloudProviderFactory
import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.sae.data.media.MediaLibraryLocalMediaStore
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.local.LocalMediaSourceProviderFactory
import com.zxhhyj.music.domain.library.MediaCatalogState
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.backfillCachedPlaybackMetadata
import com.zxhhyj.music.data.media.cache.clearLegacyEmbeddedLocalArtwork
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.sae.domain.model.media.ScanResult
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.LocalMediaSource
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.music.domain.model.playlist.PlayMemoryBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.stats.PlaybackStatsTracker
import com.zxhhyj.sae.platform.MusicPlayer
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.sae.platform.PlaybackTuning
import com.zxhhyj.sae.platform.audio.ResamplerQuality
import com.zxhhyj.music.platform.PlatformHooks
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.mediaLibrary
import com.zxhhyj.music.platform.platformLocalStoreCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** 各端直接构建运行清单：播放后端、媒体源、prepare 钩子与启动任务在此固定，平台只追加自己的启动任务。 / Each platform builds the runtime manifest directly: the player, media sources, prepare hooks and startup order are fixed here; platforms only append their own startup tasks. */
internal fun createRuntimePlan(
    createPlayer: () -> MusicPlayer,
    extraStartup: List<RuntimeStartup> = emptyList(),
): RuntimePlan {
    val mediaSources: List<MediaSourceProviderFactory> = buildList {
        add(LocalMediaSourceProviderFactory(platformLocalStoreCapabilities) { MediaLibraryLocalMediaStore(mediaLibrary) })
        // Navidrome 只由原生端提供；wasm 的 actual 返回 null，添加入口随之消失。
        // Navidrome comes from native platforms only; the wasm actual returns null, so its entry never appears.
        navidromeMediaSourceFactory()?.let(::add)
        add(StarMusicCloudProviderFactory())
    }
    val prepare = listOf(localHooksPrepare, playbackTuningPrepare)
    val startup = (
        listOf(
            settingsStartup,
            libraryStartup,
            mediaIndexStartup,
            authStartup,
        ) + extraStartup + listOf(
            playbackStartup,
            playbackMemoryObservation,
        )
    ).sortedBy { it.order }
    require(startup.any { it.id == StartupPipeline.SETTINGS && it.order == StartupOrder.Settings }) {
        "App needs a settings startup task"
    }
    require(startup.any { it.id == StartupPipeline.MEDIA_INDEX && it.order == StartupOrder.MediaIndex }) {
        "App needs a media-index startup task"
    }
    // 只有支持本地存储的平台才要求挂上本地源。浏览器没有文件系统访问权限
    // （platformLocalStoreCapabilities 为空），wasm 端只保留云端曲库。
    if (platformLocalStoreCapabilities.isNotEmpty()) {
        require(mediaSources.any { it.type == LocalMediaSource.providerType }) {
            "App needs the local media source"
        }
    }
    return RuntimePlan(
        playerFactory = createPlayer,
        mediaSources = mediaSources,
        prepare = prepare,
        startup = startup,
    )
}

// The local source list intentionally excludes account-bound sources until validation.
private val restoringCloudLibrary = MutableStateFlow(false)
internal val cloudLibraryRestorePending = restoringCloudLibrary.asStateFlow()

private val settingsStartup = RuntimeStartup(StartupPipeline.SETTINGS, StartupOrder.Settings) {
    PlatformLog.d("Startup", "settings: database start")
    graph.database.initialize()
    PlatformLog.d("Startup", "settings: database done")
    preloadKeyValueStores()
    restoringCloudLibrary.value = StarMusicAuthRepository.storedSession != null
    PlatformLog.d("Startup", "settings: key-value preload done")
    graph.player.restoreAudioSettings()
}

private val libraryStartup = RuntimeStartup(StartupPipeline.LIBRARY, StartupOrder.Library) { graph.library.ensureLoaded() }

private val mediaIndexStartup = RuntimeStartup(StartupPipeline.MEDIA_INDEX, StartupOrder.MediaIndex) {
    val legacyArtwork = clearLegacyEmbeddedLocalArtwork()
    if (legacyArtwork > 0) {
        SettingsController.PendingLocalCoverRescan = true
    }
    MediaLibraryController.initializeIndex(scope)
    PlatformLog.d("MediaIndex", "index initialized")
    val backfilled = backfillCachedPlaybackMetadata()
    PlatformLog.d("MediaIndex", "backfill complete")
    if (backfilled > 0) PlatformLog.d("RemoteMetadata", "backfilled $backfilled cached items")
    if (SettingsController.PendingLocalCoverRescan) {
        PlatformLog.d("MediaIndex", "pending local cover rescan (cleared=$legacyArtwork); rescanning")
        scope.launch {
            val result = MediaLibraryController.scan(MediaLibraryController.PROVIDER_LOCAL, fullRescan = true)
            if (result is ScanResult.Committed) {
                SettingsController.PendingLocalCoverRescan = false
            }
            PlatformLog.d("MediaIndex", "local cover rescan: $result")
        }
    }
}

private val localHooksPrepare: RuntimeContext.() -> Unit = {
    PlatformHooks.indexedLocalItemKeys = {
        awaitMediaIndex()
        MediaLibraryController.currentCatalog.sourceSongs(LOCAL_MEDIA_SOURCE_ID).map { it.data }
    }
}

private val authStartup = RuntimeStartup(StartupPipeline.AUTH, StartupOrder.Auth) {
    try {
        graph.auth.restoreSession()
        // Always observe subsequent logins, even for guests. Do not block playback on a full scan.
        startCloudLibrarySyncObserver(scope).invokeOnCompletion { restoringCloudLibrary.value = false }
    } catch (error: Throwable) {
        restoringCloudLibrary.value = false
        throw error
    }
}

/**
 * 始终运行的云曲库同步观察者：账号身份（用户、服务地址、会话代数）变化时重新同步。
 * 返回的 deferred 在启动时已登录的情况下，等首次同步结束后才完成；游客启动立即完成。
 */
internal data class CloudLibrarySyncIdentity(
    val subject: String?,
    val serverUrl: String?,
    val generation: Long,
)

internal fun startCloudLibrarySyncObserver(
    scope: CoroutineScope,
    identities: Flow<CloudLibrarySyncIdentity> = snapshotFlow {
        CloudLibrarySyncIdentity(
            subject = StarMusicAuthRepository.user?.sub,
            serverUrl = StarMusicAuthRepository.sessionServerUrl,
            generation = StarMusicAuthRepository.sessionGeneration,
        )
    },
    isLoggedIn: () -> Boolean = { StarMusicAuthRepository.isLoggedIn },
    sync: suspend () -> Unit = { MediaLibraryController.syncStarMusicCloud(force = false) },
): CompletableDeferred<Unit> {
    val initialSync = CompletableDeferred<Unit>()
    if (!isLoggedIn()) initialSync.complete(Unit)
    scope.launch {
        var initial = true
        identities.collectLatest { identity ->
            // 游客冷启动的初始空身份不触发同步；之后的退出（再次变为空）必须同步清理。
            if (initial) {
                initial = false
                if (identity.subject == null) {
                    initialSync.complete(Unit)
                    return@collectLatest
                }
            }
            try {
                sync()
            } catch (cancelled: CancellationException) {
                // A timeout inside sync is terminal for this attempt, cancellation by collectLatest is not.
                if (currentCoroutineContext().isActive) initialSync.complete(Unit)
                throw cancelled
            } catch (error: Exception) {
                PlatformLog.e("CloudLibrary", "Unable to synchronize cloud library", error)
            }
            // A superseded identity cancels the old sync. Wait for the replacement to settle.
            initialSync.complete(Unit)
        }
    }.invokeOnCompletion { initialSync.complete(Unit) }
    return initialSync
}

// 播放器只拿到读设置的 lambda，不需要认识 SettingRepository；后端模块因此可以位于 :core 之下。
// The player only receives lambdas that read settings, so it never needs to know SettingRepository
// and the backend module can sit below :core.
private val playbackTuningPrepare: RuntimeContext.() -> Unit = {
    SaeRuntime.playbackHooks.tuning = PlaybackTuning(
        purePlayback = { graph.settingsRepository.PurePlayback },
        crossfadeEnabled = { graph.settingsRepository.EnableCrossfade },
        crossfadeDurationMs = { graph.settingsRepository.CrossfadeDurationMs },
        outputSampleRate = { graph.settingsRepository.OutputSampleRate.takeIf { it > 0 } },
        playbackSpeed = { graph.settingsRepository.PlaybackSpeed.coerceIn(0.5f, 4f) },
        volumeBalanceEnabled = { graph.settingsRepository.EnableVolumeBalance },
        resamplerQuality = { ResamplerQuality.fromId(graph.settingsRepository.ResamplerQuality) },
        outputGain = {
            if (graph.settingsRepository.PlaybackMuted) 0f
            else (graph.settingsRepository.PlaybackVolume * SaeRuntime.audioDuckFactor).coerceIn(0f, 1f)
        },
    )
}

private val playbackStartup = RuntimeStartup(StartupPipeline.PLAYBACK, StartupOrder.Playback) {
    val player = graph.player
    val settings = graph.settingsRepository
    player.setPlayMode(settings.PlayMode)
    player.playMode.onEach { settings.PlayMode = it }.launchIn(scope)
    PlaybackStatsTracker.start(scope)
}

private val playbackMemoryObservation = RuntimeStartup("playback.memory.observe", StartupOrder.Playback) {
    val player = graph.player
    val settings = graph.settingsRepository
    val memory = settings.PlayMemory?.takeIf { settings.EnablePlayMemory }
    val catalog = (MediaLibraryController.catalog.value as? MediaCatalogState.Ready)?.catalog
    val restored = if (player.currentQueue.value.isEmpty()) {
        catalog?.let { memory?.restoreQueue(it::playableSong) }
    } else null
    if (restored != null) {
        if (settings.EnableAutoPlayMusic) player.play(restored.songs, restored.index)
        else player.install(restored.songs, restored.index)
    } else if (player.currentQueue.value.isEmpty() && memory?.songRefs.isNullOrEmpty() &&
        settings.EnableAutoPlayMusic && catalog != null && catalog.songs.isNotEmpty()
    ) {
        player.play(catalog.songs, 0)
    }

    var retained = restored
    var lastRefs = restored?.queueRefs.orEmpty()
    var lastIndex = restored?.index ?: -1
    var hadQueue = player.currentQueue.value.isNotEmpty()
    combine(player.currentQueue, player.index, snapshotFlow { settings.EnablePlayMemory }) { queue, index, enabled ->
        if (!enabled) return@combine
        if (queue.isNotEmpty() && index in queue.indices) {
            val refs = queue.map(MediaItem::ref)
            if (refs != lastRefs || index != lastIndex) {
                // 仅移动选中位置时保留暂不可播放的槽位，不把启动投影当作队列编辑。 / Cursor changes keep unavailable slots; a startup projection is not a queue edit.
                val currentRefs = settings.PlayMemory?.songRefs
                retained = retained?.takeIf { it.queueRefs == refs && it.memory.songRefs == currentRefs }
                settings.PlayMemory = retained?.withSelection(index) ?: PlayMemoryBean(index = index, songRefs = refs)
                lastRefs = refs
                lastIndex = index
            }
            hadQueue = true
        } else if (queue.isEmpty() && hadQueue) {
            settings.PlayMemory = null
            hadQueue = false
            retained = null
            lastRefs = emptyList()
            lastIndex = -1
        }
    }.launchIn(scope)
}

internal class RestoredPlaybackQueue(
    val songs: List<SongBean>,
    val index: Int,
    val memory: PlayMemoryBean,
    val queueRefs: List<MediaItemRef>,
    private val slots: List<Int>,
) {
    fun withSelection(index: Int): PlayMemoryBean = memory.copy(index = slots[index])
}

internal fun PlayMemoryBean.restoreQueue(resolvePlayable: (MediaItemRef) -> SongBean?): RestoredPlaybackQueue? {
    val refs = songRefs ?: return null
    val resolved = refs.mapIndexedNotNull { slot, ref -> resolvePlayable(ref)?.let { slot to it } }
    if (resolved.isEmpty()) return null
    val slots = resolved.map { it.first }
    return RestoredPlaybackQueue(
        songs = resolved.map { it.second },
        index = selectOccurrence(index ?: 0, slots),
        memory = this,
        queueRefs = slots.map { refs[it] },
        slots = slots,
    )
}

private fun selectOccurrence(preferred: Int, originalSlots: List<Int>): Int =
    originalSlots.indexOfFirst { it >= preferred }.takeIf { it >= 0 } ?: originalSlots.lastIndex
