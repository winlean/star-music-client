package com.zxhhyj.music.data.auth

import com.zxhhyj.music.platform.CredentialCipher
import com.zxhhyj.music.platform.KeyValueStore
import com.zxhhyj.starmusic.cloud.CredentialAvailability
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StormAuthStorageTest {
    private val session = """{"server":"https://music.example.test","email":"alice@example.test","tokens":{"userId":"user-1","accessToken":"access-1","refreshToken":"refresh-1","expiresAt":1800000000000}}"""
    private val device = "9f86d081-884c7d65"

    private class FakeCipher : CredentialCipher {
        var failEncrypt = false
        var unavailable = false
        var failDecryptKey: String? = null

        override suspend fun encrypt(plaintext: String): String {
            if (failEncrypt) throw IllegalStateException("key unavailable")
            return "v1:" + plaintext.reversed()
        }

        override suspend fun decrypt(ciphertext: String): String? {
            if (unavailable) return null
            if (failDecryptKey == ciphertext) return null
            return ciphertext.takeIf { it.startsWith("v1:") }?.removePrefix("v1:")?.reversed()
        }
    }

    @Test
    fun newSessionAndDeviceIdAreEncryptedAndRestoredOnNextStart() = runTest {
        val storm = MemoryStore()
        val cipher = FakeCipher()
        val first = StormAuthStorage(storm, cipher)
        first.preload()
        first.putString("session", session)
        first.putString("device_id", device)
        first.flushVerified()

        val stored = storm.getString("session")!!
        assertTrue(stored.startsWith("v1:"))
        assertFalse(stored.contains("access-1"), "Storm 中不能保留明文令牌")

        val second = StormAuthStorage(storm, cipher)
        second.preload()
        assertEquals(session, second.getString("session"))
        assertEquals(device, second.getString("device_id"))
    }

    @Test
    fun unsupportedFormatFromHistoryIsIgnoredButNotDeletedOrRewritten() = runTest {
        val storm = MemoryStore(mapOf("session" to "plain:old-session"))
        val storage = StormAuthStorage(storm, FakeCipher())

        storage.preload()

        assertNull(storage.getString("session"))
        assertEquals("plain:old-session", storm.getString("session"))
    }

    @Test
    fun corruptedV1CiphertextIsIgnoredWithoutPlaintextFallback() = runTest {
        val broken = "v1:broken"
        val storm = MemoryStore(mapOf("session" to broken))
        val cipher = FakeCipher().apply { failDecryptKey = broken }
        val storage = StormAuthStorage(storm, cipher)

        storage.preload()

        assertNull(storage.getString("session"))
        assertEquals(CredentialAvailability.Unavailable, storage.entryState("session"))
        assertEquals(broken, storm.getString("session"))
    }

    @Test
    fun unavailableCredentialIsProtectedAndReadableAfterKeyRecovery() = runTest {
        val storm = MemoryStore()
        val cipher = FakeCipher()
        val seeded = StormAuthStorage(storm, cipher)
        seeded.preload()
        seeded.putString("session", session)
        seeded.putString("device_id", device)
        seeded.flushVerified()
        val sessionCiphertext = storm.getString("session")
        val deviceCiphertext = storm.getString("device_id")

        cipher.unavailable = true
        val storage = StormAuthStorage(storm, cipher)
        storage.preload()

        assertNull(storage.getString("session"))
        assertNull(storage.getString("device_id"))
        assertEquals(CredentialAvailability.Unavailable, storage.entryState("session"))
        assertEquals(CredentialAvailability.Unavailable, storage.entryState("device_id"))
        assertFailsWith<IllegalStateException> { storage.putString("device_id", "replacement") }
        assertFailsWith<IllegalStateException> { storage.remove("device_id") }
        assertFailsWith<IllegalStateException> { storage.putString("session", "replacement") }
        assertFailsWith<IllegalStateException> { storage.remove("session") }
        assertEquals(deviceCiphertext, storm.getString("device_id"))
        assertEquals(sessionCiphertext, storm.getString("session"))

        cipher.unavailable = false
        storage.preload()

        assertEquals(CredentialAvailability.Available, storage.entryState("session"))
        assertEquals(CredentialAvailability.Available, storage.entryState("device_id"))
        assertEquals(session, storage.getString("session"))
        assertEquals(device, storage.getString("device_id"))
    }

    @Test
    fun encryptionFailureLeavesMemoryAndStormUntouched() = runTest {
        val storm = MemoryStore()
        val cipher = FakeCipher()
        val storage = StormAuthStorage(storm, cipher)
        storage.preload()
        cipher.failEncrypt = true

        assertFailsWith<IllegalStateException> { storage.putString("session", session) }

        assertNull(storage.getString("session"))
        assertNull(storm.getString("session"))
    }

    @Test
    fun flushFailureRestoresInMemorySnapshotToPersistedValueAndPropagates() = runTest {
        val storm = MemoryStore()
        val cipher = FakeCipher()
        val storage = StormAuthStorage(storm, cipher)
        storage.preload()
        storage.putString("session", session)
        storage.flushVerified()

        val next = StormAuthStorage(storm, cipher)
        next.preload()
        storm.failFlush = true
        val updated = session.replace("access-1", "access-2")
        next.putString("session", updated)
        assertEquals(updated, next.getString("session"))

        assertFailsWith<IllegalStateException> { next.flushVerified() }

        assertEquals(session, next.getString("session"))
        assertEquals(session, sessionFor(storm, cipher))
    }

    @Test
    fun logoutRemovesSessionAndColdStartStaysLoggedOut() = runTest {
        val storm = MemoryStore()
        val cipher = FakeCipher()
        val first = StormAuthStorage(storm, cipher)
        first.preload()
        first.putString("session", session)
        first.putString("device_id", device)
        first.flushVerified()

        first.remove("session")
        first.flushVerified()
        assertNull(first.getString("session"))

        val second = StormAuthStorage(storm, cipher)
        second.preload()
        assertNull(second.getString("session"))
        assertEquals(device, second.getString("device_id"))
    }

    @Test
    fun webWithoutCipherStoresReadableStormValueAndSurvivesRestart() = runTest {
        val storm = MemoryStore()
        val first = StormAuthStorage(storm, null)
        first.preload()
        first.putString("session", session)
        first.flushVerified()
        assertEquals(session, storm.getString("session"))

        val second = StormAuthStorage(storm, null)
        second.preload()
        assertEquals(session, second.getString("session"))
    }

    private suspend fun sessionFor(storm: MemoryStore, cipher: FakeCipher): String? =
        storm.getString("session")?.takeIf { it.startsWith("v1:") }?.let { cipher.decrypt(it) }

    private class MemoryStore(initial: Map<String, String> = emptyMap()) : KeyValueStore {
        private var persisted = initial.toMutableMap()
        private var live = initial.toMutableMap()
        var failFlush = false

        override fun getString(key: String, defaultValue: String?): String? = live[key] ?: defaultValue
        override fun putString(key: String, value: String) { live[key] = value }
        override fun getLong(key: String, defaultValue: Long): Long = live[key]?.toLongOrNull() ?: defaultValue
        override fun putLong(key: String, value: Long) { live[key] = value.toString() }
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            live[key]?.toBooleanStrictOrNull() ?: defaultValue
        override fun putBoolean(key: String, value: Boolean) { live[key] = value.toString() }
        override fun getInt(key: String, defaultValue: Int): Int = live[key]?.toIntOrNull() ?: defaultValue
        override fun putInt(key: String, value: Int) { live[key] = value.toString() }
        override fun getFloat(key: String, defaultValue: Float): Float = live[key]?.toFloatOrNull() ?: defaultValue
        override fun putFloat(key: String, value: Float) { live[key] = value.toString() }
        override fun getDouble(key: String, defaultValue: Double): Double =
            live[key]?.toDoubleOrNull() ?: defaultValue
        override fun putDouble(key: String, value: Double) { live[key] = value.toString() }
        override fun contains(key: String): Boolean = live.containsKey(key)
        override fun remove(key: String) { live.remove(key) }
        override suspend fun preload() {
            live = persisted.toMutableMap()
        }
        override suspend fun flush() { persisted = live.toMutableMap() }
        override suspend fun flushVerified() {
            if (failFlush) {
                live = persisted.toMutableMap()
                throw IllegalStateException("flush verification failed")
            }
            persisted = live.toMutableMap()
        }
    }
}
