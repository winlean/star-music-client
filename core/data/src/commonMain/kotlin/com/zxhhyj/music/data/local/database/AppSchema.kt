package com.zxhhyj.music.data.local.database

import com.zxhhyj.music.data.library.createLibraryTables
import com.zxhhyj.music.data.local.kv.createKeyValueTable
import com.zxhhyj.music.data.media.index.createMediaIndexTables
import com.zxhhyj.music.data.stats.createPlaybackRecordTable
import com.zxhhyj.storm.database.ReadWriteDatabase

/**
 * 统一库 schema 的唯一注册点。
 *
 * 一份 `star_music.db` 承载三套 schema：业务快照（library_*）、媒体索引（media_*）、
 * 键值表（kv_store），以及播放记录（playback_record）。每张表的定义仍与它的 store 放在一起，
 * 但「建库要建哪些表」「版本升级要跑哪些步骤」只在这里登记：
 *
 * - 新增表：在 [createAppSchema] 加一行 create，同时把 [APP_DATABASE_SCHEMA_VERSION] 加一。
 * - 不存在历史版本迁移：正式发布前，旧数据库文件不挂载、不读取。
 * 这样 `DatabaseProvider` 不再直接 import 三个业务包，新增 schema 的改动面收敛到一个文件。 * Single registration point for the unified database schema. Table definitions stay next to their
 * stores, but "which tables to create" is registered here only.
 */
suspend fun ReadWriteDatabase.createAppSchema() {
    createLibraryTables()
    createMediaIndexTables()
    createKeyValueTable()
    createPlaybackRecordTable()
}
