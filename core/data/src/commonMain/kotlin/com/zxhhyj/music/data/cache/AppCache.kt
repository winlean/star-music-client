package com.zxhhyj.music.data.cache

import com.zxhhyj.music.data.local.kv.createKeyValueStore
import com.zxhhyj.music.platform.KeyValueStore

/**
 * 应用级缓存入口。统一使用一个键值存储和 [CacheRegistry]；
 * 具体资源只通过 [CacheRegistry.resource] 声明 key、serializer 和 policy。
 */
object AppCache {
    private val store: KeyValueStore = createKeyValueStore("app_cache_v1")
    val registry = CacheRegistry(KeyValueCacheStore(store))

    suspend fun preload() {
        store.preload()
    }
}

private class KeyValueCacheStore(private val store: KeyValueStore) : CacheStore {
    override fun get(key: String): String? = store.getString(key)
    override fun put(key: String, value: String) = store.putString(key, value)
    override fun remove(key: String) = store.remove(key)
}
