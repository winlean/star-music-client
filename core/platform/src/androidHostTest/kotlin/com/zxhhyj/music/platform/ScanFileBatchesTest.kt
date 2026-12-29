package com.zxhhyj.music.platform

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ScanFileBatchesTest {
    @Test
    fun tenThousandFilesUse625CallsWithBoundedLifetimeAndStableOrder() = runTest {
        val uris = List(10_000) { it.toString() }
        val active = mutableSetOf<Int>()
        var calls = 0
        var files = 0
        withScanFileBatches(
            uris,
            open = { batch, retain ->
                assertTrue(active.isEmpty())
                calls++
                retain(batch.map { it.toInt() })
                true
            },
            duplicate = { fd -> (fd + 100).also { assertTrue(active.add(it)) } },
            release = { assertTrue(active.remove(it)) },
        ) { offset, paths ->
            assertEquals(files, offset)
            assertEquals(16, active.size)
            paths.forEach { assertEquals("/proc/self/fd/${100 + files++}", it) }
        }
        assertTrue(active.isEmpty())
        assertEquals(625, calls)
        assertEquals(uris.size, files)
    }

    @Test
    fun unreadableUriKeepsItsSlotAndLastBatchCanBeShort() = runTest {
        val closed = mutableListOf<Int>()
        withScanFileBatches(
            List(19) { it.toString() },
            open = { batch, retain ->
                retain(batch.map { if (it == "17") -1 else it.toInt() })
                true
            },
            duplicate = { it + 100 },
            release = { closed += it },
        ) { offset, paths ->
            if (offset == 16) assertEquals(listOf("/proc/self/fd/116", null, "/proc/self/fd/118"), paths)
        }
        assertEquals((100..118).filter { it != 117 }, closed)
    }

    @Test
    fun malformedBatchOrFailedDuplicateCannotReturnPartialResults() = runTest {
        val closed = mutableListOf<Int>()
        for (reply in listOf(listOf(1), listOf(1, 2))) {
            assertFailsWith<IOException> {
                withScanFileBatches(
                    listOf("a", "b"),
                    open = { _, retain -> retain(reply); true },
                    duplicate = { if (it == 1) 42 else -1 },
                    release = { closed += it },
                ) { _, _ -> error("invalid batch") }
            }
        }
        assertEquals(listOf(42), closed)
    }

    @Test
    fun cancellationWhileReadingClosesRetainedDescriptors() = runTest {
        val closed = mutableListOf<Int>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            withScanFileBatches(
                listOf("a", "b"),
                open = { _, retain -> retain(listOf(7, 8)); true },
                duplicate = { it + 10 },
                release = { closed += it },
            ) { _, _ -> awaitCancellation() }
        }
        job.cancelAndJoin()
        assertEquals(listOf(17, 18), closed)
    }
}
