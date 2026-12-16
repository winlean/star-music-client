package com.zxhhyj.music.ui.screen.main

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.di.starInject
import com.zxhhyj.music.platform.PlatformBackHandler
import com.zxhhyj.music.platform.PlatformEdgeToEdge
import com.zxhhyj.music.platform.PlatformNavigationInput
import com.zxhhyj.music.platform.exitApplication
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.ui.basic.SlidingPanel
import com.zxhhyj.music.ui.feature.playerMenuActions
import com.zxhhyj.music.ui.navigation.BackPriority
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.LocalPageNavigationBlocker
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.library.MediaDownloadController
import com.zxhhyj.music.ui.item.LocalDownloadStates
import com.zxhhyj.music.ui.item.LocalMediaCatalog
import com.zxhhyj.music.ui.item.LocalSongActions
import com.zxhhyj.music.ui.item.SongActions
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.selection.LocalSelectionManager
import com.zxhhyj.music.ui.screen.play.PlayScreen
import com.zxhhyj.music.ui.state.rememberRetained
import com.zxhhyj.music.ui.theme.PanelAnimation
import com.zxhhyj.music.ui.theme.isSystemInDarkMode
import com.zxhhyj.ui.basic.LocalAppBackHandler
import com.zxhhyj.ui.basic.LocalAppNavigationControls
import com.zxhhyj.ui.theme.AppWindowSize
import com.zxhhyj.ui.theme.LocalAppWindowSize
import com.zxhhyj.ui.theme.StarTheme

@Composable
internal fun MainScreen() {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val windowSize = remember(maxWidth, maxHeight) {
            AppWindowSize(width = maxWidth, height = maxHeight)
        }
        CompositionLocalProvider(LocalAppWindowSize provides windowSize) {
            MainScreenContent()
        }
    }
}

@Composable
private fun MainScreenContent() {

    val windowSize = LocalAppWindowSize.current
    val navigationShell = rememberRetained(
        key = "main-navigation-shell",
        factory = {
            MainNavigationShell(
                selection = starInject(),
                backDispatcher = starInject(),
                pageNavigationBlocker = starInject(),
            )
        },
        onDisposed = { it.dispose() },
    )
    val navigator = navigationShell.navigator
    val primaryNavigation = navigationShell.primaryNavigation
    val navigationBlocker = navigationShell.pageNavigationBlocker
    val sheetPlayerMenuActions = remember { playerMenuActions(PlayerManager.equalizer != null) }

    val dialogs = navigationShell.dialogs
    val sheets = navigationShell.sheets

    val panelController = navigationShell.playback.panelController
    val playbackPageState = navigationShell.playback.pageState
    val backDispatcher = navigationShell.backDispatcher

    fun canNavigatePages(): Boolean = SettingsController.AgreePrivacyPolicy &&
        panelController.panelState == PanelState.COLLAPSED &&
        dialogs.isEmpty() &&
        sheets.isEmpty() && !navigationBlocker.blocked

    DisposableEffect(navigationShell, windowSize.isCompact) {
        val sheetRegistration = backDispatcher.register(BackPriority.Sheet) {
            when {
                sheets.isEmpty() -> false
                sheets.lastOrNull()?.route == SheetDestination.Start -> {
                    // 隐私政策未确认时，返回键仍然退出应用。 / Back still exits while the privacy policy is unconfirmed.
                    exitApplication()
                    true
                }
                else -> {
                    navigationShell.overlayActions.dismissSheet()
                    true
                }
            }
        }
        // 对话框窗口自行处理返回；这里消费事件，避免落到页面历史。 / Dialog windows handle their own back; consume here to keep page history frozen.
        val dialogRegistration = backDispatcher.register(BackPriority.Dialog) {
            dialogs.isNotEmpty()
        }
        val panelRegistration = backDispatcher.register(BackPriority.Panel) {
            if (panelController.panelState == PanelState.EXPANDED) {
                // 展开层先退自己的页签栈，再允许外壳收起。 / The expanded layer walks its tab stacks before the shell collapses.
                if (!navigationShell.playback.dispatchBack()) {
                    panelController.swipeTo(PanelState.COLLAPSED)
                }
                true
            } else {
                false
            }
        }
        val pageRegistration = backDispatcher.register(BackPriority.Page) {
            // 页面组件（例如媒体库的选择模式）先于页面历史消费返回。 / Page components such as the media library's selection mode consume back before page history.
            canNavigatePages() && navigationShell.dispatchPageBack(windowSize.isCompact)
        }
        onDispose {
            sheetRegistration.cancel()
            dialogRegistration.cancel()
            panelRegistration.cancel()
            pageRegistration.cancel()
        }
    }
    val chrome = navigationShell.observeNavigationChrome(windowSize.isCompact, SettingsController.AgreePrivacyPolicy)
    PlatformBackHandler(enabled = chrome.hasBackTarget) { backDispatcher.dispatch() }
    DisposableEffect(navigationShell, panelController) {
        // 页面切换时同步收起，避免晚到的页面 effect 误关随后才打开的播放层。
        // Collapse synchronously on page changes so a delayed page effect cannot close a player opened afterwards.
        val onPageChanged = {
            panelController.swipeTo(PanelState.COLLAPSED)
            navigationShell.selection.clear()
        }
        navigationShell.addPageChangedListener(onPageChanged)
        onDispose { navigationShell.removePageChangedListener(onPageChanged) }
    }

    // 原实现是 with(Activity) { enableEdgeToEdge(SystemBarStyle.light/dark) }；
    // 条件保持一致：面板未展开且非深色模式 → 浅色（深色图标）。
    PlatformEdgeToEdge(
        light = panelController.panelState != PanelState.EXPANDED && !isSystemInDarkMode
    )

    // 对话框与底部 sheet 宿主都是普通 Composable，所以整页放进同一个根 Box，按 z 序排列：
    // Dialog and sheet hosts are plain composables, so the whole page lives in one root Box ordered by z:
    // SlidingPanel（页面）→ DialogSlotHost（对话框）→ SheetHost（底部 sheet，最上层）。
    // SlidingPanel (pages) → DialogSlotHost (dialogs) → SheetHost (bottom sheet, topmost).
    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalOverlayActions provides navigationShell.overlayActions,
            LocalSelectionManager provides navigationShell.selection,
            LocalMediaCatalog provides MediaLibraryController.currentCatalog,
            LocalDownloadStates provides MediaDownloadController.states.collectAsState().value,
            LocalSongActions provides remember(navigationShell) {
                object : SongActions {
                    private val actions get() = navigationShell.overlayActions
                    override fun showSongMenu(song: com.zxhhyj.sae.domain.model.song.SongBean) = actions.showSongMenu(song)
                    override fun showSongPanel(song: com.zxhhyj.sae.domain.model.song.SongBean) = actions.showSongPanel(song)
                    override fun showSongParameters(song: com.zxhhyj.sae.domain.model.song.SongBean) = actions.showSongParameters(song)
                    override fun showAddToPlayList(song: com.zxhhyj.sae.domain.model.song.SongBean) = actions.showAddToPlayList(song)
                    override fun showPlaylistMenu(playList: com.zxhhyj.music.domain.model.playlist.PlayListBean) = actions.showPlaylistMenu(playList)
                }
            },
        ) {
        SlidingPanel(
            modifier = Modifier
                .fillMaxSize()
                .background(StarTheme.colors.background),
            panelHeight = 0.dp,
            panelController = panelController,
            panelAnimationSpec = if (SettingsController.EnableLinkUI) tween(0) else PanelAnimation,
            gesturesEnabled = true,
            content = {
                val currentSong by PlayerManager.currentSong.collectAsState()
                val visibilityMediaController = showMiniPlayer(hasCurrentSong = currentSong != null)
                val canGoForward = chrome.canNavigatePages && chrome.history.canGoForward
                PlatformNavigationInput(
                    // 平台返回/历史手势统一先走 backDispatcher：Sheet → Dialog → Panel → Page。
                    // Platform back/history gestures all enter backDispatcher first: Sheet → Dialog → Panel → Page.
                    enabled = chrome.hasBackTarget || canGoForward,
                    backBlocked = chrome.backBlocked,
                    entryIds = chrome.history.entryIds,
                    currentEntryId = chrome.history.currentEntryId,
                    canGoBack = chrome.hasBackTarget,
                    canGoForward = canGoForward,
                    onBack = { backDispatcher.dispatch() },
                    onForward = { if (canNavigatePages()) navigator.historyForward() },
                    onHistoryEntry = { if (canNavigatePages()) navigator.goToHistory(it) },
                )
                // 返回键按“每个条目所在栈的深度”提供（见 MainPageContent），
                // 这里只区分窄屏/宽屏，转场中的退出页才不会丢失自己的返回键。
                // The back button is gated per entry by MainPageContent; only the layout mode is decided here so
                // an exiting page keeps its own back button during the transition.
                val backHandler: (() -> Unit)? = if (windowSize.isCompact) {
                    { backDispatcher.dispatch() }
                } else {
                    null
                }
                val navigationControls: (@Composable () -> Unit)? = if (!windowSize.isCompact) {
                    {
                        NavigationControls(
                            canGoBack = chrome.canNavigatePages && chrome.history.canGoBack,
                            canGoForward = canGoForward,
                            onBack = { if (canNavigatePages()) navigator.historyBack() },
                            onForward = { if (canNavigatePages()) navigator.historyForward() },
                        )
                    }
                } else null
                CompositionLocalProvider(
                    LocalAppBackHandler provides backHandler,
                    LocalAppNavigationControls provides navigationControls,
                    LocalPageNavigationBlocker provides navigationBlocker,
                ) {
                    MainAppScaffold(
                        windowSize = windowSize,
                        navigator = navigator,
                        currentScreen = chrome.currentScreen,
                        currentHome = chrome.currentHome,
                        entries = primaryNavigation,
                        playerVisible = visibilityMediaController,
                        canPop = chrome.canPop,
                        onCreatePlaylist = navigationShell.overlayActions::showCreatePlayList,
                        bottomBar = {
                            MainPlayerBar(
                                visible = visibilityMediaController,
                                windowSize = windowSize,
                                panelController = panelController,
                                currentSong = currentSong,
                            )
                        },
                    ) {
                        MainPageContent(navigationShell)
                    }
                }
            },
        ) {
            PlayScreen(
                panelController = panelController,
                onOpenLibrary = {
                    panelController.swipeTo(PanelState.COLLAPSED)
                    navigator.showHome(HomeNavigationDestination.MediaLib)
                },
                state = playbackPageState,
            )
        }

        MainDialogHost(dialogs, navigator)

        MainSheetHost(sheets, navigator, sheetPlayerMenuActions)
        }
    }

    LaunchedEffect(Unit) {
        if (!SettingsController.AgreePrivacyPolicy) {
            navigationShell.overlayActions.showStart()
        }
    }

}
