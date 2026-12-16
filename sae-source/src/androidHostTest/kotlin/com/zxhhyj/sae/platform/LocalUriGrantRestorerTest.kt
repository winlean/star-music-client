package com.zxhhyj.sae.platform

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LocalUriGrantRestorerTest {
    private val music = "file://picker/Music/StarMusic"
    private val other = "file://picker/Music/StarMusic2"
    private val firstSong = "$music/one.mp3"
    private val secondSong = "$music/subfolder/two.flac"
    private val otherSong = "$other/three.mp3"

    @Test
    fun coldPlaybackRestoresPickedFolderBeforeOpeningIndexedChild() = runTest {
        val access = FakeAccess(music, other)
        val restorer = access.restorer()

        // A new process opens a persisted index entry without scanning the library first.
        assertEquals("/proc/self/fd/1", restorer.openSavedPath(firstSong, listOf(music, other)))
        assertEquals(listOf("activate:$music", "fd:$firstSong"), access.operations)
        assertEquals("/proc/self/fd/1", restorer.openSavedPath(secondSong, listOf(music, other)))
        assertEquals(listOf("activate:$music", "fd:$firstSong", "fd:$secondSong"), access.operations)
    }

    @Test
    fun importingAnotherRootDoesNotSkipRestorationOfSavedRoots() = runTest {
        val access = FakeAccess(music, other)
        val restorer = access.restorer()
        assertEquals(emptyList(), restorer.restore(listOf(other), force = true))
        assertEquals("/proc/self/fd/1", restorer.openSavedPath(firstSong, listOf(music, other)))
        assertEquals("/proc/self/fd/1", restorer.openSavedPath(otherSong, listOf(music, other)))
        assertEquals(listOf(listOf(other), listOf(music)), access.activationCalls)
    }

    @Test
    fun temporaryActivationFailureIsNotCachedAndCanRecover() = runTest {
        val access = FakeAccess()
        val restorer = access.restorer()
        assertNull(restorer.openSavedPath(firstSong, listOf(music)))
        access.persisted.add(music)
        assertEquals("/proc/self/fd/1", restorer.openSavedPath(firstSong, listOf(music)))
        assertEquals(listOf(listOf(music), listOf(music)), access.activationCalls)
    }

    @Test
    fun cachedGrantIsRestoredOnFailedOpenAndRetriedOnlyOnce() = runTest {
        val access = FakeAccess(music)
        val restorer = access.restorer()
        restorer.restore(listOf(music))
        access.active.clear()
        assertEquals("/proc/self/fd/1", restorer.openSavedPath(firstSong, listOf(music)))
        assertEquals(listOf("activate:$music", "fd:$firstSong", "activate:$music", "fd:$firstSong"), access.operations)

        access.active.clear()
        access.persisted.clear()
        access.operations.clear()
        assertNull(restorer.openSavedPath(firstSong, listOf(music)))
        assertEquals(listOf("fd:$firstSong", "activate:$music", "fd:$firstSong"), access.operations)
    }

    @Test
    fun missingRootsDoNotMarkOtherRootsOrEmptyInitialStateAsActivated() = runTest {
        val access = FakeAccess(music)
        val restorer = access.restorer()
        assertEquals(emptyList(), restorer.restore(emptyList()))
        assertEquals(listOf(other), restorer.restore(listOf(music, other)))
        assertEquals(listOf(other), restorer.restore(listOf(music, other)))
        assertEquals(listOf(listOf(music, other), listOf(other)), access.activationCalls)
    }

    @Test
    fun legacyFileWithNoSavedRootCanRestoreItsOwnPersistedGrant() = runTest {
        val access = FakeAccess(firstSong)
        val restorer = access.restorer()
        assertEquals("/proc/self/fd/1", restorer.openSavedPath(firstSong, emptyList()))
        assertEquals(listOf(listOf(firstSong)), access.activationCalls)
    }

    @Test
    fun concurrentOpensShareOneRootRestoration() = runTest {
        val access = FakeAccess(music)
        val restorer = access.restorer()
        val one = async { restorer.openSavedPath(firstSong, listOf(music)) }
        val two = async { restorer.openSavedPath(secondSong, listOf(music)) }
        assertEquals("/proc/self/fd/1", one.await())
        assertEquals("/proc/self/fd/1", two.await())
        assertEquals(listOf(listOf(music)), access.activationCalls)
    }

    private class FakeAccess(vararg grants: String) {
        val persisted = grants.toMutableSet()
        val active = mutableSetOf<String>()
        val activationCalls = mutableListOf<List<String>>()
        val operations = mutableListOf<String>()

        fun restorer() = LocalUriGrantRestorer(::activate, ::open)

        private suspend fun activate(uris: List<String>): List<String> {
            activationCalls += uris.toList()
            operations += "activate:${uris.joinToString(",")}"
            delay(1)
            val missing = uris.filter { it !in persisted }
            active.addAll(uris.filter { it !in missing })
            return missing
        }

        private suspend fun open(uri: String): String? {
            operations += "fd:$uri"
            return if (active.any { uri == it || uri.startsWith(it.trimEnd('/') + "/") }) "/proc/self/fd/1" else null
        }
    }
}
