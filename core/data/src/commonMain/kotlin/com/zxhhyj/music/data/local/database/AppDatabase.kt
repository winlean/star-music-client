package com.zxhhyj.music.data.local.database

import com.zxhhyj.storm.database.sqlite.SQLiteConnection

/**
 * 当前数据基线 schema 版本。
 *
 * Star Music 未正式发布，历史版本数据直接忽略：新版本只使用全新的数据库基线，
 * 不存在任何迁移链。建库清单见 [AppSchema.kt]。
 */
const val APP_DATABASE_SCHEMA_VERSION: Int = 1

/** 统一数据库文件路径；不支持持久化的平台返回空串。/ Unified DB path, or an empty string when unsupported. */
expect fun appDatabasePath(): String

/** 打开统一数据库连接。/ Opens a connection to the unified database. */
expect suspend fun openAppDatabaseConnection(): SQLiteConnection

/**
 * 进程级统一数据库。业务库、媒体索引和键值存储都通过 [provider] 访问同一个连接。 * Process-wide unified database. The library store, media index and key-value store all use [provider]
 * over one connection.
 */
object AppDatabase {

    private val shared = SharedDatabase(
        openConnection = ::openAppDatabaseConnection,
        onDatabaseOpened = ::cleanRestoredBackupIfNeeded,
    )

    val provider: DatabaseProvider get() = shared

    /** 打开（或复用）数据库；重复调用幂等。/ Opens (or reuses) the database; idempotent. */
    suspend fun initialize() {
        shared.withDatabase { }
    }

    /** 关闭数据库；主要给测试与进程退出使用。/ Closes the database for tests and process teardown. */
    suspend fun close() {
        shared.close()
    }

    /** 当前平台的统一数据库路径。/ Unified database path for the current platform. */
    fun path(): String = appDatabasePath()
}
