package com.zxhhyj.music.ui.screen.main

import com.zxhhyj.music.ui.presentation.settings.SettingsOutput

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import com.zxhhyj.music.ui.feature.StarPrimaryNavigation
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.navigation.SheetDestination
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 只组合 controller 的生命周期，验证宽度重组不会重建它们。/ Compose only controller lifetimes to verify width recomposition never rebuilds the shell, stacks, or player layer, without UI or platform services. */
@kotlin.test.Ignore("Needs an Android runtime: the Compose runtime calls android.os.Trace, which the host test JVM does not mock.")
class MainPlaybackResizePolicyTest {

    @Test
    fun widthRecompositionRetainsTheShellStacksHistoryAndOpenPanel() {
        val entries = StarPrimaryNavigation
        for (initiallyCompact in listOf(true, false)) {
            val compact = mutableStateOf(initiallyCompact)
            lateinit var observed: ControllerState

            runControllerComposition(
                content = {
                    val currentCompact = compact.value
                    val shell = remember { MainNavigationShell() }
                    DisposableEffect(shell) {
                        onDispose { shell.dispose() }
                    }
                    SideEffect {
                        observed = ControllerState(currentCompact, shell)
                    }
                },
            ) { recomposer ->
                val original = observed
                val shell = original.shell
                assertEquals(ScreenDestination.Main, shell.navigator.currentScreen)
                assertEquals(HomeNavigationDestination.MediaLib, shell.navigator.currentHome)
                assertEquals(1, shell.history.entryIds.size)

                shell.navigator.showHome(HomeNavigationDestination.More)
                shell.navigator.push(ScreenDestination.PlayListCnt("playlist"))
                shell.navigator.push(ScreenDestination.Search(SearchScreenTabs.Single))
                val searchRoute = shell.navigationState.currentKey
                assertTrue(shell.navigator.historyBack())
                val mainRoutes = shell.navigationState.currentSubStack.toList()
                val homeRoutes = shell.navigationState.topLevelStack.toList()
                val ids = shell.history.entryIds
                val currentId = shell.history.currentEntryId
                shell.playback.panelController.swipeTo(PanelState.EXPANDED)
                shell.overlayActions.replaceSheet(SheetDestination.Equalizer)
                val sheetEntry = shell.sheets.lastOrNull()
                assertEquals(SheetDestination.Equalizer, sheetEntry?.route)

                for (nextCompact in listOf(!initiallyCompact, initiallyCompact, !initiallyCompact)) {
                    compact.value = nextCompact
                    Snapshot.sendApplyNotifications()
                    recomposer.awaitIdle()

                    assertEquals(nextCompact, observed.compact)
                    assertSame(shell, observed.shell)
                    assertSame(entries, observed.shell.primaryNavigation)
                    assertSame(sheetEntry, shell.sheets.lastOrNull())
                    assertEquals(PanelState.EXPANDED, shell.playback.panelController.panelState)
                    assertEquals(mainRoutes, shell.navigationState.currentSubStack.toList())
                    assertEquals(homeRoutes, shell.navigationState.topLevelStack.toList())
                    assertEquals(ids, shell.history.entryIds)
                    assertEquals(currentId, shell.history.currentEntryId)
                    assertTrue(shell.history.canGoForward)
                }

                shell.overlayActions.dismissSheet()
                shell.playback.panelController.swipeTo(PanelState.COLLAPSED)
                assertTrue(shell.navigator.historyForward())
                assertSame(searchRoute, shell.navigationState.currentKey)
                assertEquals(ids, shell.history.entryIds)
            }
        }
    }

    @Test
    fun compactChromeReactsToTabsSettingsAndBackWithoutOtherUiChanges() {
        val entries = StarPrimaryNavigation
        val library = entries.single { it.id == "library" }
        val more = entries.single { it.id == "settings" }
        val observed = MutableStateFlow<MainNavigationChrome?>(null)
        val shell = MainNavigationShell()
        suspend fun awaitChrome(stage: String, predicate: (MainNavigationChrome) -> Boolean): MainNavigationChrome =
            withTimeoutOrNull(1_000) { observed.filterNotNull().first(predicate) }
                ?: error("Navigation chrome did not reach $stage; last state: ${observed.value}")

        try {
            runControllerComposition(content = {
                val chrome = shell.observeNavigationChrome(compact = true, privacyAgreed = true)
                SideEffect { observed.value = chrome }
            }) {
                val initial = awaitChrome("initial library") { !it.hasBackTarget }
                assertTrue(library.isSelected(initial.currentScreen, initial.currentHome))
                assertFalse(more.isSelected(initial.currentScreen, initial.currentHome))

                shell.navigator.showHome(HomeNavigationDestination.More)
                val moreTab = awaitChrome("more tab") { it.currentHome == HomeNavigationDestination.More && it.hasBackTarget }
                assertFalse(library.isSelected(moreTab.currentScreen, moreTab.currentHome))
                assertTrue(more.isSelected(moreTab.currentScreen, moreTab.currentHome))
                assertFalse(moreTab.canPop)

                shell.coordinator.onSettingsOutput(SettingsOutput.OpenPage(ScreenDestination.MediaLibrarySettings))
                val child = awaitChrome("media library settings") { it.currentScreen == ScreenDestination.MediaLibrarySettings }
                assertTrue(child.canPop)
                assertTrue(child.hasBackTarget)
                val visitIds = shell.history.entryIds

                assertTrue(shell.dispatchPageBack(compact = true))
                val parent = awaitChrome("back to more") { it.currentScreen == ScreenDestination.Main && it.history.currentEntryId == moreTab.history.currentEntryId }
                assertFalse(parent.canPop)
                assertTrue(more.isSelected(parent.currentScreen, parent.currentHome))
                assertEquals(visitIds, parent.history.entryIds)

                assertTrue(shell.dispatchPageBack(compact = true))
                val root = awaitChrome("back to library") { it.currentHome == HomeNavigationDestination.MediaLib && !it.hasBackTarget }
                assertTrue(library.isSelected(root.currentScreen, root.currentHome))
                assertFalse(shell.dispatchPageBack(compact = true))
                assertTrue(root.history.canGoForward)

                shell.selection.start(shell.mediaLib.selectionScope, "track", 0)
                Snapshot.sendApplyNotifications()
                assertTrue(awaitChrome("selection active") { it.hasBackTarget }.backBlocked)
                assertTrue(shell.dispatchPageBack(compact = true))
                Snapshot.sendApplyNotifications()
                awaitChrome("selection cleared") { !it.hasBackTarget }
                assertFalse(shell.selection.active)

                shell.overlayActions.showCreatePlayList()
                assertFalse(awaitChrome("dialog open") { it.hasBackTarget && it.backBlocked }.canNavigatePages)
                shell.dialogs.clear()
                awaitChrome("dialog closed") { !it.hasBackTarget }
                shell.overlayActions.showStart()
                assertFalse(awaitChrome("sheet open") { it.hasBackTarget && it.backBlocked }.canNavigatePages)
                shell.overlayActions.dismissSheet()
                assertTrue(awaitChrome("sheet closed") { !it.hasBackTarget }.canNavigatePages)
            }
        } finally {
            shell.dispose()
        }
    }

    private data class ControllerState(
        val compact: Boolean,
        val shell: MainNavigationShell,
    )

    /** 绑定一个只含 runtime 的组合，并在取消或断言失败时释放资源。/ Bound a runtime-only composition and release resources on cancellation or assertion failure. */
    private fun runControllerComposition(
        content: @Composable () -> Unit,
        assertions: suspend (Recomposer) -> Unit,
    ) = runBlocking(TestFrameClock()) {
        withTimeout(5_000L) {
            val recomposer = Recomposer(coroutineContext)
            val composition = Composition(NoUiApplier(), recomposer)
            // 没有 UI 宿主时，把全局写入从 Flow 收集者转发给重组器。/ With no UI host, relay global writes from Flow collectors to the recomposer.
            val writes = Channel<Unit>(Channel.CONFLATED)
            val observer = Snapshot.registerGlobalWriteObserver { writes.trySend(Unit) }
            val snapshotPump = launch {
                for (ignored in writes) Snapshot.sendApplyNotifications()
            }
            val runner = launch(start = CoroutineStart.UNDISPATCHED) {
                recomposer.runRecomposeAndApplyChanges()
            }
            try {
                composition.setContent(content)
                Snapshot.sendApplyNotifications()
                recomposer.awaitIdle()
                assertions(recomposer)
            } finally {
                composition.dispose()
                observer.dispose()
                writes.close()
                recomposer.cancel()
                runner.cancelAndJoin()
                snapshotPump.cancelAndJoin()
            }
        }
    }

    private class TestFrameClock : MonotonicFrameClock {
        private var timeNanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            yield()
            timeNanos += 16_000_000L
            return onFrame(timeNanos)
        }
    }

    private class NoUiApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Playback policy tests must not emit UI nodes")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Playback policy tests must not emit UI nodes")
        override fun move(from: Int, to: Int, count: Int) = error("Playback policy tests must not move UI nodes")
        override fun remove(index: Int, count: Int) = error("Playback policy tests must not remove UI nodes")
        override fun onClear() = Unit
    }
}
