package com.zxhhyj.music.data.library

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.platform.PlatformLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.zxhhyj.music.platform.KeyValueStore

/** 独立持久化的用户数据域。 / Independently persisted user data. */
enum class LibraryDomain {
    PLAYLISTS,
    HIDDEN_SONGS,
}

/**
 * 合并写入器：把同一数据域的连续写入合并成一次串行落盘。
 * - 写入：先更新内存状态并标脏，同一批写入只落盘一次。
 * - [flush]：等待当前所有脏域写完，测试与关闭流程依赖它。
 * - 失败：保留内存状态并把该域标脏，等待下一次写入或 flush 重试。
 * Coalescing async writer: serializes domain writes, keeps in-memory state on failure and retries later.
 */
class LibraryWriter(
    private val scope: CoroutineScope,
    private val save: suspend (LibraryDomain) -> Unit,
    private val onError: (LibraryDomain, Throwable) -> Unit,
) {
    private val dirty = MutableStateFlow<Set<LibraryDomain>>(emptySet())
    private val drainMutex = Mutex()
    private var drainJob: Job? = null

    fun markDirty(domain: LibraryDomain) {
        dirty.update { it + domain }
        if (drainJob?.isActive != true) {
            drainJob = scope.launch { drain() }
        }
    }

    suspend fun flush() {
        drain()
    }

    private suspend fun drain() {
        drainMutex.withLock {
            while (true) {
                val domains = dirty.value
                if (domains.isEmpty()) return
                dirty.update { it - domains }
                var failed = false
                for (domain in domains) {
                    try {
                        save(domain)
                    } catch (e: CancellationException) {
                        dirty.update { it + domains }
                        throw e
                    } catch (e: Exception) {
                        failed = true
                        dirty.update { it + domain }
                        onError(domain, e)
                    }
                }
                if (failed) return
            }
        }
    }
}

/**
 * 应用数据仓库：把 Storm 库里的快照暴露成 Compose 可观察状态，修改异步持久化。
 * - [ensureLoaded]：首次加载后等待完成，重复调用幂等。
 * - 写入：立即更新内存状态，再交给 [LibraryWriter] 合并落盘。
 * Compose-observable app-data repository backed by the Storm library store.
 */
@Stable
class LibraryDataRepository internal constructor(
    private val store: LibraryStore,
    private val scope: CoroutineScope,
) {
    private val loadMutex = Mutex()
    private var loadCompleted = CompletableDeferred<Unit>()

    private var loaded by mutableStateOf(false)

    /** 是否已完成首次加载。 */
    val isLoaded: Boolean get() = loaded

    /** 最近一次加载错误；加载成功后清空。 / Last load error, or null after a successful load. */
    private var loadFailure by mutableStateOf<String?>(null)
    val loadError: String? get() = loadFailure

    private var playlistsState by mutableStateOf<List<PlayListBean>>(emptyList())
    private var hiddenSongsState by mutableStateOf<List<SongBean>>(emptyList())

    /** 最近一次持久化的数据，用于跳过重复写入。 / Last persisted user data, used to skip redundant writes. */
    private val persisted = mutableMapOf<LibraryDomain, Any?>()

    val playList: List<PlayListBean> get() = playlistsState
    val hiddenSongs: List<SongBean> get() = hiddenSongsState

    private val writer = LibraryWriter(
        scope = scope,
        save = { domain -> persist(domain) },
        onError = { domain, error ->
            PlatformLog.e("LibraryStore", "persist $domain failed; in-memory state kept", error)
        },
    )

    /** 加载并等待完成；重复调用幂等。 / Loads and awaits completion; idempotent. */
    suspend fun ensureLoaded() {
        if (!loaded) {
            loadMutex.withLock {
                if (!loaded) loadLocked()
            }
        }
        loadCompleted.await()
    }

    /**
     * 加载失败后重试：重置加载状态，重新读取快照，并清空 [loadError]。
     */
    suspend fun retryLoad() {
        loadMutex.withLock {
            loaded = false
            loadFailure = null
            if (loadCompleted.isCompleted) {
                loadCompleted = CompletableDeferred()
            }
            loadLocked()
        }
        loadCompleted.await()
    }

    private suspend fun loadLocked() {
        try {
            store.initialize()
            val snapshot = store.loadUserData()
            applySnapshot(snapshot)
            loaded = true
            loadFailure = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 加载失败放行：记录日志，让 UI 从空数据开始而不是一直转圈。            // Fail open: log, then let the UI start with the empty fallback instead of hanging.
            loadFailure = e.message ?: e::class.simpleName
            loaded = true
            PlatformLog.e("LibraryStore", "load failed", e)
        } finally {
            if (loaded) loadCompleted.complete(Unit)
        }
    }

    private fun applySnapshot(snapshot: LibrarySnapshot) {
        playlistsState = snapshot.playlists
        hiddenSongsState = snapshot.hiddenSongs
        persisted[LibraryDomain.PLAYLISTS] = snapshot.playlists
        persisted[LibraryDomain.HIDDEN_SONGS] = snapshot.hiddenSongs
    }

    // ---- 仓库使用的状态写入器 ----

    fun updatePlaylists(value: List<PlayListBean>) {
        if (value == playlistsState) return
        playlistsState = value
        writer.markDirty(LibraryDomain.PLAYLISTS)
    }

    fun updateHiddenSongs(value: List<SongBean>) {
        if (value == hiddenSongsState) return
        hiddenSongsState = value
        writer.markDirty(LibraryDomain.HIDDEN_SONGS)
    }

    private suspend fun persist(domain: LibraryDomain) {
        when (domain) {
            LibraryDomain.PLAYLISTS -> {
                val value = playlistsState
                if (persisted[domain] == value) return
                store.savePlaylists(value)
                persisted[domain] = value
            }

            LibraryDomain.HIDDEN_SONGS -> {
                val value = hiddenSongsState
                if (persisted[domain] == value) return
                store.saveHiddenSongs(value)
                persisted[domain] = value
            }
        }
    }

    /** 等待所有脏域写完。 / Waits until every dirty domain is flushed. */
    suspend fun flush() {
        writer.flush()
    }

    /** 不阻塞调用方地刷写（例如 Android 的 onStop）。/ Flushes without blocking the caller. */
    fun flushAsync() {
        scope.launch { writer.flush() }
    }

    suspend fun close() {
        writer.flush()
        store.close()
    }
}

/** 进程级库数据仓库。 / Process-wide library data repository. */
val libraryData: LibraryDataRepository by lazy {
    LibraryDataRepository(
        store = libraryStore,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )
}
