@file:OptIn(ExperimentalStormApi::class)

package com.zxhhyj.music.data.local.kv

import com.zxhhyj.music.data.local.database.AppDatabase
import com.zxhhyj.music.data.local.database.DatabaseProvider
import com.zxhhyj.storm.ExperimentalStormApi
import com.zxhhyj.storm.crud.form
import com.zxhhyj.storm.dsl.ConditionalExpression.Companion.eq
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.zxhhyj.music.platform.KeyValueStore
import com.zxhhyj.music.platform.PlatformLog

/** 同名存储共享实例，避免同一份数据出现两个内存副本。/ Same-named stores share one instance so data never has two copies in memory. */
object KeyValueStores {

    private val stores = mutableMapOf<String, StormKeyValueStore>()

    fun get(name: String): StormKeyValueStore =
        stores.getOrPut(name) { StormKeyValueStore(name) }

    suspend fun preloadAll() {
        stores.values.toList().forEach { it.preload() }
    }

    suspend fun flushAll() {
        stores.values.toList().forEach { it.flush() }
    }
}

/**
 * Storm 支持的键值存储。
 *
 * - 读：从内存快照读，启动时 [preload] 一次；
 * - 写：先更新内存，标脏后异步合并写回（同一批键一次事务）；
 * - 失败：保留脏键并在下一次写入 / flush 时重试，内存状态不回退。
 * Storm-backed key-value store: reads come from an in-memory snapshot loaded by [preload]; writes update
 * memory first, mark keys dirty and flush them as one transaction; failures keep the dirty keys and retry
 * on the next write or flush.
 */
class StormKeyValueStore(
    private val storeName: String,
    private val databaseProvider: DatabaseProvider = AppDatabase.provider,
) : KeyValueStore {

    private val values = MutableStateFlow<Map<String, String>>(emptyMap())
    private val dirtyKeys = MutableStateFlow<Set<String>>(emptySet())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val drainMutex = Mutex()
    private var persistJob: Job? = null
    private var loaded = false

    override fun getString(key: String, defaultValue: String?): String? =
        values.value[key] ?: defaultValue

    override fun putString(key: String, value: String) {
        values.update { it + (key to value) }
        markDirty(key)
    }

    override fun getLong(key: String, defaultValue: Long): Long =
        values.value[key]?.toLongOrNull() ?: defaultValue

    override fun putLong(key: String, value: Long) = putString(key, value.toString())

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        values.value[key]?.toBooleanStrictOrNull() ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) = putString(key, value.toString())

    override fun getInt(key: String, defaultValue: Int): Int =
        values.value[key]?.toIntOrNull() ?: defaultValue

    override fun putInt(key: String, value: Int) = putString(key, value.toString())

    override fun getFloat(key: String, defaultValue: Float): Float =
        values.value[key]?.toFloatOrNull() ?: defaultValue

    override fun putFloat(key: String, value: Float) = putString(key, value.toString())

    override fun getDouble(key: String, defaultValue: Double): Double =
        values.value[key]?.toDoubleOrNull() ?: defaultValue

    override fun putDouble(key: String, value: Double) = putString(key, value.toString())

    override fun contains(key: String): Boolean = values.value.containsKey(key)

    override fun remove(key: String) {
        values.update { it - key }
        markDirty(key)
    }

    override suspend fun preload() {
        if (loaded) return
        val rows = databaseProvider.withDatabase { db ->
            db.form(KeyValueTable).selectAll()
                .where { KeyValueTable.store eq storeName }
                .toList()
        }
        values.value = rows.associate { row ->
            row[KeyValueTable.key] to row[KeyValueTable.value]
        }
        loaded = true
    }

    override suspend fun flush() {
        drain()
    }

    override suspend fun flushVerified() {
        drain(strict = true)
        val expected = values.value
        val stored = databaseProvider.withDatabase { db ->
            val rows = db.form(KeyValueTable).selectAll()
                .where { KeyValueTable.store eq storeName }
                .toList()
            rows.associate { it[KeyValueTable.key] to it[KeyValueTable.value] }
        }
        if (stored != expected) {
            values.value = stored
            throw kotlinx.io.IOException("Key-value store verification failed: $storeName")
        }
    }

    private fun markDirty(key: String) {
        dirtyKeys.update { it + key }
        if (persistJob?.isActive != true) {
            persistJob = scope.launch { drain() }
        }
    }

    private suspend fun drain(strict: Boolean = false) {
        drainMutex.withLock {
            while (true) {
                val pending = dirtyKeys.value
                if (pending.isEmpty()) return
                val snapshot = values.value
                try {
                    databaseProvider.withDatabase { db ->
                        db.transaction {
                            pending.forEach { key ->
                                val value = snapshot[key]
                                if (value == null) {
                                    delete(KeyValueTable).where {
                                        (KeyValueTable.store eq storeName) and (KeyValueTable.key eq key)
                                    }.execute()
                                } else {
                                    upsert(KeyValueTable).set {
                                        this[KeyValueTable.store] = storeName
                                        this[KeyValueTable.key] = key
                                        this[KeyValueTable.value] = value
                                    }.onConflict(KeyValueTable.store, KeyValueTable.key).execute()
                                }
                            }
                        }
                    }
                    dirtyKeys.update { dirty ->
                        val current = values.value
                        dirty - pending.filter { current[it] == snapshot[it] }.toSet()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 写失败保留脏键，下次写入或 flush 再重试；严格模式直接上抛。 / Keep dirty keys; strict mode rethrows.
                    PlatformLog.e("KeyValueStore", "persist failed: $storeName", e)
                    if (strict) throw e
                    delay(500)
                    return
                }
            }
        }
    }
}
