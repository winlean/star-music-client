package com.zxhhyj.music.domain.library

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DeviceDownloadsTest {
    private val copy = DownloadedTrack(
        cacheKey = "a|1", location = "/downloads/1.flac", sourceId = "a", itemKey = "1",
    )
    private val song = copy.toSongBean()

    @Test
    fun badgeTracksOnlyExplicitTransfersAndCommittedCopies() = runTest {
        val saved = mutableStateOf<DownloadedTrack?>(null)
        val complete = CompletableDeferred<Unit>()
        var started = 0
        lateinit var progress: (Float?) -> Unit
        val results = mutableListOf<TrackDownloadResult>()
        val downloads = DeviceDownloads("a", this, { results += it }, { _, report ->
            started++
            progress = report
            complete.await()
            saved.value = copy
            TrackDownloadResult.Saved(copy.location)
        }, { saved.value })
        val badge = derivedStateOf { downloads.stateOf(song) }
        assertNull(badge.value)
        downloads.start(song)
        val task = assertIs<DeviceDownload.Active>(badge.value)
        assertNull(task.percent)
        progress(0.0625f)
        assertEquals(6, task.percent)
        downloads.start(song)
        assertEquals(1, started)
        assertSame(task, downloads.running.single())
        progress(1f)
        assertSame(task, badge.value, "Receiving the last byte isn't a successful file commit")
        complete.complete(Unit)
        yield()
        assertTrue(downloads.running.isEmpty())
        assertIs<TrackDownloadResult.Saved>(results.single())
        assertEquals(DeviceDownload.Saved(copy), badge.value)
        saved.value = null
        assertNull(badge.value)
    }

    @Test
    fun cancelAndFailureLeaveNoStalePercentageAndAllowRetry() = runTest {
        val results = mutableListOf<TrackDownloadResult>()
        var first = true
        val downloads = DeviceDownloads("a", this, { results += it }, { _, report ->
            report(0.18f)
            if (first) {
                first = false
                awaitCancellation()
            }
            TrackDownloadResult.Failed(DownloadErrorCode.NETWORK)
        }, { null })
        downloads.start(song)
        downloads.cancel(song)
        yield()
        assertNull(downloads.stateOf(song))
        assertTrue(results.isEmpty())
        downloads.start(song)
        assertIs<TrackDownloadResult.Failed>(results.single())
        assertNull(downloads.stateOf(song))
    }

    @Test
    fun failedRedownloadPreservesExistingLocalCopy() = runTest {
        val downloads = DeviceDownloads("a", this, {}, { _, _ ->
            TrackDownloadResult.Failed(DownloadErrorCode.INVALID_RESPONSE)
        }, { copy })
        downloads.start(song)
        assertEquals(DeviceDownload.Saved(copy), downloads.stateOf(song))
    }

    @Test
    fun wrongSourceAndMismatchedRegistrationsNeverProduceBadges() = runTest {
        val downloads = DeviceDownloads("a", this, {}, { _, _ -> error("wrong source") }, { copy })
        val other = song.copy(sourceId = "b")
        downloads.start(other)
        assertTrue(downloads.running.isEmpty())
        assertNull(downloads.stateOf(other))
        assertNull(downloads.stateOf(song.copy(data = "2")))
        assertNull(downloads.stateOf(song.copy(sourceId = null)))
    }

    @Test
    fun leavingAccountCancelsItsUnfinishedTransfers() = runTest {
        val lifetime = Job()
        val downloads = DeviceDownloads("a", CoroutineScope(coroutineContext + lifetime), {}, { _, report ->
            report(0.25f)
            awaitCancellation()
        }, { null })
        downloads.start(song)
        assertEquals(1, downloads.running.size)
        lifetime.cancel()
        lifetime.join()
        assertNull(downloads.stateOf(song))
    }
}
