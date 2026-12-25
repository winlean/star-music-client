package com.zxhhyj.music.data.cache

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CacheRegistryTest {
    @Serializable
    private data class Payload(val value: Int)

    private class MemoryStore : CacheStore {
        private val values = mutableMapOf<String, String>()
        override fun get(key: String): String? = values[key]
        override fun put(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    @Test
    fun freshSnapshotSkipsLoaderUntilTtlExpires() = runTest {
        var now = 1_000L
        val registry = CacheRegistry(MemoryStore()) { now }
        val resource = registry.resource(
            "sample",
            Payload.serializer(),
            CachePolicy(freshForMs = 100L),
        )
        var loads = 0

        assertEquals(Payload(1), resource.refresh { loads++; Payload(1) }.value)
        now += 99
        assertEquals(Payload(1), resource.refresh { loads++; Payload(2) }.value)
        assertEquals(1, loads)

        now += 2
        assertEquals(Payload(2), resource.refresh { loads++; Payload(2) }.value)
        assertEquals(2, loads)
    }

    @Test
    fun failedLoadFallsBackToStaleSnapshot() = runTest {
        var now = 1_000L
        val registry = CacheRegistry(MemoryStore()) { now }
        val resource = registry.resource("sample", Payload.serializer(), CachePolicy(freshForMs = 10L))
        resource.refresh { Payload(7) }
        now += 20

        val fallback = resource.refresh { error("offline") }

        assertEquals(Payload(7), fallback.value)
        assertTrue(fallback.stale)
    }

    @Test
    fun schemaChangeDiscardsOldPayload() = runTest {
        val store = MemoryStore()
        var now = 1_000L
        CacheRegistry(store) { now }.resource("sample", Payload.serializer(), CachePolicy(schemaVersion = 1))
            .refresh { Payload(1) }

        val updated = CacheRegistry(store) { now }.resource(
            "sample",
            Payload.serializer(),
            CachePolicy(schemaVersion = 2),
        )
        assertNull(updated.peek())
        assertEquals(Payload(2), updated.refresh { Payload(2) }.value)
    }

    @Test
    fun rejectedResponseDoesNotOverwriteExistingSnapshot() = runTest {
        val registry = CacheRegistry(MemoryStore()) { 1_000L }
        val resource = registry.resource(
            "sample",
            Payload.serializer(),
            CachePolicy(allowStaleOnError = false),
        )
        resource.refresh { Payload(1) }

        resource.refresh(force = true, shouldCache = { it.value != 2 }) { Payload(2) }
        assertEquals(Payload(1), resource.peek()?.value)
    }
}
