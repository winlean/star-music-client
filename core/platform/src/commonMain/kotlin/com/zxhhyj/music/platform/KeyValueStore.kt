package com.zxhhyj.music.platform

/**
 * 跨平台键值存储。
 *
 * 现在由 Storm/SQLite（统一库 `kv_store` 表）实现：内存快照 + 异步写回，启动时 [preload]。
 * The cross-platform key-value store is now backed by Storm/SQLite (`kv_store` in the unified
 * database): an in-memory snapshot with asynchronous write-back, loaded by [preload] at startup.
 */
interface KeyValueStore {
    fun getString(key: String, defaultValue: String? = null): String?
    fun putString(key: String, value: String)
    fun getLong(key: String, defaultValue: Long): Long
    fun putLong(key: String, value: Long)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun getInt(key: String, defaultValue: Int): Int
    fun putInt(key: String, value: Int)
    fun getFloat(key: String, defaultValue: Float): Float
    fun putFloat(key: String, value: Float)
    fun getDouble(key: String, defaultValue: Double): Double
    fun putDouble(key: String, value: Double)
    fun contains(key: String): Boolean
    fun remove(key: String)

    /** 从数据库把整份键值读入内存；启动阶段调用一次。 / Loads every entry into memory; call once at startup. */
    suspend fun preload()

    /** 把尚未写回的内容刷到数据库；退出前调用。 / Flushes pending writes to the database; call before exit. */
    suspend fun flush()

    /**
     * 严格刷盘并在写回后校验存储内容；失败时抛异常。
     * 默认实现退回 [flush]，支持强校验的实现（Storm）会回读确认。
     */
    suspend fun flushVerified() {
        flush()
    }
}

