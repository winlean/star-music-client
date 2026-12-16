package com.zxhhyj.music.app.startup

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StartupPipelineTest {
    @Test
    fun settingsReadinessIsIndependentOfLibraryLoading() = runTest {
        val settings = CompletableDeferred<Unit>()
        val library = CompletableDeferred<Unit>()
        val completed = mutableListOf<String>()
        val startup = launch {
            StartupPipeline(listOf(
                StartupStep(StartupPipeline.SETTINGS) { settings.await() },
                StartupStep(StartupPipeline.LIBRARY) { library.await() },
            )).run(onCompleted = { completed += it.name })
        }
        runCurrent()
        assertTrue(completed.isEmpty())
        settings.complete(Unit)
        runCurrent()
        assertEquals(listOf(StartupPipeline.SETTINGS), completed)
        assertFalse(startup.isCompleted)
        library.complete(Unit)
        startup.join()
        assertEquals(listOf(StartupPipeline.SETTINGS, StartupPipeline.LIBRARY), completed)
    }

    @Test
    fun failedSettingsNeverRunDependentStartupTasks() = runTest {
        val failure = IllegalStateException("Settings could not load")
        val completed = mutableListOf<String>()
        val failed = mutableListOf<String>()
        var libraryStarted = false
        val error = assertFailsWith<IllegalStateException> {
            StartupPipeline(listOf(
                StartupStep(StartupPipeline.SETTINGS) { throw failure },
                StartupStep(StartupPipeline.LIBRARY) { libraryStarted = true },
            )).run(
                onCompleted = { completed += it.name },
                onFailed = { step, _ -> failed += step.name },
            )
        }
        assertSame(failure, error)
        assertEquals(listOf(StartupPipeline.SETTINGS), failed)
        assertTrue(completed.isEmpty())
        assertFalse(libraryStarted)
    }

    @Test
    fun laterFailureDoesNotPreventIndependentStartupTasks() = runTest {
        val completed = mutableListOf<String>()
        StartupPipeline(listOf(
            StartupStep(StartupPipeline.SETTINGS) {},
            StartupStep(StartupPipeline.LIBRARY) { error("Library unavailable") },
            StartupStep(StartupPipeline.PLAYBACK) {},
        )).run(onCompleted = { completed += it.name })
        assertEquals(listOf(StartupPipeline.SETTINGS, StartupPipeline.PLAYBACK), completed)
    }
}
