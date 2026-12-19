@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.zxhhyj.music.data.cache

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Persistence boundary for [CacheRegistry]; records are opaque JSON envelopes. */
interface CacheStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

/** 一次缓存读取的结果；[stale] 表示这是加载失败后的旧值兜底。 */
data class CacheSnapshot<T>(
    val value: T,
    val fetchedAtEpochMs: Long,
    val freshUntilEpochMs: Long? = null,
    val etag: String? = null,
    val stale: Boolean = false,
) {
    fun isFresh(nowEpochMs: Long): Boolean =
        freshUntilEpochMs != null && nowEpochMs < freshUntilEpochMs
}

/**
 * 每个资源的缓存策略。`freshForMs == null` 表示缓存不自动过期（是否重新加载由调用方决定），
 * `allowStaleOnError` 表示加载失败时继续返回旧快照。
 */
data class CachePolicy(
    val schemaVersion: Int = 1,
    val freshForMs: Long? = null,
    val allowStaleOnError: Boolean = true,
)

@Serializable
private data class StoredCacheEnvelope(
    val schemaVersion: Int,
    val fetchedAtEpochMs: Long,
    val freshUntilEpochMs: Long? = null,
    val etag: String? = null,
    val payload: String,
)

/**
 * 统一缓存：业务只声明 key / serializer / policy，刷新、TTL、stale-on-error 和单飞由这里处理。
 * 不绑定具体网络接口或存储格式。
 */
class CacheRegistry(
    private val store: CacheStore,
    private val clock: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val refreshLock = Mutex()

    fun nowEpochMs(): Long = clock()

    fun <T> resource(
        key: String,
        serializer: KSerializer<T>,
        policy: CachePolicy,
    ): CachedResource<T> = CachedResource(this, key, serializer, policy)

    /**
     * 返回缓存快照；`force` 为 true 时绕过 TTL。相同 key 的并发刷新串行化。
     * `shouldCache` 允许过滤不应进入缓存的响应（例如非 200 HTTP 状态）。
     */
    internal suspend fun <T> refresh(
        key: String,
        serializer: KSerializer<T>,
        policy: CachePolicy,
        force: Boolean,
        shouldCache: (T) -> Boolean,
        load: suspend () -> T,
    ): CacheSnapshot<T> {
        val existing = read(key, policy, serializer)
        if (!force && existing?.isFresh(clock()) == true) return existing
        return refreshLock.withLock {
            val latest = read(key, policy, serializer)
            if (!force && latest?.isFresh(clock()) == true) return@withLock latest
            try {
                val value = load()
                val fetchedAt = clock()
                val freshUntil = policy.freshForMs?.let { fetchedAt + it }
                if (shouldCache(value)) {
                    val envelope = StoredCacheEnvelope(
                        schemaVersion = policy.schemaVersion,
                        fetchedAtEpochMs = fetchedAt,
                        freshUntilEpochMs = freshUntil,
                        payload = json.encodeToString(serializer, value),
                    )
                    store.put(key, json.encodeToString(StoredCacheEnvelope.serializer(), envelope))
                }
                CacheSnapshot(value, fetchedAt, freshUntil)
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                if (latest != null && policy.allowStaleOnError) latest.copy(stale = true) else throw error
            }
        }
    }

    internal fun <T> read(
        key: String,
        policy: CachePolicy,
        serializer: KSerializer<T>,
    ): CacheSnapshot<T>? {
        val raw = store.get(key) ?: return null
        val envelope = runCatching { json.decodeFromString(StoredCacheEnvelope.serializer(), raw) }.getOrNull()
            ?: return null
        if (envelope.schemaVersion != policy.schemaVersion) return null
        val value = runCatching { json.decodeFromString(serializer, envelope.payload) }.getOrNull() ?: return null
        return CacheSnapshot(
            value = value,
            fetchedAtEpochMs = envelope.fetchedAtEpochMs,
            freshUntilEpochMs = envelope.freshUntilEpochMs,
            etag = envelope.etag,
        )
    }

    internal fun remove(key: String) = store.remove(key)
}

/** 绑定一个 key 的轻量句柄；不持有网络状态，可随时按同一 key 重建。 */
class CachedResource<T> internal constructor(
    private val registry: CacheRegistry,
    private val key: String,
    private val serializer: KSerializer<T>,
    private val policy: CachePolicy,
) {
    fun peek(): CacheSnapshot<T>? = registry.read(key, policy, serializer)

    suspend fun refresh(
        force: Boolean = false,
        shouldCache: (T) -> Boolean = { true },
        load: suspend () -> T,
    ): CacheSnapshot<T> = registry.refresh(key, serializer, policy, force, shouldCache, load)

    fun invalidate() = registry.remove(key)
}
