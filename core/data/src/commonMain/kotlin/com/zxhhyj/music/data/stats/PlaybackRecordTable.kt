@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.stats

import com.zxhhyj.music.data.local.database.AppDatabase
import com.zxhhyj.music.data.local.database.DatabaseProvider
import com.zxhhyj.music.domain.model.stats.PlaybackRecord
import com.zxhhyj.storm.ExperimentalStormApi
import com.zxhhyj.storm.crud.RowBuilder
import com.zxhhyj.storm.crud.form
import com.zxhhyj.storm.database.ReadWriteDatabase
import com.zxhhyj.storm.database.createTable
import com.zxhhyj.storm.dsl.ConditionalExpression.Companion.eq
import com.zxhhyj.storm.dsl.QueryBuilder
import com.zxhhyj.storm.dsl.SortOrder
import com.zxhhyj.storm.schema.Table
import com.zxhhyj.storm.schema.autoincrement
import com.zxhhyj.storm.schema.int
import com.zxhhyj.storm.schema.long
import com.zxhhyj.storm.schema.varchar

/**
 * 播放记录表（统一库 `star_music.db` 内的 `playback_record`）。
 * 从「整份 JSON 写进 KeyValueStore」迁到独立表后，新增一条记录只插入一行，
 * 不再每次重写整份历史；读取时按 `id DESC` 取最近 [PlaybackStatsRepository.MAX_RECORDS] 条。
 * appending one record inserts one row instead of rewriting the entire history, and reads simply take
 * the newest rows by `id DESC`.
 */
object PlaybackRecordTable : Table("playback_record") {
    val id = int("id").primaryKey().autoincrement()
    val songKey = varchar("song_key").notNull()
    val songName = varchar("song_name").notNull()
    val artistName = varchar("artist_name").nullable()
    val albumName = varchar("album_name").nullable()
    val coverUrl = varchar("cover_url").nullable()
    val sourceId = varchar("source_id").nullable()
    val data = varchar("data").notNull()
    val year = int("year").notNull()
    val month = int("month").notNull()
    val day = int("day").notNull()
    val listenedMs = long("listened_ms").notNull()
    val completed = int("completed").notNull()
}

/** 建库时创建播放记录表。 */
suspend fun ReadWriteDatabase.createPlaybackRecordTable() {
    createTable(PlaybackRecordTable, ifNotExists = true)
}

/**
 * 基于 Storm 的播放记录存储：插入、裁剪与清空。历史版本数据不迁移。
 */
class StormPlaybackStatsStore(
    private val databaseProvider: DatabaseProvider = AppDatabase.provider,
) {

    /** 读取最近 [MAX_STORED_RECORDS] 条记录，最新的在前。/ Newest-first list of recent records. */
    suspend fun load(): List<PlaybackRecord> = databaseProvider.withDatabase { db ->
        db.form(PlaybackRecordTable).selectAll()
            .orderBy(PlaybackRecordTable.id, SortOrder.DESC)
            .limit(MAX_STORED_RECORDS)
            .toList()
            .map { row -> row.toPlaybackRecord() }
    }

    /** 追加一条记录，并把超出上限的旧记录裁掉。/ Appends a record and trims the oldest beyond the cap. */
    suspend fun append(record: PlaybackRecord) {
        databaseProvider.withDatabase { db ->
            db.transaction { insert(PlaybackRecordTable) { applyRecord(record) } }
            db.trimTo(MAX_STORED_RECORDS)
        }
    }

    /** 清空全部记录。/ Removes every record. */
    suspend fun clear() {
        databaseProvider.withDatabase { db ->
            db.transaction { deleteAll(PlaybackRecordTable) }
        }
    }

}

/** 与仓库侧上限保持一致的表内上限。/ Table-side cap matching the repository limit. */
private const val MAX_STORED_RECORDS = 1000

private fun RowBuilder<PlaybackRecordTable>.applyRecord(record: PlaybackRecord) {
    this[PlaybackRecordTable.songKey] = record.songKey
    this[PlaybackRecordTable.songName] = record.songName
    this[PlaybackRecordTable.artistName] = record.artistName
    this[PlaybackRecordTable.albumName] = record.albumName
    this[PlaybackRecordTable.coverUrl] = record.coverUrl
    this[PlaybackRecordTable.sourceId] = record.sourceId
    this[PlaybackRecordTable.data] = record.data
    this[PlaybackRecordTable.year] = record.year
    this[PlaybackRecordTable.month] = record.month
    this[PlaybackRecordTable.day] = record.day
    this[PlaybackRecordTable.listenedMs] = record.listenedMs
    this[PlaybackRecordTable.completed] = if (record.completed) 1 else 0
}

private fun QueryBuilder.ResultSet.toPlaybackRecord(): PlaybackRecord = PlaybackRecord(
    songKey = get(PlaybackRecordTable.songKey),
    songName = get(PlaybackRecordTable.songName),
    artistName = get(PlaybackRecordTable.artistName),
    albumName = get(PlaybackRecordTable.albumName),
    coverUrl = get(PlaybackRecordTable.coverUrl),
    sourceId = get(PlaybackRecordTable.sourceId),
    data = get(PlaybackRecordTable.data),
    year = get(PlaybackRecordTable.year),
    month = get(PlaybackRecordTable.month),
    day = get(PlaybackRecordTable.day),
    listenedMs = get(PlaybackRecordTable.listenedMs),
    completed = get(PlaybackRecordTable.completed) != 0,
)

/** 删除超出 [max] 的旧记录；用一条 SQL 完成，避免先查再删。/ Trims rows older than [max] in one statement. */
suspend fun ReadWriteDatabase.trimTo(max: Int) {
    execSQL(
        "DELETE FROM playback_record WHERE id NOT IN " +
            "(SELECT id FROM playback_record ORDER BY id DESC LIMIT ?)",
        listOf(max),
    )
}
