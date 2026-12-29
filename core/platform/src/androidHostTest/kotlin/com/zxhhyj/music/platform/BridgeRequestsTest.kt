package com.zxhhyj.music.platform

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class BridgeRequestsTest {
    private val requests = BridgeRequests()

    @Test
    fun capturesSynchronousReplyOnceBeforeSubmitReturns() = runTest {
        val captures = mutableListOf<String>()
        val response = requests.call(100, { captures += it }) { id ->
            requests.complete(id, "first")
            requests.complete(id, "duplicate")
            assertEquals(listOf("first"), captures)
            true
        }
        assertEquals("first", response)
    }

    @Test
    fun disconnectReleasesAllRequestsAndOldReplyCannotCompleteNewCall() = runTest {
        val ids = mutableListOf<Int>()
        val pending = List(2) {
            async(start = CoroutineStart.UNDISPATCHED) { requests.call(100) { ids.add(it) } }
        }
        requests.disconnect()
        pending.forEach { assertNull(it.await()) }
        val current = async(start = CoroutineStart.UNDISPATCHED) { requests.call(100) { ids.add(it) } }
        requests.complete(ids.first(), "stale")
        assertFalse(current.isCompleted)
        requests.complete(ids.last(), "current")
        assertEquals("current", current.await())
    }

    @Test
    fun lateRepliesAfterTimeoutCancellationOrRejectionDoNotCaptureFiles() = runTest {
        val ids = mutableListOf<Int>()
        var captures = 0
        val capture: (String) -> Unit = { captures++ }
        assertNull(requests.call(100, capture) { ids.add(it) })
        val pending = async(start = CoroutineStart.UNDISPATCHED) { requests.call(100, capture) { ids.add(it) } }
        pending.cancelAndJoin()
        assertNull(requests.call(100, capture) { ids += it; false })
        ids.forEach { requests.complete(it, "late") }
        assertEquals(3, ids.size)
        assertEquals(0, captures)
    }

    @Test
    fun captureFailureReachesCallerWithoutEscapingCallback() = runTest {
        var returned = false
        assertFailsWith<IllegalArgumentException> {
            requests.call(100, { throw IllegalArgumentException("bad payload") }) { id ->
                requests.complete(id, "malformed")
                returned = true
                true
            }
        }
        assertEquals(true, returned)
    }
}
