package com.zxhhyj.music.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 分层返回：宿主级 Sheet > Dialog > Panel > Page，组件级后注册先询问，销毁后永久失效。 / Layered back: host-level Sheet > Dialog > Panel > Page, component-level LIFO, permanently inert after release. */
class AppBackHandlingTest {

    @Test
    fun hostDispatchesFromTheHighestPriorityDown() {
        val dispatcher = AppBackDispatcher()
        val calls = mutableListOf<String>()

        dispatcher.register(BackPriority.Page) { calls += "page"; true }
        dispatcher.register(BackPriority.Panel) { calls += "panel"; true }
        dispatcher.register(BackPriority.Dialog) { calls += "dialog"; true }
        dispatcher.register(BackPriority.Sheet) { calls += "sheet"; true }

        assertTrue(dispatcher.dispatch())
        assertEquals(listOf("sheet"), calls)
    }

    @Test
    fun laterRegistrationsWinWithinTheSamePriority() {
        val dispatcher = AppBackDispatcher()
        val calls = mutableListOf<String>()

        dispatcher.register(BackPriority.Page) { calls += "first"; true }
        dispatcher.register(BackPriority.Page) { calls += "second"; true }

        assertTrue(dispatcher.dispatch())
        assertEquals(listOf("second"), calls)
    }

    @Test
    fun aDecliningHandlerLetsTheNextLayerConsume() {
        val dispatcher = AppBackDispatcher()
        val calls = mutableListOf<String>()

        // 当前没有 Sheet，Sheet 层拒绝消费后由 Dialog 层接手。 / No sheet open, so the dialog layer takes over.
        dispatcher.register(BackPriority.Sheet) { calls += "sheet"; false }
        dispatcher.register(BackPriority.Dialog) { calls += "dialog"; true }
        dispatcher.register(BackPriority.Page) { calls += "page"; true }

        assertTrue(dispatcher.dispatch())
        assertEquals(listOf("sheet", "dialog"), calls)
    }

    @Test
    fun nothingConsumesWhenEveryHandlerDeclines() {
        val dispatcher = AppBackDispatcher()
        dispatcher.register(BackPriority.Page) { false }
        assertFalse(dispatcher.dispatch())
    }

    @Test
    fun cancelledRegistrationsAreNeverAsked() {
        val dispatcher = AppBackDispatcher()
        val calls = mutableListOf<String>()

        val sheet = dispatcher.register(BackPriority.Sheet) { calls += "sheet"; true }
        dispatcher.register(BackPriority.Page) { calls += "page"; true }

        sheet.cancel()
        assertTrue(dispatcher.dispatch())
        assertEquals(listOf("page"), calls)
    }

    @Test
    fun clearingTheHostDispatcherStopsEverything() {
        val dispatcher = AppBackDispatcher()
        dispatcher.register(BackPriority.Page) { true }

        dispatcher.clear()

        assertTrue(dispatcher.isEmpty)
        assertFalse(dispatcher.dispatch())
    }

    @Test
    fun componentHandlerIsLastInFirstAsked() {
        val handler = AppBackHandler()
        val calls = mutableListOf<String>()

        handler.register { calls += "outer"; true }
        handler.register { calls += "inner"; true }

        assertTrue(handler.dispatch())
        assertEquals(listOf("inner"), calls)
    }

    @Test
    fun componentHandlerFallsBackToTheOuterCallback() {
        val handler = AppBackHandler()
        val calls = mutableListOf<String>()

        handler.register { calls += "outer"; true }
        handler.register { calls += "inner"; false }

        assertTrue(handler.dispatch())
        assertEquals(listOf("inner", "outer"), calls)
    }

    @Test
    fun releasedComponentHandlerIsInertAndRejectsNewCallbacks() {
        val handler = AppBackHandler()
        handler.register { true }
        handler.clear()

        assertFalse(handler.dispatch())
        handler.register { true }
        assertFalse(handler.dispatch())
    }

    @Test
    fun cancelledComponentCallbackIsSkippedAndRepeatedDispatchReflectsLiveState() {
        val handler = AppBackHandler()
        var selectionActive = true

        val registration = handler.register { selectionActive.also { selectionActive = false } }
        assertTrue(handler.dispatch())
        assertFalse(handler.dispatch())

        selectionActive = true
        registration.cancel()
        assertFalse(handler.dispatch())
    }
}
