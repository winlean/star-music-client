@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.library

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.data.settings.settingsJson
import com.zxhhyj.music.data.local.database.AppDatabase
import com.zxhhyj.music.data.local.database.DatabaseProvider
import com.zxhhyj.music.data.local.database.SharedDatabase
import com.zxhhyj.music.domain.model.song.storageKey
import com.zxhhyj.music.platform.PlatformLog
import com.zxhhyj.storm.ExperimentalStormApi
import com.zxhhyj.storm.crud.form
import com.zxhhyj.storm.crud.interfaces.TransactionScope
import com.zxhhyj.storm.database.ReadWriteDatabase
import com.zxhhyj.storm.database.createTable
import com.zxhhyj.storm.database.sqlite.SQLiteConnection
import com.zxhhyj.storm.schema.Table
import com.zxhhyj.storm.schema.int
import com.zxhhyj.storm.schema.varchar
import com.zxhhyj.music.platform.KeyValueStore

/*
 * 表结构（schema v1，已并入统一库 star_music.db）：
 *
 * library_playlist(uuid, position, name)         -- 播放列表顺序
 * library_playlist_song(playlist_uuid, position, song_data)
 * library_hidden_song(song_data, position, song_json)
 *
 * 每张表都有主键，整域写入走 delete-all + insert 的事务，保证不出现半份数据。
 */

private object PlaylistTable : Table("library_playlist") {
    val uuid = varchar("uuid").primaryKey()
    val position = int("position").notNull()
    val name = varchar("name").notNull()
}

private object PlaylistSongTable : Table("library_playlist_song") {
    val playlistUuid = varchar("playlist_uuid").primaryKey()
    val position = int("position").primaryKey()
    val songData = varchar("song_data").notNull()
}

private object HiddenSongTable : Table("library_hidden_song") {
    val songData = varchar("song_data").primaryKey()
    val position = int("position").notNull()
    val songJson = varchar("song_json").notNull()
}

/** 创建业务数据全部表；统一库与旧库打开时共用。/ Creates all app-data tables, shared by the unified and legacy databases. */
suspend fun ReadWriteDatabase.createLibraryTables() {
    createTable(PlaylistTable, ifNotExists = true)
    createTable(PlaylistSongTable, ifNotExists = true)
    createTable(HiddenSongTable, ifNotExists = true)
}

/**
 * 基于 Storm ORM 的库数据存储。
 *
 * 数据库连接由 [DatabaseProvider] 提供；生产环境指向统一库，测试可以注入独立连接。 * Legacy properties/KeyValueStore snapshot keys are neither read, migrated nor deleted.
 * Storm-backed library store over a [DatabaseProvider]; production points at the unified database and
 * tests can inject an independent connection.
 */
class StormLibraryStore(
    private val databaseProvider: DatabaseProvider = AppDatabase.provider,
) : LibraryStore {

    /** 测试/独立库用：从一个连接打开自己的数据库。/ Test/standalone helper: opens its own database from a connection. */
    constructor(openConnection: suspend () -> SQLiteConnection) : this(SharedDatabase(openConnection))

    override suspend fun initialize() {
        databaseProvider.withDatabase { }
    }

    override suspend fun load(): LibrarySnapshot = readSnapshot()

    private suspend fun readSnapshot(): LibrarySnapshot = databaseProvider.withDatabase { db ->
        db.transaction {
            val playlistRows = db.form(PlaylistTable).selectAll()
                .orderBy(PlaylistTable.position)
                .toList()
            val playlistSongRows = db.form(PlaylistSongTable).selectAll()
                .orderBy(PlaylistSongTable.playlistUuid)
                .orderBy(PlaylistSongTable.position)
                .toList()
            val songsByPlaylist = playlistSongRows.groupBy { it[PlaylistSongTable.playlistUuid] }
            val playlists = playlistRows.map { row ->
                PlayListBean(
                    uuid = row[PlaylistTable.uuid],
                    name = row[PlaylistTable.name],
                    songDataList = songsByPlaylist[row[PlaylistTable.uuid]].orEmpty()
                        .map { it[PlaylistSongTable.songData] },
                )
            }
            val hiddenSongs = db.form(HiddenSongTable).selectAll()
                .orderBy(HiddenSongTable.position)
                .toList()
                .mapNotNull { row ->
                    decodeSong(row[HiddenSongTable.songJson])
                }
            LibrarySnapshot(
                playlists = playlists,
                hiddenSongs = hiddenSongs,
            )
        }
    }

    private fun decodeSong(json: String): SongBean? =
        runCatching { settingsJson.decodeFromString(SongBean.serializer(), json) }
            .onFailure { PlatformLog.e("LibraryStore", "decode hidden song failed", it) }
            .getOrNull()

    override suspend fun savePlaylists(playlists: List<PlayListBean>) {
        databaseProvider.withDatabase { db ->
            db.transaction { writePlaylists(playlists) }
        }
    }

    override suspend fun saveHiddenSongs(songs: List<SongBean>) {
        databaseProvider.withDatabase { db ->
            db.transaction { writeHiddenSongs(songs) }
        }
    }

    override suspend fun close() {
        databaseProvider.close()
    }

    // ---- 事务内整域写入 ----

    private suspend fun TransactionScope.writePlaylists(playlists: List<PlayListBean>) {
        deleteAll(PlaylistSongTable)
        deleteAll(PlaylistTable)
        playlists.forEachIndexed { index, playlist ->
            insert(PlaylistTable) {
                this[PlaylistTable.uuid] = playlist.uuid
                this[PlaylistTable.position] = index
                this[PlaylistTable.name] = playlist.name
            }
            playlist.songDataList.forEachIndexed { songIndex, data ->
                insert(PlaylistSongTable) {
                    this[PlaylistSongTable.playlistUuid] = playlist.uuid
                    this[PlaylistSongTable.position] = songIndex
                    this[PlaylistSongTable.songData] = data
                }
            }
        }
    }

    private suspend fun TransactionScope.writeHiddenSongs(songs: List<SongBean>) {
        deleteAll(HiddenSongTable)
        songs.forEachIndexed { index, song ->
            insert(HiddenSongTable) {
                // 隐藏歌曲与播放列表共用 `sourceId|itemKey` 作为身份。
                this[HiddenSongTable.songData] = song.storageKey()
                this[HiddenSongTable.position] = index
                this[HiddenSongTable.songJson] = settingsJson.encodeToString(SongBean.serializer(), song)
            }
        }
    }
}
