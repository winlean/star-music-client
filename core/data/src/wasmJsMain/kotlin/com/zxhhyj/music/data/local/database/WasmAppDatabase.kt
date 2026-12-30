package com.zxhhyj.music.data.local.database

import com.zxhhyj.storm.database.sqlite.SQLiteConnection
import com.zxhhyj.storm.sqljs.SqlJsConnection
import com.zxhhyj.storm.sqljs.openSqlJsConnection
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** 浏览器里没有文件系统；这个名字是 IndexedDB 里的键，同时也是 sql.js 导出的定位符。 */
actual fun appDatabasePath(): String = "star_music_v1.db"

/**
 * 用 sql.js 打开数据库。
 *
 * 与 Android/OHOS 的 BundledSQLiteDriver 不同，sql.js 跑在主线程、整库驻留内存，
 * 落盘靠 [com.zxhhyj.storm.sqljs.SqlJsConnection.save] 手动导出到 IndexedDB。
 */
actual suspend fun openAppDatabaseConnection(): SQLiteConnection =
    PersistentSqlJsConnection(openSqlJsConnection(appDatabasePath()))

private class PersistentSqlJsConnection(
    private val connection: SqlJsConnection,
) : SQLiteConnection by connection, PersistentDatabaseConnection {
    private var savedRevision: Pair<Long, Long>? = null

    // sql.js 持久化写回必须完成，不能因调用方取消留下半写快照，这是有意的非清理路径 NonCancellable。
    // The sql.js persistence write must finish atomically even if the caller is cancelled; NonCancellable is intentional outside cleanup.
    @Suppress("level:nonCancellableCleanup")
    override suspend fun persistIfChanged() {
        val revision = connection.prepareAsync(
            "SELECT total_changes(), (SELECT schema_version FROM pragma_schema_version)"
        ).use { statement ->
            check(statement.stepAsync())
            statement.getLong(0) to statement.getLong(1)
        }
        if (revision != savedRevision) {
            withContext(NonCancellable) {
                connection.save()
                savedRevision = revision
            }
        }
    }
}
