@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.local.kv

import com.zxhhyj.storm.ExperimentalStormApi
import com.zxhhyj.storm.database.ReadWriteDatabase
import com.zxhhyj.storm.database.createTable
import com.zxhhyj.storm.schema.Table
import com.zxhhyj.storm.schema.varchar

/**
 * 键值表：统一库里的 `kv_store`，复合主键 `(store_name, key)`。
 *
 * 单独成文件是因为「建库 / 迁移 / 旧数据导入」现在集中在
 * `data/local/database/AppSchema.kt`，而这些流程需要访问表定义；
 * 表定义留在 [StormKeyValueStore] 里会让注册点反向依赖 KV 实现。
 * Key-value table (`kv_store`) with the composite key `(store_name, key)`. It lives in its own file
 * because the schema registry in `data/local/database/AppSchema.kt` needs the table definition while
 * the store implementation must stay private to this package.
 */
object KeyValueTable : Table("kv_store") {
    val store = varchar("store_name").primaryKey()
    val key = varchar("key").primaryKey()
    val value = varchar("value").notNull()
}

/** 创建键值表；统一库建库时调用。/ Creates the key-value table, shared by DB creation and the v1→v2 migration. */
suspend fun ReadWriteDatabase.createKeyValueTable() {
    createTable(KeyValueTable, ifNotExists = true)
}
