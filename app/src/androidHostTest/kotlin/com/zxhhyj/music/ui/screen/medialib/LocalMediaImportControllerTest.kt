package com.zxhhyj.music.ui.screen.medialib

import com.zxhhyj.sae.domain.model.media.ProviderError
import com.zxhhyj.sae.domain.model.media.ProviderErrorCode
import com.zxhhyj.sae.domain.model.media.ProviderResult
import com.zxhhyj.music.platform.MediaFilePicker
import com.zxhhyj.music.platform.MediaFilePickerKind
import com.zxhhyj.music.platform.MediaFilePickerResult
import com.zxhhyj.sae.platform.MediaImportRollback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** 导入事务协调的纯协程回归，不打开窗口或修改用户媒体库。 / Coroutine-only import coordination regressions without windows or user-library mutations. */
class LocalMediaImportControllerTest {
    @Test
    fun bothModesPreservePathsAndSaveBeforeRefresh() = runBlocking {
        for (kind in MediaFilePickerKind.entries) {
            val events = mutableListOf<String>()
            val path = "/music/中文 空格 #100% 🎵.wav"
            val picker = FakePicker { selectedKind, title ->
                assertEquals(kind, selectedKind)
                assertEquals("Choose music", title)
                events += "pick"
                MediaFilePickerResult.Selected(listOf(path, path))
            }
            val controller = LocalMediaImportController(
                picker,
                savePaths = { paths ->
                    assertEquals(listOf(path), paths)
                    events += "save"
                    MediaImportRollback { error("Successful imports must not roll back") }
                },
                commitSelection = { events += "refresh"; ProviderResult.Success(Unit) },
            )
            assertEquals(LocalMediaImportResult.Imported, controller.importMedia(kind, "Choose music"))
            assertEquals(listOf("pick", "save", "refresh"), events)
            assertFalse(controller.busy.value)
        }
    }

    @Test
    fun cancelledPickerDoesNotSaveOrRefresh() = runBlocking {
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> MediaFilePickerResult.Cancelled },
            savePaths = { error("Cancelled selection must not persist paths") },
            commitSelection = { error("Cancelled selection must not refresh or change playback") },
        )
        assertEquals(LocalMediaImportResult.Cancelled, controller.importMedia(MediaFilePickerKind.Files, "Files"))
        assertFalse(controller.busy.value)
    }

    @Test
    fun pickerFailureDoesNotSaveOrRefresh() = runBlocking {
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> MediaFilePickerResult.Failure("Portal unavailable") },
            savePaths = { error("Picker failure must not persist paths") },
            commitSelection = { error("Picker failure must not refresh") },
        )
        assertEquals(LocalMediaImportResult.Failure("Portal unavailable"), controller.importMedia(MediaFilePickerKind.Directory, "Folder"))
        assertFalse(controller.busy.value)
    }

    @Test
    fun thrownPickerFailureReleasesBusyState() = runBlocking {
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> throw IllegalStateException("Native picker failed") },
            savePaths = { error("Picker failure must not persist paths") },
            commitSelection = { error("Picker failure must not refresh") },
        )
        assertEquals(LocalMediaImportResult.Failure("Native picker failed"), controller.importMedia(MediaFilePickerKind.Files, "Files"))
        assertFalse(controller.busy.value)
    }

    @Test
    fun emptyOrBlankSelectionDoesNotMutateLibrary() = runBlocking {
        for (paths in listOf(emptyList(), listOf(""), listOf("/valid.wav", " "))) {
            val controller = LocalMediaImportController(
                FakePicker { _, _ -> MediaFilePickerResult.Selected(paths) },
                savePaths = { error("Invalid picker output must not be persisted") },
                commitSelection = { error("Invalid picker output must not refresh") },
            )
            assertIs<LocalMediaImportResult.Failure>(controller.importMedia(MediaFilePickerKind.Files, "Files"))
            assertFalse(controller.busy.value)
        }
    }

    @Test
    fun persistenceFailureDoesNotRefreshAndIsVisible() = runBlocking {
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> MediaFilePickerResult.Selected(listOf("/song.wav")) },
            savePaths = { throw IllegalStateException("Disk is read-only") },
            commitSelection = { error("Persistence failure must not replace the media index") },
        )
        assertEquals(LocalMediaImportResult.Failure("Disk is read-only"), controller.importMedia(MediaFilePickerKind.Files, "Files"))
        assertFalse(controller.busy.value)
    }

    @Test
    fun scanFailureRollsBackNewRootsAndIsReturnedInsteadOfSuccess() = runBlocking {
        var rolledBack = false
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> MediaFilePickerResult.Selected(listOf("/music")) },
            savePaths = { MediaImportRollback { rolledBack = true } },
            commitSelection = { ProviderResult.Failure(ProviderError(ProviderErrorCode.IO, "Directory is unreadable")) },
        )
        assertEquals(LocalMediaImportResult.Failure("Directory is unreadable"), controller.importMedia(MediaFilePickerKind.Directory, "Folder"))
        assertTrue(rolledBack)
        assertFalse(controller.busy.value)
    }

    @Test
    fun coroutineCancellationIsNotConvertedToImportFailure() = runBlocking {
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> throw CancellationException("Leaving import") },
            savePaths = { error("Cancelled coroutine must not persist paths") },
            commitSelection = { error("Cancelled coroutine must not refresh") },
        )
        assertFailsWith<CancellationException> { controller.importMedia(MediaFilePickerKind.Files, "Files") }
        assertFalse(controller.busy.value)
    }

    @Test
    fun concurrentImportCannotStartASecondPicker() = runBlocking {
        val selection = CompletableDeferred<MediaFilePickerResult>()
        var pickerCalls = 0
        var refreshCalls = 0
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> pickerCalls++; selection.await() },
            savePaths = { MediaImportRollback {} },
            commitSelection = { refreshCalls++; ProviderResult.Success(Unit) },
        )
        val first = async(start = CoroutineStart.UNDISPATCHED) { controller.importMedia(MediaFilePickerKind.Files, "Files") }
        assertTrue(controller.busy.value)
        assertEquals(LocalMediaImportResult.Busy, controller.importMedia(MediaFilePickerKind.Directory, "Folder"))
        assertEquals(1, pickerCalls)
        selection.complete(MediaFilePickerResult.Selected(listOf("/song.wav")))
        assertEquals(LocalMediaImportResult.Imported, first.await())
        assertEquals(1, refreshCalls)
        assertFalse(controller.busy.value)
    }

    @Test
    fun unsupportedModeIsNotExposedOrInvoked() = runBlocking {
        val picker = object : MediaFilePicker {
            override val supportedKinds: Set<MediaFilePickerKind> = emptySet()
            override suspend fun pick(kind: MediaFilePickerKind, title: String): MediaFilePickerResult =
                error("Unsupported picker must not be invoked")
        }
        val controller = LocalMediaImportController(picker, { MediaImportRollback {} }, { error("Unsupported mode must not refresh") })
        assertTrue(controller.supportedKinds.isEmpty())
        assertIs<LocalMediaImportResult.Failure>(controller.importMedia(MediaFilePickerKind.Files, "Files"))
        assertFalse(controller.busy.value)
    }

    @Test
    fun thrownRefreshFailureRollsBackNewRoots() = runBlocking {
        var rolledBack = false
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> MediaFilePickerResult.Selected(listOf("/music")) },
            savePaths = { MediaImportRollback { rolledBack = true } },
            commitSelection = { throw IllegalStateException("Index write failed") },
        )
        assertEquals(LocalMediaImportResult.Failure("Index write failed"), controller.importMedia(MediaFilePickerKind.Directory, "Folder"))
        assertTrue(rolledBack)
        assertFalse(controller.busy.value)
    }

    @Test
    fun cancellingBeforeRefreshPublishesRollsBackNewRoots() = runBlocking {
        var rolledBack = false
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> MediaFilePickerResult.Selected(listOf("/music")) },
            savePaths = { MediaImportRollback { rolledBack = true } },
            commitSelection = { throw CancellationException("Scan cancelled before publishing") },
        )
        assertFailsWith<CancellationException> { controller.importMedia(MediaFilePickerKind.Directory, "Folder") }
        assertTrue(rolledBack)
        assertFalse(controller.busy.value)
    }

    @Test
    fun rollbackFailureIsVisibleAndIsNotRetriedTwice() = runBlocking {
        var rollbacks = 0
        val controller = LocalMediaImportController(
            FakePicker { _, _ -> MediaFilePickerResult.Selected(listOf("/music")) },
            savePaths = { MediaImportRollback { rollbacks++; throw IllegalStateException("Disk is read-only") } },
            commitSelection = { ProviderResult.Failure(ProviderError(ProviderErrorCode.IO, "Scan failed")) },
        )
        val result = assertIs<LocalMediaImportResult.Failure>(controller.importMedia(MediaFilePickerKind.Directory, "Folder"))
        assertTrue(result.message.contains("Scan failed"))
        assertTrue(result.message.contains("Disk is read-only"))
        assertEquals(1, rollbacks)
        assertFalse(controller.busy.value)
    }

    private class FakePicker(
        val select: suspend (MediaFilePickerKind, String) -> MediaFilePickerResult,
    ) : MediaFilePicker {
        override val supportedKinds = MediaFilePickerKind.entries.toSet()
        override suspend fun pick(kind: MediaFilePickerKind, title: String): MediaFilePickerResult = select(kind, title)
    }
}
