package com.zxhhyj.music.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 会话历史：记录、前进/后退、分支截断、容量淘汰、事务合并与关闭。
 * Session history: recording, traversal, branch truncation, eviction, transactions, closing.
 */
class AppNavHistoryTest {

    private class Fixture(maxEntries: Int = AppNavHistory.DEFAULT_MAX_ENTRIES) {
        var current: Int = 0
        val discarded = mutableListOf<Int>()
        val history = AppNavHistory<Int>(
            capture = { current },
            restore = { current = it },
            maxEntries = maxEntries,
        ).apply { onDiscard = { discarded += it } }
    }

    @Test
    fun firstVisitIsTheInitialState() {
        val fixture = Fixture()
        assertEquals(listOf(1L), fixture.history.entryIds)
        assertEquals(1L, fixture.history.currentEntryId)
        assertEquals(0, fixture.history.visits.single().snapshot)
        assertFalse(fixture.history.canGoBack)
        assertFalse(fixture.history.canGoForward)
    }

    @Test
    fun repeatedRecordingOfTheSameStateDoesNotAddAVisit() {
        val fixture = Fixture()
        assertFalse(fixture.history.record())
        assertEquals(1, fixture.history.entryIds.size)

        fixture.current = 1
        assertTrue(fixture.history.record())
        assertFalse(fixture.history.record())
        assertEquals(2, fixture.history.entryIds.size)
    }

    @Test
    fun backAndForwardTraverseVisitsWithoutReallocatingIds() {
        val fixture = Fixture()
        fixture.current = 1
        fixture.history.record()
        fixture.current = 2
        fixture.history.record()

        val ids = fixture.history.entryIds
        assertEquals(3, ids.size)

        assertTrue(fixture.history.back())
        assertEquals(1, fixture.current)
        assertTrue(fixture.history.back())
        assertEquals(0, fixture.current)
        assertFalse(fixture.history.back())

        assertEquals(ids, fixture.history.entryIds)
        assertEquals(ids[0], fixture.history.currentEntryId)

        assertTrue(fixture.history.forward())
        assertEquals(1, fixture.current)
        assertEquals(ids[1], fixture.history.currentEntryId)
    }

    @Test
    fun goToJumpsToAKnownVisitAndIgnoresUnknownIds() {
        val fixture = Fixture()
        fixture.current = 1
        fixture.history.record()
        fixture.current = 2
        fixture.history.record()

        val first = fixture.history.entryIds.first()
        assertTrue(fixture.history.goTo(first))
        assertEquals(0, fixture.current)
        assertFalse(fixture.history.goTo(first))
        assertFalse(fixture.history.goTo(9_999L))
    }

    @Test
    fun recordingAfterGoingBackTruncatesTheForwardBranch() {
        val fixture = Fixture()
        fixture.current = 1
        fixture.history.record()
        fixture.current = 2
        fixture.history.record()
        assertTrue(fixture.history.back())
        val backBranchId = fixture.history.currentEntryId

        fixture.current = 3
        assertTrue(fixture.history.record())

        assertFalse(fixture.history.canGoForward)
        assertEquals(backBranchId, fixture.history.visits[1].id)
        assertEquals(listOf(2), fixture.discarded)
        assertEquals(2, fixture.history.currentIndex)
        assertTrue(fixture.history.entryIds.contains(backBranchId))
    }

    @Test
    fun capacityEvictsTheOldestVisitsAndReportsThem() {
        val fixture = Fixture(maxEntries = 2)
        fixture.current = 1
        fixture.history.record()
        fixture.current = 2
        fixture.history.record()

        assertEquals(2, fixture.history.entryIds.size)
        assertEquals(listOf(0), fixture.discarded)
        assertEquals(listOf(1, 2), fixture.history.visits.map { it.snapshot })
        assertEquals(1, fixture.history.currentIndex)
    }

    @Test
    fun transactionsRecordOnlyTheFinalState() {
        val fixture = Fixture()
        fixture.history.transaction {
            fixture.current = 1
            fixture.history.record()
            fixture.current = 2
        }
        assertEquals(2, fixture.history.entryIds.size)
        assertEquals(2, fixture.current)
        assertEquals(2, fixture.history.visits.last().snapshot)
    }

    @Test
    fun recordBackAlignsWithAnEarlierVisitInsteadOfAppending() {
        val fixture = Fixture()
        fixture.current = 1
        fixture.history.record()
        fixture.current = 2
        fixture.history.record()

        fixture.current = 1
        assertTrue(fixture.history.recordBack())
        assertEquals(1, fixture.history.currentIndex)
        assertEquals(3, fixture.history.entryIds.size)
        assertEquals(listOf(0, 1, 2), fixture.history.visits.map { it.snapshot })
    }

    @Test
    fun recordBackUpdatesTheCurrentVisitWhenTheParentWasNeverRecorded() {
        val fixture = Fixture()
        fixture.current = 1
        fixture.history.record()
        fixture.current = 2
        fixture.history.record()

        fixture.current = 7
        assertTrue(fixture.history.recordBack())
        assertEquals(2, fixture.history.currentIndex)
        assertEquals(7, fixture.history.visits.last().snapshot)
        assertEquals(listOf(2), fixture.discarded)
    }

    @Test
    fun closedHistoryIgnoresFurtherWork() {
        val fixture = Fixture()
        fixture.history.close()

        fixture.current = 1
        assertFalse(fixture.history.record())
        assertFalse(fixture.history.canGoBack)
        assertEquals(1, fixture.history.visits.size)
    }
}
