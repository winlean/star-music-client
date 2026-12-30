package com.zxhhyj.music.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MusicToastTest {
    private val queue = ToastQueue()
    private val messages get() = queue.messages.value

    @Test
    fun blankMessagesAreIgnored() {
        queue.post(ToastMessage("  \n ", ToastKind.Failure))
        assertTrue(messages.isEmpty())
    }

    @Test
    fun repeatedMessagesResetTimeoutWithoutAddingCopies() {
        val first = ToastMessage("Saved", ToastKind.Success)
        val refreshed = ToastMessage("Saved", ToastKind.Success)
        queue.post(first)
        queue.post(refreshed)
        queue.finish(first)
        assertSame(refreshed, messages.single())
        queue.finish(refreshed)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun rapidControlsReplaceInPlaceWithoutLosingPendingResults() {
        val first = ToastMessage("10%", ToastKind.Volume)
        val result = ToastMessage("Saved", ToastKind.Success)
        val mode = ToastMessage("Shuffle", ToastKind.PlayMode)
        queue.post(first)
        queue.post(result)
        repeat(50) { queue.post(ToastMessage("$it%", ToastKind.Volume)) }
        queue.post(mode)
        queue.finish(first)
        assertEquals(listOf(mode, result), messages)
        queue.finish(mode)
        assertSame(result, messages.single())
    }

    @Test
    fun controlsDoNotSurfaceLateAfterAnError() {
        val error = ToastMessage("Offline", ToastKind.Failure)
        queue.post(error)
        queue.post(ToastMessage("80%", ToastKind.Volume))
        assertSame(error, messages.single())
    }

    @Test
    fun backlogIsBoundedAndPrefersErrors() {
        val shown = ToastMessage("Imported", ToastKind.Success)
        val error = ToastMessage("Offline", ToastKind.Failure)
        val retry = ToastMessage("Retry failed", ToastKind.Failure)
        queue.post(shown)
        queue.post(error)
        queue.post(ToastMessage("Saved", ToastKind.Success))
        queue.post(retry)
        queue.post(ToastMessage("Deleted", ToastKind.Success))
        assertEquals(listOf(shown, error, retry), messages)
    }

    @Test
    fun longerMessagesAndErrorsAllowMoreReadingTime() {
        val control = ToastMessage("80%", ToastKind.Volume)
        val success = ToastMessage("Saved", ToastKind.Success)
        val error = ToastMessage("Offline", ToastKind.Failure)
        val details = ToastMessage("Offline\nPlease reconnect", ToastKind.Failure)
        assertTrue(control.durationMs < success.durationMs)
        assertTrue(success.durationMs < error.durationMs)
        assertTrue(error.durationMs < details.durationMs)
    }
}
