package com.zxhhyj.music.ui.screen.main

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.di.starInject
import com.zxhhyj.music.platform.PlatformBackHandler
import com.zxhhyj.music.platform.PlatformEdgeToEdge
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.platform.PlatformNavigationInput
import com.zxhhyj.music.platform.exitApplication
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.list_loop
import com.zxhhyj.music.resources.muted
import com.zxhhyj.music.resources.random
import com.zxhhyj.music.resources.single_loop
import com.zxhhyj.music.resources.volume_toast
import com.zxhhyj.sae.domain.model.playback.PlayMode
import com.zxhhyj.music.ui.component.MusicToast
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.ui.basic.SlidingPanel
import com.zxhhyj.music.ui.feature.playerMenuActions
import com.zxhhyj.music.ui.input.AppShortcutAction
import com.zxhhyj.music.ui.input.LONG_SEEK_STEP_MS
import com.zxhhyj.music.ui.input.SHORT_SEEK_STEP_MS
import com.zxhhyj.music.ui.input.ShortcutContext
import com.zxhhyj.music.ui.input.ShortcutKeyStroke
import com.zxhhyj.music.ui.input.VOLUME_STEP
import com.zxhhyj.music.ui.input.nextPlayMode
import com.zxhhyj.music.ui.input.resolveAppShortcut
import com.zxhhyj.music.ui.input.seekTargetMs
import com.zxhhyj.music.ui.input.steppedVolume
import kotlin.math.roundToInt
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.LocalPageNavigationBlocker
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.navigation.SearchScreenTabs
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.ui.feature.rememberDeviceDownloads
import com.zxhhyj.music.ui.component.LocalPageSheetState
import com.zxhhyj.music.ui.component.PageSheetHost
import com.zxhhyj.music.ui.item.LocalDeviceDownloads
import com.zxhhyj.music.ui.item.LocalMediaCatalog
import com.zxhhyj.music.ui.item.LocalSongActions
import com.zxhhyj.music.ui.item.SongActions
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.selection.LocalSelectionManager
import com.zxhhyj.music.ui.screen.play.PlayScreen
import com.zxhhyj.music.ui.screen.play.PlaybackTab
import com.zxhhyj.music.ui.screen.play.usesWidePlayback
import com.zxhhyj.music.ui.state.rememberRetained
import com.zxhhyj.music.ui.theme.PanelAnimation
import com.zxhhyj.music.ui.theme.isSystemInDarkMode
import com.zxhhyj.ui.basic.LocalAppBackHandler
import com.zxhhyj.ui.basic.LocalAppNavigationControls
import com.zxhhyj.ui.theme.LocalAppWindowSize
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.calculateWindowSizeClass
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun MainScreen() {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalAppWindowSize provides mainWindowSize()) {
            MainScreenContent()
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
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
    val audioPathAvailable = PlayerManager.capabilities.purePlayback
    val pure = audioPathAvailable && SettingsController.PurePlayback
    val sheetPlayerMenuActions = remember(pure, audioPathAvailable) {
        playerMenuActions(PlayerManager.equalizer != null && !pure, audioPathAvailable)
    }

    val dialogs = navigationShell.dialogs
    val sheets = navigationShell.sheets
    val pageSheets = navigationShell.pageSheets

    val panelController = navigationShell.playback.panelController
    val playbackPageState = navigationShell.playback.pageState
    val backDispatcher = navigationShell.backDispatcher

    fun canNavigatePages(): Boolean = SettingsController.AgreePrivacyPolicy && !navigationShell.pageBackBlocked

    val chrome = navigationShell.observeNavigationChrome(windowSize.isCompact, SettingsController.AgreePrivacyPolicy)
    val widePlayback = calculateWindowSizeClass().usesWidePlayback
    fun dispatchBack() = navigationShell.dispatchBack(
        compact = windowSize.isCompact,
        widePlayback = widePlayback,
        hasSong = PlayerManager.currentSong.value != null,
        privacyAgreed = SettingsController.AgreePrivacyPolicy,
        onPrivacyExit = ::exitApplication,
    )
    val onBack: () -> Unit = { dispatchBack() }
    val predictivePageBack = PlatformInfo.platformName == "android" && windowSize.isCompact &&
        chrome.canPop && chrome.canNavigatePages
    PlatformBackHandler(enabled = chrome.hasBackTarget && !predictivePageBack, onBack = onBack)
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

    val lightTheme = !isSystemInDarkMode
    val playerOpen = panelController.panelState == PanelState.EXPANDED
    PlatformEdgeToEdge(
        light = lightTheme && !playerOpen,
        navigationLight = lightTheme && !playerOpen,
    )

    val singleLoopText = stringResource(Res.string.single_loop)
    val listLoopText = stringResource(Res.string.list_loop)
    val randomText = stringResource(Res.string.random)
    val mutedText = stringResource(Res.string.muted)
    val shortcutScope = rememberCoroutineScope()
    var volumeToastJob by remember { mutableStateOf<Job?>(null) }
    val rootFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var activeTextInputs by remember { mutableIntStateOf(0) }
    var wasBlocked by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { rootFocusRequester.requestFocus() }
    }
    LaunchedEffect(dialogs.size, sheets.size, pageSheets.visible, activeTextInputs) {
        val blocked = dialogs.isNotEmpty() || sheets.isNotEmpty() || pageSheets.visible || activeTextInputs > 0
        if (wasBlocked && !blocked) {
            runCatching { rootFocusRequester.requestFocus() }
        }
        wasBlocked = blocked
    }

    fun postVolumeToast(messageProvider: suspend () -> String) {
        volumeToastJob?.cancel()
        volumeToastJob = shortcutScope.launch {
            MusicToast.volume(messageProvider())
        }
    }

    fun handleShortcut(action: AppShortcutAction): Boolean = when (action) {
        AppShortcutAction.TogglePlayPause -> {
            if (PlayerManager.pause.value) PlayerManager.start() else PlayerManager.pause()
            true
        }
        AppShortcutAction.Play -> {
            PlayerManager.start()
            true
        }
        AppShortcutAction.Pause -> {
            PlayerManager.pause()
            true
        }
        AppShortcutAction.NextTrack -> {
            PlayerManager.skipToNext()
            true
        }
        AppShortcutAction.PreviousTrack -> {
            PlayerManager.skipToPrevious()
            true
        }
        AppShortcutAction.SeekBackwardShort -> {
            PlayerManager.seekTo(seekTargetMs(PlayerManager.progress.value, -SHORT_SEEK_STEP_MS, PlayerManager.duration.value))
            true
        }
        AppShortcutAction.SeekForwardShort -> {
            PlayerManager.seekTo(seekTargetMs(PlayerManager.progress.value, SHORT_SEEK_STEP_MS, PlayerManager.duration.value))
            true
        }
        AppShortcutAction.SeekBackwardLong -> {
            PlayerManager.seekTo(seekTargetMs(PlayerManager.progress.value, -LONG_SEEK_STEP_MS, PlayerManager.duration.value))
            true
        }
        AppShortcutAction.SeekForwardLong -> {
            PlayerManager.seekTo(seekTargetMs(PlayerManager.progress.value, LONG_SEEK_STEP_MS, PlayerManager.duration.value))
            true
        }
        AppShortcutAction.CyclePlayMode -> {
            val next = nextPlayMode(PlayerManager.playMode.value)
            PlayerManager.setPlayMode(next)
            val label = when (next) {
                PlayMode.SINGLE_LOOP -> singleLoopText
                PlayMode.LIST_LOOP -> listLoopText
                PlayMode.RANDOM -> randomText
            }
            MusicToast.playMode(label, next)
            true
        }
        AppShortcutAction.ToggleQueuePanel -> {
            val queueVisible = panelController.panelState == PanelState.EXPANDED &&
                (if (widePlayback) playbackPageState.detailTab else playbackPageState.compactTab) == PlaybackTab.Queue
            if (queueVisible) {
                panelController.swipeTo(PanelState.COLLAPSED)
            } else {
                playbackPageState.select(PlaybackTab.Queue)
                panelController.swipeTo(PanelState.EXPANDED)
            }
            true
        }
        AppShortcutAction.VolumeUp -> {
            val next = steppedVolume(SettingsController.PlaybackVolume, VOLUME_STEP)
            SettingsController.PlaybackVolume = next
            SettingsController.PlaybackMuted = false
            val pct = (next * 100f).roundToInt()
            postVolumeToast { getString(Res.string.volume_toast, pct) }
            true
        }
        AppShortcutAction.VolumeDown -> {
            val next = steppedVolume(SettingsController.PlaybackVolume, -VOLUME_STEP)
            SettingsController.PlaybackVolume = next
            if (next <= 0f) {
                SettingsController.PlaybackMuted = true
                postVolumeToast { mutedText }
            } else {
                SettingsController.PlaybackMuted = false
                val pct = (next * 100f).roundToInt()
                postVolumeToast { getString(Res.string.volume_toast, pct) }
            }
            true
        }
        AppShortcutAction.ToggleMute -> {
            val nextMuted = !SettingsController.PlaybackMuted
            SettingsController.PlaybackMuted = nextMuted
            if (nextMuted) {
                postVolumeToast { mutedText }
            } else {
                val pct = (SettingsController.PlaybackVolume.coerceIn(0f, 1f) * 100f).roundToInt()
                postVolumeToast { getString(Res.string.volume_toast, pct) }
            }
            true
        }
        AppShortcutAction.OpenSearch -> {
            if (panelController.panelState == PanelState.EXPANDED) {
                panelController.swipeTo(PanelState.COLLAPSED)
            }
            navigator.showScreen(ScreenDestination.Search(SearchScreenTabs.Single))
            true
        }
        AppShortcutAction.NavigateLibrary -> {
            navigator.showHome(HomeNavigationDestination.MediaLib)
            true
        }
        AppShortcutAction.NavigateSearch -> {
            navigator.showScreen(ScreenDestination.Search(SearchScreenTabs.Single))
            true
        }
        AppShortcutAction.NavigatePlaylists -> {
            navigator.showScreen(ScreenDestination.PlayList)
            true
        }
        AppShortcutAction.NavigateSettings -> {
            navigator.showHome(HomeNavigationDestination.More)
            true
        }
        AppShortcutAction.NavigateBack -> {
            navigator.historyBack()
            true
        }
        AppShortcutAction.NavigateForward -> {
            navigator.historyForward()
            true
        }
        AppShortcutAction.Escape -> when {
            sheets.lastOrNull()?.route == SheetDestination.Start && dialogs.isEmpty() -> false
            activeTextInputs > 0 && canNavigatePages() -> {
                focusManager.clearFocus()
                true
            }
            else -> dispatchBack()
        }
        AppShortcutAction.ToggleShortcutsHelp -> {
            if (sheets.lastOrNull()?.route == SheetDestination.KeyboardShortcuts) {
                navigationShell.overlayActions.dismissSheet()
            } else {
                navigationShell.overlayActions.showSheet(SheetDestination.KeyboardShortcuts)
            }
            true
        }
    }

    InterceptPlatformTextInput(
        interceptor = { request, nextHandler ->
            activeTextInputs++
            try {
                nextHandler.startInputMethod(request)
            } finally {
                activeTextInputs--
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .focusTarget()
                .onKeyEvent { event ->
                    val topSheet = sheets.lastOrNull()?.route
                    val currentSong = PlayerManager.currentSong.value
                    val queueIndex = PlayerManager.index.value
                    val playlist = PlayerManager.playlist.value
                    val context = ShortcutContext(
                        privacyAgreed = SettingsController.AgreePrivacyPolicy,
                        textInputActive = activeTextInputs > 0,
                        hasSheet = sheets.isNotEmpty() || pageSheets.visible,
                        isShortcutsSheetOpen = topSheet == SheetDestination.KeyboardShortcuts,
                        isStartSheetOpen = topSheet == SheetDestination.Start,
                        hasDialog = dialogs.isNotEmpty(),
                        navigationBlocked = navigationBlocker.blocked,
                        panelExpanded = panelController.panelState == PanelState.EXPANDED,
                        hasCurrentSong = currentSong != null,
                        canSkipPrevious = currentSong != null && queueIndex > 0,
                        canSkipNext = currentSong != null && queueIndex < (playlist?.lastIndex ?: -1),
                        durationMs = PlayerManager.duration.value,
                        canControlVolume = PlayerManager.capabilities.volumeControl,
                        canGoBack = chrome.canNavigatePages && chrome.history.canGoBack,
                        canGoForward = chrome.canNavigatePages && chrome.history.canGoForward,
                    )
                    val action = resolveAppShortcut(ShortcutKeyStroke.from(event), context) ?: return@onKeyEvent false
                    handleShortcut(action)
                },
        ) {
        CompositionLocalProvider(
            com.zxhhyj.music.ui.navigation.LocalAppBackDispatcher provides backDispatcher,
            LocalPageSheetState provides pageSheets,
            LocalOverlayActions provides navigationShell.overlayActions,
            LocalPageNavigationBlocker provides navigationBlocker,
            LocalSelectionManager provides navigationShell.selection,
            LocalMediaCatalog provides MediaLibraryController.currentCatalog,
            LocalDeviceDownloads provides rememberDeviceDownloads(),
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
        // Web 弹窗与主界面共用语义树，弹窗打开时只暴露弹窗内的控件。
        val modal = PlatformInfo.platformName == "web" && dialogs.isNotEmpty()
        Box(if (modal) Modifier.clearAndSetSemantics { } else Modifier) {
        SlidingPanel(
            modifier = Modifier
                .fillMaxSize()
                .background(StarTheme.colors.background),
            panelHeight = 0.dp,
            panelController = panelController,
            panelAnimationSpec = PanelAnimation,
            gesturesEnabled = true,
            content = {
                val currentSong by PlayerManager.currentSong.collectAsState()
                val visibilityMediaController = showMiniPlayer(hasCurrentSong = currentSong != null)
                val canGoForward = chrome.canNavigatePages && chrome.history.canGoForward
                PlatformNavigationInput(
                    enabled = chrome.hasBackTarget || canGoForward,
                    backBlocked = chrome.backBlocked,
                    entryIds = chrome.history.entryIds,
                    currentEntryId = chrome.history.currentEntryId,
                    canGoBack = chrome.hasBackTarget,
                    canGoForward = canGoForward,
                    onBack = ::dispatchBack,
                    onForward = { if (canNavigatePages()) navigator.historyForward() },
                    onHistoryEntry = { if (canNavigatePages()) navigator.goToHistory(it) },
                )
                // 返回键按“每个条目所在栈的深度”提供（见 StarEntryProvider），
                // 这里只区分窄屏/宽屏，转场中的退出页才不会丢失自己的返回键。
                // The back button is gated per entry by StarEntryProvider; only the layout mode is decided here so
                // an exiting page keeps its own back button during the transition.
                val backHandler: (() -> Unit)? = if (windowSize.isCompact) {
                    onBack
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
                        MainPageContent(navigationShell, predictivePageBack, onBack)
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
                coveredBySheet = playerOpen && sheets.isNotEmpty(),
            )
        }

        PageSheetHost(pageSheets)
        MainSheetHost(sheets, navigator, sheetPlayerMenuActions, playerOpen)
        }
        MainDialogHost(dialogs, navigator)
        }
        }
    }

    LaunchedEffect(Unit) {
        if (!SettingsController.AgreePrivacyPolicy) {
            navigationShell.overlayActions.showStart()
        }
    }

}
