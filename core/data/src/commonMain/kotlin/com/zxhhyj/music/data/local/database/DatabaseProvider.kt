package com.zxhhyj.music.data.local.database

import com.zxhhyj.storm.database.ReadWriteDatabase
import com.zxhhyj.storm.database.openReadWriteDatabase
import com.zxhhyj.storm.database.sqlite.SQLiteConnection
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 数据库访问抽象：库存储与媒体索引共用同一个 SQLite 连接，所有事务由这里串行化。
 *
 * Storm 的 [ReadWriteDatabase.transaction] 用实例状态记录事务深度，同一个实例不能并发开事务；
 * 合并成一个库之后两个仓库都会落在这里，因此用一把操作锁保证不会交叉。
 * 读操作也走同一把锁：Storm 实例本身不是线程安全的，拆分读写锁前必须先确认各平台驱动
 * （androidx-sqlite / sql.js / native sqlite）在并发访问下的行为，暂无实测依据前保持串行。
 * connection and are serialized here. Storm tracks transaction depth on the instance, so overlapping
 * transactions on one instance are unsafe; reads share the same lock because the instance is not
 * thread-safe, and a read/write split needs per-driver concurrency evidence first.
 */
interface DatabaseProvider {
    suspend fun <T> withDatabase(block: suspend (ReadWriteDatabase) -> T): T
    suspend fun close()
}

internal interface PersistentDatabaseConnection {
    suspend fun persistIfChanged()
}

/**
 * 懒打开的共享数据库：第一次访问时打开连接并建表，不挂载任何旧数据库。
 */
class SharedDatabase(
    private val openConnection: suspend () -> SQLiteConnection,
    private val onDatabaseOpened: suspend (ReadWriteDatabase) -> Unit = {},
) : DatabaseProvider {

    private val operationMutex = Mutex()
    private var database: ReadWriteDatabase? = null
    private var persistentConnection: PersistentDatabaseConnection? = null

    override suspend fun <T> withDatabase(block: suspend (ReadWriteDatabase) -> T): T =
        operationMutex.withLock {
            val result = block(opened())
            persistentConnection?.persistIfChanged()
            result
        }

    private suspend fun opened(): ReadWriteDatabase =
        database ?: run {
            // 必须用挂起版：浏览器的单线程事件循环里无法阻塞打开数据库
            val connection = openConnection()
            val opened = openReadWriteDatabase(
                connection = connection,
                version = APP_DATABASE_SCHEMA_VERSION,
                // 正式发布前不存在历史迁移；建库清单集中在 AppSchema.kt。
                migrations = {},
                onDatabaseCreate = { createAppSchema() },
                onCreate = {},
                onClose = {},
            )
            onDatabaseOpened(opened)
            persistentConnection = connection as? PersistentDatabaseConnection
            database = opened
            opened
        }

    override suspend fun close() {
        operationMutex.withLock {
            persistentConnection?.persistIfChanged()
            database?.close()
            database = null
            persistentConnection = null
        }
    }
}

/** 包装一个已经打开、生命周期由调用方管理的数据库（旧库读取等）。/ Wraps an already opened database owned by the caller. */
class FixedDatabase(
    private val database: ReadWriteDatabase,
    private val closeOnClose: Boolean = false,
) : DatabaseProvider {

    private val mutex = Mutex()

    override suspend fun <T> withDatabase(block: suspend (ReadWriteDatabase) -> T): T =
        mutex.withLock { block(database) }

    override suspend fun close() {
        if (closeOnClose) mutex.withLock { database.close() }
    }
}
