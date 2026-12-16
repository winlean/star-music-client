package com.zxhhyj.music.data.library

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.platform.KeyValueStore

/**
 * 应用数据快照：播放列表、隐藏歌曲。
 *
 * 这些数据以前整份编码进 KeyValueStore（Java properties / SharedPreferences / localStorage）；
 * 现在改由 Storm + SQLite 持久化，标量设置继续留在 KeyValueStore。
 *
 * 迁移策略：旧 properties 键（`local_playlist_v2` / `folders` / `hide_folders` / `hide_songs`）
 * 既不读取也不迁移、更不删除；切换到 Storm 后新库从空开始，旧键原样留在原存储里。
 * Durable application-data snapshot: playlists and hidden songs.
 */
data class LibrarySnapshot(
    val playlists: List<PlayListBean> = emptyList(),
    val hiddenSongs: List<SongBean> = emptyList(),
) {
    /** 所有集合均为空。 / True when every part of the snapshot is empty. */
    val isEmpty: Boolean
        get() = playlists.isEmpty() && hiddenSongs.isEmpty()
}

/**
 * 播放列表 / 隐藏歌曲的 Storm 存储契约。
 *
 * 存储要求：
 * - 全部写入都是事务性的，失败不留下半份数据；
 * - 顺序与身份（playlist uuid/name/song 顺序、隐藏歌曲顺序）必须原样往返；
 * - schema 由统一库的 [com.zxhhyj.music.data.local.database.APP_DATABASE_SCHEMA_VERSION] 版本化，
 *   schema 定义见 `data/local/database/AppSchema.kt`，正式发布前不存在历史迁移。
 *
 * Storm-backed store for playlists and hidden songs.
 */
interface LibraryStore {
    /** 打开数据库并应用 schema 迁移；重复调用幂等。 / Opens the DB and applies migrations; idempotent. */
    suspend fun initialize()

    /** 读取整份用户数据快照。 / Reads the full user-data snapshot. */
    suspend fun load(): LibrarySnapshot

    suspend fun loadUserData(): LibrarySnapshot = load()

    suspend fun savePlaylists(playlists: List<PlayListBean>)

    suspend fun saveHiddenSongs(songs: List<SongBean>)

    suspend fun close()
}

/** 进程级库存储实例，走统一数据库。 / Process-wide library store over the unified database. */
val libraryStore: LibraryStore by lazy { StormLibraryStore() }
