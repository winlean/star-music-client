@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING", "UNUSED_ANONYMOUS_PARAMETER")

package com.zxhhyj.music

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.window.ComposeArkUIViewController
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.zxhhyj.music.app.AppInitializer
import com.zxhhyj.music.app.StarMusicAppContent
import com.zxhhyj.music.app.startup.RuntimeStartup
import com.zxhhyj.music.app.startup.StartupOrder
import com.zxhhyj.music.app.startup.createRuntimePlan
import com.zxhhyj.music.data.media.SaeRuntime
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.di.initStarKoin
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.platform.OhosSystemBridge
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.music.platform.awaitOhosMediaBridgeReady
import com.zxhhyj.music.platform.mediaDataSource
import com.zxhhyj.music.platform.mediaHttpTransport
import com.zxhhyj.music.platform.mediaLibrary
import com.zxhhyj.music.platform.platformHttpClient
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.playback_error_unsupported_format
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.playback.PlaybackFormats
import com.zxhhyj.sae.platform.OhosAudioDecoderFactory
import com.zxhhyj.sae.platform.OhosAudioEvent
import com.zxhhyj.sae.platform.OhosAudioSinkFactory
import com.zxhhyj.sae.platform.audio.DefaultEffectRackFactory
import com.zxhhyj.sae.platform.createPcmF32MusicPlayer
import com.zxhhyj.sae.platform.setOhosMixWithOthers
import com.zxhhyj.sae.util.StableHash
import com.zxhhyj.music.ui.component.MusicToast
import org.jetbrains.compose.resources.getString
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.initMainHandler
import kotlinx.coroutines.launch
import kotlinx.coroutines.newFixedThreadPoolContext
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.RawSink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_env
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_value
import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.random.Random

@OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
fun createStarMusicArkUI(env: napi_env): napi_value {
    installOhosImageLoader()
    initMainHandler(env)
    initStarKoin()
    val audioEvents = OhosAudioInterruptCoordinator()
    val mediaSession = RuntimeStartup("ohos.media-session", StartupOrder.PlaybackListeners) {
        val player = graph.player
        snapshotFlow { SettingsController.EnableIsPlayingWithOtherApps }
            .distinctUntilChanged()
            .onEach { allowConcurrent ->
                if (!setOhosMixWithOthers(allowConcurrent)) {
                    PlatformLog.d("OhosAudio", "Failed to apply mixWithOthers=$allowConcurrent")
                }
                if (allowConcurrent) {
                    audioEvents.pausedByInterrupt = false
                    SaeRuntime.setAudioDucking(false)
                }
            }
            .launchIn(scope)
        audioEvents.bind(scope) { event ->
            val allowConcurrent = SettingsController.EnableIsPlayingWithOtherApps
            when (event) {
                OhosAudioEvent.InterruptPause -> {
                    SaeRuntime.setAudioDucking(false)
                    if (!allowConcurrent && !player.pause.value) {
                        audioEvents.pausedByInterrupt = true
                        player.pause()
                    }
                }
                OhosAudioEvent.InterruptStop -> {
                    SaeRuntime.setAudioDucking(false)
                    audioEvents.pausedByInterrupt = false
                    if (!allowConcurrent && !player.pause.value) {
                        player.pause()
                    }
                }
                OhosAudioEvent.BecomingNoisy -> {
                    SaeRuntime.setAudioDucking(false)
                    audioEvents.pausedByInterrupt = false
                    if (!player.pause.value) {
                        player.pause()
                    }
                }
                OhosAudioEvent.Duck -> {
                    if (!allowConcurrent && !player.pause.value) {
                        SaeRuntime.setAudioDucking(true)
                    }
                }
                OhosAudioEvent.UnDuck -> {
                    SaeRuntime.setAudioDucking(false)
                }
                OhosAudioEvent.Resume -> {
                    SaeRuntime.setAudioDucking(false)
                    if (audioEvents.pausedByInterrupt) {
                        audioEvents.pausedByInterrupt = false
                        player.start()
                    }
                }
            }
        }
        // 用户主动恢复播放或切歌时，清除临时打断与降音标记，避免后续系统 RESUME 误操作或音量卡低。
        player.pause.onEach { paused ->
            SaeRuntime.setAudioDucking(false)
            if (!paused) {
                audioEvents.pausedByInterrupt = false
                if (SettingsController.EnableIsPlayingWithOtherApps && !setOhosMixWithOthers(true)) {
                    PlatformLog.d("OhosAudio", "Failed to refresh mixWithOthers audio session")
                }
            }
        }.launchIn(scope)
        player.currentSong.onEach {
            audioEvents.pausedByInterrupt = false
            SaeRuntime.setAudioDucking(false)
        }.launchIn(scope)

        OhosSystemBridge.mediaCommandHandler = { action, positionMs ->
            when (action) {
                "play" -> player.start()
                "pause", "stop" -> player.pause()
                "playNext" -> player.skipToNext()
                "playPrevious" -> player.skipToPrevious()
                "seek" -> player.seekTo(positionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
            }
        }
        // 外部 viewData 音频文件：仅临时播放，不写入 local_roots.txt 或本地曲库索引。
        OhosSystemBridge.bindExternalUriHandler { uri ->
            scope.launch {
                playExternalOhosUri(uri)
            }
        }

        val coverCache = OhosAvSessionCoverCache(Path("/data/storage/el2/base/files/avsession-cover"))
        val resolvedHttpCover = MutableStateFlow<Pair<String, String>?>(null)
        scope.launch {
            player.currentSong
                .map { it?.coverUrl?.takeIf(::isHttpUrl) }
                .distinctUntilChanged()
                .collectLatest { url ->
                    if (url == null) {
                        resolvedHttpCover.value = null
                        return@collectLatest
                    }
                    if (resolvedHttpCover.value?.first == url) return@collectLatest
                    resolvedHttpCover.value = null
                    val localPath = coverCache.fetch(url)
                    if (localPath != null) {
                        resolvedHttpCover.value = url to localPath
                    }
                }
        }

        var lastPushedKey: String? = null
        var lastPushedTitle: String? = null
        var lastPushedArtist: String? = null
        var lastPushedAlbum: String? = null
        var lastPushedCoverUrl: String? = null
        var lastPushedPlaying: Boolean? = null
        var lastPushedDuration: Int = -1
        var lastPushedSpeed: Float = Float.NaN
        var lastPushedProgress: Int = -1
        val playbackState = combine(
            player.currentSong,
            player.pause,
            player.duration,
            player.progress,
            snapshotFlow { SettingsController.EffectivePlaybackSpeed },
        ) { song, paused, duration, progress, speed ->
            OhosPlaybackSnapshot(song, paused, duration, progress, speed)
        }
        combine(playbackState, resolvedHttpCover) { snapshot, httpCover ->
            val song = snapshot.song
            val paused = snapshot.paused
            val duration = snapshot.duration
            val progress = snapshot.progress
            val speed = snapshot.speed
            val playing = !paused && song != null
            val key = song?.data
            val title = song?.songName
            val artist = song?.artistName
            val album = song?.albumName
            val rawCoverUrl = song?.coverUrl
            val coverUrl = if (rawCoverUrl != null && isHttpUrl(rawCoverUrl)) {
                httpCover?.takeIf { it.first == rawCoverUrl }?.second
            } else {
                rawCoverUrl
            }
            val jumped = abs(progress - lastPushedProgress) >= 1_000
            val changed = key != lastPushedKey ||
                title != lastPushedTitle ||
                artist != lastPushedArtist ||
                album != lastPushedAlbum ||
                coverUrl != lastPushedCoverUrl ||
                playing != lastPushedPlaying ||
                duration != lastPushedDuration ||
                speed != lastPushedSpeed ||
                (progress == 0 && lastPushedProgress != 0) ||
                (!playing && progress != lastPushedProgress) ||
                jumped
            if (!changed) return@combine
            lastPushedKey = key
            lastPushedTitle = title
            lastPushedArtist = artist
            lastPushedAlbum = album
            lastPushedCoverUrl = coverUrl
            lastPushedPlaying = playing
            lastPushedDuration = duration
            lastPushedSpeed = speed
            lastPushedProgress = progress
            OhosSystemBridge.updatePlayback(
                hasSong = song != null,
                assetId = song?.data,
                title = title,
                artist = artist,
                album = album,
                coverUrl = coverUrl,
                durationMs = duration.toLong(),
                positionMs = progress.toLong(),
                playing = playing,
                speed = speed,
            )
        }.launchIn(scope)
    }
    AppInitializer.initialize(
        createRuntimePlan(
            createPlayer = {
                createPcmF32MusicPlayer(
                    decoderFactory = OhosAudioDecoderFactory(),
                    sinkFactory = OhosAudioSinkFactory(
                        onAudioEvent = audioEvents::emit,
                        spatialization = { OhosSystemBridge.spatialization },
                    ),
                    dataSource = mediaDataSource,
                    effectRackFactory = DefaultEffectRackFactory(),
                    hooks = SaeRuntime.playbackHooks,
                    // OHOS 的 kotlinx-coroutines fork 将 Dispatchers.IO 标为 internal；使用独立线程池隔离阻塞解码与 I/O。
                    dispatcher = newFixedThreadPoolContext(4, "ohos-pcm-io"),
                )
            },
            extraStartup = listOf(mediaSession),
        ),
    )
    return ComposeArkUIViewController(env) { StarMusicAppContent() }
}

/** 把 OHAudio 原生线程的打断 / 拔耳机事件安全切回主协程调度。 */
private class OhosAudioInterruptCoordinator {
    @Volatile
    var pausedByInterrupt: Boolean = false

    @Volatile
    private var scope: CoroutineScope? = null

    @Volatile
    private var handler: ((OhosAudioEvent) -> Unit)? = null

    fun bind(scope: CoroutineScope, handler: (OhosAudioEvent) -> Unit) {
        this.scope = scope
        this.handler = handler
    }

    fun emit(event: OhosAudioEvent) {
        val target = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val callback = handler ?: return
        target.launch { callback(event) }
    }
}

/** OHOS 没有 JVM ServiceLoader，显式复用共享 Ktor/Curl 客户端给 Coil。 */
private fun installOhosImageLoader() {
    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(KtorNetworkFetcherFactory(httpClient = { platformHttpClient }))
            }
            .build()
    }
}

private data class OhosPlaybackSnapshot(
    val song: com.zxhhyj.sae.domain.model.song.SongBean?,
    val paused: Boolean,
    val duration: Int,
    val progress: Int,
    val speed: Float,
)

private suspend fun playExternalOhosUri(uri: String) {
    try {
        if (!awaitOhosMediaBridgeReady()) {
            PlatformLog.d("OhosExternalOpen", "LocalMediaBridge unavailable for $uri")
            return
        }
        if (!PlaybackFormats.supportsFileName(uri)) {
            MusicToast.failure(getString(Res.string.playback_error_unsupported_format))
            return
        }
        val song = runCatching { mediaLibrary.readSong(uri, id = null) }.getOrNull() ?: run {
            if (mediaLibrary.resolvePlaybackUri(uri) == null) {
                PlatformLog.d("OhosExternalOpen", "Unable to open external uri: $uri")
                return
            }
            val title = mediaLibrary.fileNameWithoutExtension(uri).ifBlank { "Audio" }
            SongBean(
                coverUrl = null,
                albumName = null,
                artistName = null,
                duration = null,
                data = uri,
                dateModified = 0L,
                songName = title,
                size = 0L,
                id = null,
                bitrate = null,
                samplingRate = null,
                lyric = null,
                channels = 0,
                encoder = null,
                genre = null,
                bitDepth = null,
                sourceId = LOCAL_MEDIA_SOURCE_ID,
            )
        }
        PlayerManager.play(listOf(song), 0)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        PlatformLog.e("OhosExternalOpen", "Failed to open external audio: $uri", error)
    }
}

private fun isHttpUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

private class OhosAvSessionCoverCache(
    private val directory: Path,
    private val maxEntries: Int = 8,
    private val maxBytes: Long = 10L * 1024L * 1024L,
) {
    private val recent = ArrayDeque<String>()

    suspend fun fetch(url: String): String? {
        val name = "cover_${StableHash.sha256Hex(url).take(24)}.img"
        val target = Path(directory, name)
        if (SystemFileSystem.metadataOrNull(target)?.takeIf { it.isRegularFile }?.size?.let { it > 0L } == true) {
            record(name)
            return target.toString()
        }
        val temporary = Path(directory, ".cover-${Random.nextLong().toULong().toString(16)}.tmp")
        return try {
            SystemFileSystem.createDirectories(directory)
            val buffer = Buffer()
            val bounded = object : RawSink {
                private var written = 0L
                override fun write(source: Buffer, byteCount: Long) {
                    if (written + byteCount > maxBytes) {
                        throw IOException("AVSession cover exceeds size limit")
                    }
                    buffer.write(source, byteCount)
                    written += byteCount
                }

                override fun flush() = Unit
                override fun close() = Unit
            }.buffered()
            val response = mediaHttpTransport.execute(
                MediaHttpRequest("GET", url, readTimeoutMs = 15_000L),
                bounded,
            )
            bounded.flush()
            if (response.status !in 200..299 ||
                response.bytesReceived <= 0L ||
                (response.contentLength != null && response.contentLength != response.bytesReceived)
            ) return null
            val bytes = buffer.readByteArray()
            if (bytes.isEmpty()) return null
            SystemFileSystem.sink(temporary).buffered().use { it.write(bytes) }
            SystemFileSystem.atomicMove(temporary, target)
            record(name)
            target.toString()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } finally {
            runCatching { SystemFileSystem.delete(temporary, mustExist = false) }
        }
    }

    private fun record(fileName: String) {
        recent.remove(fileName)
        recent.addLast(fileName)
        while (recent.size > maxEntries) {
            val evicted = recent.removeFirst()
            runCatching { SystemFileSystem.delete(Path(directory, evicted), mustExist = false) }
        }
    }
}
