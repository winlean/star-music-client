package com.zxhhyj.music.data.auth

import com.zxhhyj.music.protocol.StarMusicApiPaths
import com.zxhhyj.sae.data.media.http.MediaHttpResponse
import com.zxhhyj.sae.util.StableHash
import kotlin.random.Random
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.IOException

/** Applies only to JSON requests. Neither upload bodies nor authorization writes are replayed. */
internal class CloudRequestPolicy(
    private val now: () -> Long = TimeSource.Monotonic.markNow().let { start -> { start.elapsedNow().inWholeMilliseconds } },
) {
    private data class Entry(val response: MediaHttpResponse, val until: Long)
    private val lock = Mutex()
    private val reads = linkedMapOf<String, Entry>()
    private val cooldown = linkedMapOf<String, Entry>()
    private var revision = 0L

    suspend fun invalidateReads() = lock.withLock {
        revision++
        reads.clear()
    }

    suspend fun send(method: String, url: String, authorization: String?, request: suspend () -> MediaHttpResponse): MediaHttpResponse {
        val read = method == "GET"
        val path = url.substringBefore('?')
        val cache = read && authorization != null &&
            (path.endsWith(StarMusicApiPaths.TRACKS) || path.endsWith("/lyrics"))
        val key = StableHash.sha256Hex("$method\n$url\n${authorization.orEmpty()}")
        val version = lock.withLock {
            val time = now()
            cooldown.entries.removeAll { it.value.until <= time }
            reads.entries.removeAll { it.value.until <= time }
            if (!read) {
                revision++
                reads.clear()
            }
            cooldown[key]?.let { return it.response }
            reads[key]?.let { return it.response }
            revision
        }
        var attempt = 0
        while (true) {
            val response = try {
                request()
            } catch (e: IOException) {
                if (!read || attempt >= 2) throw e
                delay((200L shl attempt++) + Random.nextLong(150))
                continue
            }
            if (response.status == 429 || response.status == 503) {
                // Enforce server delays on later calls without sleeping inside the SDK session lock.
                val seconds = response.headers.entries.firstOrNull { it.key.equals("Retry-After", true) }
                    ?.value?.firstOrNull()?.trim()?.toLongOrNull()?.coerceIn(1, 3600)
                    ?: if (response.status == 429) 5L else 3L
                lock.withLock {
                    if (cooldown.size >= 128) cooldown.remove(cooldown.keys.first())
                    cooldown[key] = Entry(MediaHttpResponse(response.status, ""), now() + seconds * 1000 + Random.nextLong(250))
                }
            } else if (cache && response.status == 200 && response.body.length <= 256_000) {
                lock.withLock {
                    if (revision == version) {
                        if (reads.size >= 12) reads.remove(reads.keys.first())
                        reads[key] = Entry(response, now() + 2_000)
                    }
                }
            }
            return response
        }
    }
}
