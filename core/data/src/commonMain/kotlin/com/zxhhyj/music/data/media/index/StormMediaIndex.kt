@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.media.index

import androidx.compose.runtime.Stable
import com.zxhhyj.music.data.local.database.AppDatabase
import com.zxhhyj.music.data.local.database.DatabaseProvider
import com.zxhhyj.music.data.local.database.SharedDatabase
import com.zxhhyj.sae.domain.model.media.AudioMetadata
import com.zxhhyj.sae.domain.model.media.MediaItem
import com.zxhhyj.sae.domain.model.media.MediaItemKind
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSourceState
import com.zxhhyj.storm.ExperimentalStormApi
import com.zxhhyj.storm.crud.RowBuilder
import com.zxhhyj.storm.crud.form
import com.zxhhyj.storm.crud.interfaces.TransactionScope
import com.zxhhyj.storm.database.ReadWriteDatabase
import com.zxhhyj.storm.database.createTable
import com.zxhhyj.storm.database.sqlite.SQLiteConnection
import com.zxhhyj.storm.dsl.ConditionalExpression.Companion.eq
import com.zxhhyj.storm.schema.Table
import com.zxhhyj.storm.schema.int
import com.zxhhyj.storm.schema.long
import com.zxhhyj.storm.schema.varchar
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.zxhhyj.sae.data.media.index.MediaIndex

/** 媒体条目索引表（已并入统一库）。/ Media item index table (now in the unified database). */
private object MediaItemTable : Table("media_item") {
    val sourceId = varchar("source_id").primaryKey()
    val itemKey = varchar("item_key").primaryKey()
    val parentKey = varchar("parent_key").nullable()
    val name = varchar("name").notNull()
    val kind = varchar("kind").notNull()
    val mimeType = varchar("mime_type").nullable()
    val sizeBytes = long("size_bytes").notNull()
    val modifiedAtEpochMs = long("modified_at_epoch_ms").notNull()
    val title = varchar("title").nullable()
    val artist = varchar("artist").nullable()
    val album = varchar("album").nullable()
    val genre = varchar("genre").nullable()
    val durationMs = long("duration_ms").nullable()
    val bitrateKbps = int("bitrate_kbps").nullable()
    val sampleRateHz = int("sample_rate_hz").nullable()
    val channels = int("channels").nullable()
    val bitDepth = int("bit_depth").nullable()
    val etag = varchar("etag").nullable()
    val artworkKey = varchar("artwork_key").nullable()
    val extraJson = varchar("extra_json").nullable()
}

/** 媒体源同步状态表（已并入统一库）。/ Media source sync state table (now in the unified database). */
private object MediaSourceStateTable : Table("media_source_state") {
    val sourceId = varchar("source_id").primaryKey()
    val status = varchar("status").notNull()
    val cursor = varchar("cursor").nullable()
    val lastSyncAtEpochMs = long("last_sync_at_epoch_ms").notNull()
    val errorCode = varchar("error_code").nullable()
    val errorMessage = varchar("error_message").nullable()
}

/** 创建媒体索引全部表；统一库与旧库打开时共用。/ Creates all media-index tables, shared by the unified and legacy databases. */
suspend fun ReadWriteDatabase.createMediaIndexTables() {
    createTable(MediaSourceStateTable, ifNotExists = true)
    createTable(MediaItemTable, ifNotExists = true)
}

/**
 * 基于 Storm ORM 的媒体索引实现。
 *
 * 数据库连接由 [DatabaseProvider] 提供：生产环境与业务数据共用统一库，测试可注入独立连接。 * Storm-backed media index over a [DatabaseProvider]; production shares the unified database with app
 * data, tests can inject an independent connection.
 */
@Stable
class StormMediaIndex(
    private val databaseProvider: DatabaseProvider = AppDatabase.provider,
) : MediaIndex {

    /** 测试/独立库用：从一个连接打开自己的数据库。/ Test/standalone helper: opens its own database from a connection. */
    constructor(openConnection: suspend () -> SQLiteConnection) : this(SharedDatabase(openConnection))

    override suspend fun initialize() {
        databaseProvider.withDatabase { }
    }

    override suspend fun replaceSourceSnapshot(sourceId: String, items: List<MediaItem>) {
        databaseProvider.withDatabase { db ->
            db.transaction {
                currentCoroutineContext().ensureActive()
                delete(MediaItemTable).where { MediaItemTable.sourceId eq sourceId }.execute()
                // 整源快照改成分块批量 INSERT：几万条时不再逐条发一条 SQL。                // Whole-source snapshots use chunked multi-row INSERTs instead of one statement per item.
                items.asSequence()
                    .filter { it.ref.sourceId == sourceId }
                    .chunked(SNAPSHOT_BATCH_ROWS)
                    .forEach { chunk ->
                        currentCoroutineContext().ensureActive()
                        batchInsert(MediaItemTable, chunk) { item -> applyItem(item) }
                    }
                currentCoroutineContext().ensureActive()
            }
        }
    }

    override suspend fun upsertItem(item: MediaItem) {
        databaseProvider.withDatabase { db ->
            db.transaction { upsertItem(item) }
        }
    }

    override suspend fun upsertItems(items: List<MediaItem>) {
        if (items.isEmpty()) return
        databaseProvider.withDatabase { db ->
            db.transaction {
                for (item in items) {
                    currentCoroutineContext().ensureActive()
                    upsertItem(item)
                }
                currentCoroutineContext().ensureActive()
            }
        }
    }

    private suspend fun TransactionScope.upsertItem(item: MediaItem) {
        upsert(MediaItemTable).set { applyItem(item) }
            .onConflict(MediaItemTable.sourceId, MediaItemTable.itemKey)
            .execute()
    }

    override suspend fun listItems(sourceId: String?): List<MediaItem> =
        databaseProvider.withDatabase { db ->
            val query = db.form(MediaItemTable).selectAll()
            val rows = if (sourceId == null) {
                query.toList()
            } else {
                query.where { MediaItemTable.sourceId eq sourceId }.toList()
            }
            rows.map { row ->
                MediaItem(
                    ref = MediaItemRef(
                        sourceId = row[MediaItemTable.sourceId],
                        itemKey = row[MediaItemTable.itemKey],
                    ),
                    parentKey = row[MediaItemTable.parentKey],
                    name = row[MediaItemTable.name],
                    kind = runCatching { MediaItemKind.valueOf(row[MediaItemTable.kind]) }
                        .getOrDefault(MediaItemKind.OTHER),
                    mimeType = row[MediaItemTable.mimeType],
                    sizeBytes = row[MediaItemTable.sizeBytes],
                    modifiedAtEpochMs = row[MediaItemTable.modifiedAtEpochMs],
                    etag = row[MediaItemTable.etag],
                    audio = AudioMetadata(
                        title = row[MediaItemTable.title],
                        artist = row[MediaItemTable.artist],
                        album = row[MediaItemTable.album],
                        genre = row[MediaItemTable.genre],
                        durationMs = row[MediaItemTable.durationMs],
                        bitrateKbps = row[MediaItemTable.bitrateKbps],
                        sampleRateHz = row[MediaItemTable.sampleRateHz],
                        channels = row[MediaItemTable.channels],
                        bitDepth = row[MediaItemTable.bitDepth],
                    ),
                    artworkKey = row[MediaItemTable.artworkKey],
                    extraJson = row[MediaItemTable.extraJson],
                )
            }
        }

    override suspend fun countItems(sourceId: String?): Long =
        databaseProvider.withDatabase { db ->
            val query = db.form(MediaItemTable).selectAll()
            if (sourceId == null) {
                query.count()
            } else {
                query.where { MediaItemTable.sourceId eq sourceId }.count()
            }
        }

    override suspend fun deleteItem(sourceId: String, itemKey: String) =
        deleteItems(listOf(MediaItemRef(sourceId, itemKey)))

    override suspend fun deleteItems(refs: Collection<MediaItemRef>) {
        if (refs.isEmpty()) return
        databaseProvider.withDatabase { db ->
            db.transaction {
                for (ref in refs) {
                    currentCoroutineContext().ensureActive()
                    delete(MediaItemTable).where {
                        (MediaItemTable.sourceId eq ref.sourceId) and (MediaItemTable.itemKey eq ref.itemKey)
                    }.execute()
                }
                currentCoroutineContext().ensureActive()
            }
        }
    }

    override suspend fun clearSource(sourceId: String) {
        databaseProvider.withDatabase { db ->
            db.transaction {
                delete(MediaItemTable).where { MediaItemTable.sourceId eq sourceId }.execute()
                delete(MediaSourceStateTable).where {
                    MediaSourceStateTable.sourceId eq sourceId
                }.execute()
            }
        }
    }

    override suspend fun upsertSourceState(state: MediaSourceState) {
        databaseProvider.withDatabase { db ->
            db.transaction { writeSourceState(state) }
        }
    }

    private suspend fun TransactionScope.writeSourceState(state: MediaSourceState) {
        upsert(MediaSourceStateTable).set {
            this[MediaSourceStateTable.sourceId] = state.sourceId
            this[MediaSourceStateTable.status] = state.status
            this[MediaSourceStateTable.cursor] = state.cursor
            this[MediaSourceStateTable.lastSyncAtEpochMs] = state.lastSyncAtEpochMs
            this[MediaSourceStateTable.errorCode] = state.errorCode
            this[MediaSourceStateTable.errorMessage] = state.errorMessage
        }.onConflict(MediaSourceStateTable.sourceId).execute()
    }

    override suspend fun sourceState(sourceId: String): MediaSourceState? =
        databaseProvider.withDatabase { db ->
            val row = db.form(MediaSourceStateTable)
                .selectAll()
                .where { MediaSourceStateTable.sourceId eq sourceId }
                .firstOrNull()
                ?: return@withDatabase null
            MediaSourceState(
                sourceId = row[MediaSourceStateTable.sourceId],
                status = row[MediaSourceStateTable.status],
                cursor = row[MediaSourceStateTable.cursor],
                lastSyncAtEpochMs = row[MediaSourceStateTable.lastSyncAtEpochMs],
                errorCode = row[MediaSourceStateTable.errorCode],
                errorMessage = row[MediaSourceStateTable.errorMessage],
            )
        }

    /** 导出全部源状态，供旧库导入使用。/ Exports every source state, used by the legacy import. */
    suspend fun snapshotSourceStates(): List<MediaSourceState> =
        databaseProvider.withDatabase { db ->
            db.form(MediaSourceStateTable).selectAll().toList().map { row ->
                MediaSourceState(
                    sourceId = row[MediaSourceStateTable.sourceId],
                    status = row[MediaSourceStateTable.status],
                    cursor = row[MediaSourceStateTable.cursor],
                    lastSyncAtEpochMs = row[MediaSourceStateTable.lastSyncAtEpochMs],
                    errorCode = row[MediaSourceStateTable.errorCode],
                    errorMessage = row[MediaSourceStateTable.errorMessage],
                )
            }
        }

    override suspend fun close() {
        databaseProvider.close()
    }
}

/** 单条批量 INSERT 的行数。/ Rows per batch INSERT. */
private const val SNAPSHOT_BATCH_ROWS = 256

/**
 * 统一的列写入顺序：单条 upsert 与批量 INSERT 共用，保证多行 VALUES 的列顺序一致。 * Single source of column order shared by upsert and batch insert, so multi-row VALUES stay aligned.
 */
private fun RowBuilder<MediaItemTable>.applyItem(item: MediaItem) {
    this[MediaItemTable.sourceId] = item.ref.sourceId
    this[MediaItemTable.itemKey] = item.ref.itemKey
    this[MediaItemTable.parentKey] = item.parentKey
    this[MediaItemTable.name] = item.name
    this[MediaItemTable.kind] = item.kind.name
    this[MediaItemTable.mimeType] = item.mimeType
    this[MediaItemTable.sizeBytes] = item.sizeBytes
    this[MediaItemTable.modifiedAtEpochMs] = item.modifiedAtEpochMs
    this[MediaItemTable.title] = item.audio?.title
    this[MediaItemTable.artist] = item.audio?.artist
    this[MediaItemTable.album] = item.audio?.album
    this[MediaItemTable.genre] = item.audio?.genre
    this[MediaItemTable.durationMs] = item.audio?.durationMs
    this[MediaItemTable.bitrateKbps] = item.audio?.bitrateKbps
    this[MediaItemTable.sampleRateHz] = item.audio?.sampleRateHz
    this[MediaItemTable.channels] = item.audio?.channels
    this[MediaItemTable.bitDepth] = item.audio?.bitDepth
    this[MediaItemTable.etag] = item.etag
    this[MediaItemTable.artworkKey] = item.artworkKey
    this[MediaItemTable.extraJson] = item.extraJson
}

/** 应用侧的进程级媒体索引（统一星库）。/ App-side process media index over the unified database. */
val mediaIndex: MediaIndex by lazy { StormMediaIndex() }
