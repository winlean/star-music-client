package com.zxhhyj.music.app

import com.zxhhyj.music.app.startup.RuntimeContext
import com.zxhhyj.music.app.startup.RuntimePlan
import com.zxhhyj.music.app.startup.StartupPipeline
import com.zxhhyj.music.app.startup.StartupStep
import com.zxhhyj.music.domain.auth.AuthController
import com.zxhhyj.music.data.library.libraryData
import com.zxhhyj.music.data.cache.AppCache
import com.zxhhyj.music.data.local.kv.KeyValueStores
import com.zxhhyj.music.data.media.installMediaSourceFactories
import com.zxhhyj.music.data.settings.settingsStore
import com.zxhhyj.music.domain.playback.PlaybackBackendBinding
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.platform.PlatformLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class SettingsStartupState { Loading, Ready, Failed }

/** 平台在界面出现前安装一次运行时清单。UI 只等待设置，旧媒体导入独立等待索引。 / Each platform installs its runtime plan once before rendering: the UI waits for settings, while legacy media import waits separately for the index. */
object AppInitializer {
    private var installed: RuntimePlan? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _settingsState = MutableStateFlow(SettingsStartupState.Loading)
    internal val settingsState = _settingsState.asStateFlow()
    private val mediaIndexReady = CompletableDeferred<Unit>()
    private val playbackReady = CompletableDeferred<Unit>()

    // The Android host waits for the playback pipeline before starting its foreground service.
    suspend fun awaitPlaybackReady() = playbackReady.await()

    internal fun initialize(plan: RuntimePlan) {
        if (installed != null) return
        installMediaSourceFactories(plan.mediaSources)
        PlaybackBackendBinding.install(plan.playerFactory)
        val graph = AppGraph.install()
        val context = RuntimeContext(graph, scope) { mediaIndexReady.await() }
        plan.prepare.forEach { it(context) }
        installed = plan
        PlatformLog.d("Startup", "initialize on ${PlatformInfo.platformName}")

        val steps = plan.startup.map { registration ->
            StartupStep(registration.id) { registration.run(context) }
        }
        scope.launch {
            try {
                StartupPipeline(steps).run(
                    onCompleted = { step ->
                        PlatformLog.d("Startup", "completed step '${step.name}'")
                        when (step.name) {
                            StartupPipeline.SETTINGS -> _settingsState.value = SettingsStartupState.Ready
                            StartupPipeline.MEDIA_INDEX -> mediaIndexReady.complete(Unit)
                        }
                    },
                    onFailed = { step, error ->
                        PlatformLog.e("Startup", "step '${step.name}' failed", error)
                        when (step.name) {
                            StartupPipeline.SETTINGS -> _settingsState.value = SettingsStartupState.Failed
                            StartupPipeline.MEDIA_INDEX -> mediaIndexReady.completeExceptionally(error)
                        }
                    },
                )
                playbackReady.complete(Unit)
            } catch (e: CancellationException) {
                _settingsState.compareAndSet(SettingsStartupState.Loading, SettingsStartupState.Failed)
                mediaIndexReady.completeExceptionally(e)
                playbackReady.completeExceptionally(e)
                throw e
            } catch (e: Throwable) {
                _settingsState.compareAndSet(SettingsStartupState.Loading, SettingsStartupState.Failed)
                mediaIndexReady.completeExceptionally(e)
                playbackReady.completeExceptionally(e)
                PlatformLog.e("Startup", "Cannot initialize application", e)
            }
        }
    }

    /** 后台触发一次键值落盘（Android 退到后台时用）。 / Flushes key-value writes in the background. */
    fun flushKeyValueStoresAsync() {
        scope.launch { KeyValueStores.flushAll() }
    }

    /** 后台触发一次业务库与键值落盘（各端退后台/页面隐藏时用）。 / Flushes pending app data and key-value writes in the background. */
    fun flushPendingWritesAsync() {
        if (_settingsState.value != SettingsStartupState.Ready) return
        scope.launch {
            try {
                libraryData.flush()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLog.e("Storage", "Failed to flush library data", e)
            }
        }
        scope.launch {
            try {
                KeyValueStores.flushAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PlatformLog.e("Storage", "Failed to flush key-value stores", e)
            }
        }
    }
}

/** 预载键值库与播放记录。 / Preloads key-value stores and playback records. */
internal suspend fun preloadKeyValueStores() {
    AppCache.preload()
    PlatformLog.d("Startup", "preload: app cache done")
    settingsStore.preload()
    PlatformLog.d("Startup", "preload: settings store done")
    AuthController.preloadStore()
    PlatformLog.d("Startup", "preload: auth store done")
    KeyValueStores.preloadAll()
    PlatformLog.d("Startup", "preload: all key-value stores done")
}

/** 退出前把待写数据落盘（业务库 + 键值）。 / Flushes pending writes before exit (app data + key-value). */
suspend fun flushPendingWrites() {
    libraryData.flush()
    KeyValueStores.flushAll()
}
