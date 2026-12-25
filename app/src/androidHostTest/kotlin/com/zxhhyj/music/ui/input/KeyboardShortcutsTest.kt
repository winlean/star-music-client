package com.zxhhyj.music.ui.input

import androidx.compose.ui.input.key.Key
import com.zxhhyj.sae.domain.model.playback.PlayMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyboardShortcutsTest {

    private fun playingContext(
        textInputActive: Boolean = false,
        panelExpanded: Boolean = false,
        hasDialog: Boolean = false,
        hasSheet: Boolean = false,
        isShortcutsSheetOpen: Boolean = false,
        isStartSheetOpen: Boolean = false,
        navigationBlocked: Boolean = false,
        privacyAgreed: Boolean = true,
    ) = ShortcutContext(
        privacyAgreed = privacyAgreed,
        textInputActive = textInputActive,
        hasSheet = hasSheet,
        isShortcutsSheetOpen = isShortcutsSheetOpen,
        isStartSheetOpen = isStartSheetOpen,
        hasDialog = hasDialog,
        navigationBlocked = navigationBlocked,
        panelExpanded = panelExpanded,
        hasCurrentSong = true,
        canSkipPrevious = true,
        canSkipNext = true,
        durationMs = 180_000,
        canControlVolume = true,
        canGoBack = true,
        canGoForward = true,
    )

    @Test
    fun keyUpEventsAreIgnored() {
        val ctx = playingContext()
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar, isKeyDown = false), ctx))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.MediaPlayPause, isKeyDown = false), ctx))
    }

    @Test
    fun playbackShortcutsResolveWhenPlayingAndNotTyping() {
        val ctx = playingContext()
        assertEquals(AppShortcutAction.TogglePlayPause, resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar), ctx))
        assertEquals(AppShortcutAction.SeekBackwardShort, resolveAppShortcut(ShortcutKeyStroke(Key.DirectionLeft), ctx))
        assertEquals(AppShortcutAction.SeekForwardShort, resolveAppShortcut(ShortcutKeyStroke(Key.DirectionRight), ctx))
        assertEquals(AppShortcutAction.SeekBackwardLong, resolveAppShortcut(ShortcutKeyStroke(Key.J), ctx))
        assertEquals(AppShortcutAction.SeekForwardLong, resolveAppShortcut(ShortcutKeyStroke(Key.L), ctx))
        assertEquals(AppShortcutAction.PreviousTrack, resolveAppShortcut(ShortcutKeyStroke(Key.LeftBracket), ctx))
        assertEquals(AppShortcutAction.NextTrack, resolveAppShortcut(ShortcutKeyStroke(Key.RightBracket), ctx))
        assertEquals(
            AppShortcutAction.PreviousTrack,
            resolveAppShortcut(ShortcutKeyStroke(Key.DirectionLeft, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NextTrack,
            resolveAppShortcut(ShortcutKeyStroke(Key.DirectionRight, ctrlOrMeta = true), ctx),
        )
        assertEquals(AppShortcutAction.CyclePlayMode, resolveAppShortcut(ShortcutKeyStroke(Key.R), ctx))
        assertEquals(AppShortcutAction.ToggleQueuePanel, resolveAppShortcut(ShortcutKeyStroke(Key.Q), ctx))
        assertEquals(AppShortcutAction.VolumeUp, resolveAppShortcut(ShortcutKeyStroke(Key.DirectionUp), ctx))
        assertEquals(AppShortcutAction.VolumeDown, resolveAppShortcut(ShortcutKeyStroke(Key.DirectionDown), ctx))
        assertEquals(AppShortcutAction.ToggleMute, resolveAppShortcut(ShortcutKeyStroke(Key.M), ctx))
        assertEquals(AppShortcutAction.OpenSearch, resolveAppShortcut(ShortcutKeyStroke(Key.Slash), ctx))
        assertEquals(
            AppShortcutAction.ToggleShortcutsHelp,
            resolveAppShortcut(ShortcutKeyStroke(Key.Slash, shift = true), ctx),
        )
    }

    @Test
    fun navigationAndHelpShortcutsResolveCorrectly() {
        val ctx = playingContext()
        assertEquals(
            AppShortcutAction.OpenSearch,
            resolveAppShortcut(ShortcutKeyStroke(Key.K, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.OpenSearch,
            resolveAppShortcut(ShortcutKeyStroke(Key.F, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NavigateLibrary,
            resolveAppShortcut(ShortcutKeyStroke(Key.One, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NavigateSearch,
            resolveAppShortcut(ShortcutKeyStroke(Key.Two, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NavigatePlaylists,
            resolveAppShortcut(ShortcutKeyStroke(Key.Three, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NavigateSettings,
            resolveAppShortcut(ShortcutKeyStroke(Key.Four, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NavigateSettings,
            resolveAppShortcut(ShortcutKeyStroke(Key.Comma, ctrlOrMeta = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NavigateBack,
            resolveAppShortcut(ShortcutKeyStroke(Key.DirectionLeft, alt = true), ctx),
        )
        assertEquals(
            AppShortcutAction.NavigateForward,
            resolveAppShortcut(ShortcutKeyStroke(Key.DirectionRight, alt = true), ctx),
        )
        assertEquals(AppShortcutAction.Escape, resolveAppShortcut(ShortcutKeyStroke(Key.Escape), ctx))
        assertEquals(AppShortcutAction.ToggleShortcutsHelp, resolveAppShortcut(ShortcutKeyStroke(Key.F1), ctx))
        assertEquals(
            AppShortcutAction.ToggleShortcutsHelp,
            resolveAppShortcut(ShortcutKeyStroke(Key.Slash, ctrlOrMeta = true), ctx),
        )
    }

    @Test
    fun textInputBlocksSingleKeysAndCtrlArrowsButAllowsGlobalChordsAndMediaKeys() {
        val typing = playingContext(textInputActive = true)
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.J), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.L), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.R), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Q), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.M), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.DirectionUp), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.DirectionDown), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Slash), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Slash, shift = true), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.DirectionLeft), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.DirectionLeft, ctrlOrMeta = true), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.DirectionRight, ctrlOrMeta = true), typing))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.LeftBracket), typing))

        assertEquals(AppShortcutAction.TogglePlayPause, resolveAppShortcut(ShortcutKeyStroke(Key.MediaPlayPause), typing))
        assertEquals(AppShortcutAction.NextTrack, resolveAppShortcut(ShortcutKeyStroke(Key.MediaNext), typing))
        assertEquals(AppShortcutAction.PreviousTrack, resolveAppShortcut(ShortcutKeyStroke(Key.MediaPrevious), typing))
        assertEquals(
            AppShortcutAction.OpenSearch,
            resolveAppShortcut(ShortcutKeyStroke(Key.K, ctrlOrMeta = true), typing),
        )
        assertEquals(AppShortcutAction.Escape, resolveAppShortcut(ShortcutKeyStroke(Key.Escape), typing))
        assertEquals(AppShortcutAction.ToggleShortcutsHelp, resolveAppShortcut(ShortcutKeyStroke(Key.F1), typing))
    }

    @Test
    fun modalsAndPrivacyGatePreventNavigationPenetration() {
        val unagreed = playingContext(privacyAgreed = false)
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar), unagreed))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Escape), unagreed))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.MediaPlayPause), unagreed))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.One, ctrlOrMeta = true), unagreed))

        val startSheet = playingContext(hasSheet = true, isStartSheetOpen = true)
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Escape), startSheet))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.F1), startSheet))

        val dialog = playingContext(hasDialog = true)
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar), dialog))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.One, ctrlOrMeta = true), dialog))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.F1), dialog))
        assertEquals(AppShortcutAction.Escape, resolveAppShortcut(ShortcutKeyStroke(Key.Escape), dialog))
        assertEquals(AppShortcutAction.TogglePlayPause, resolveAppShortcut(ShortcutKeyStroke(Key.MediaPlayPause), dialog))

        val blocked = playingContext(navigationBlocked = true)
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.One, ctrlOrMeta = true), blocked))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar), blocked))
        assertEquals(AppShortcutAction.Escape, resolveAppShortcut(ShortcutKeyStroke(Key.Escape), blocked))

        val helpOpen = playingContext(hasSheet = true, isShortcutsSheetOpen = true)
        assertEquals(AppShortcutAction.ToggleShortcutsHelp, resolveAppShortcut(ShortcutKeyStroke(Key.F1), helpOpen))
        assertEquals(AppShortcutAction.Escape, resolveAppShortcut(ShortcutKeyStroke(Key.Escape), helpOpen))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar), helpOpen))
    }

    @Test
    fun expandedPanelKeepsPlaybackAndSearchOpenWhileBlockingTabNavigation() {
        val expanded = playingContext(panelExpanded = true)
        assertEquals(AppShortcutAction.TogglePlayPause, resolveAppShortcut(ShortcutKeyStroke(Key.Spacebar), expanded))
        assertEquals(AppShortcutAction.ToggleQueuePanel, resolveAppShortcut(ShortcutKeyStroke(Key.Q), expanded))
        assertEquals(AppShortcutAction.OpenSearch, resolveAppShortcut(ShortcutKeyStroke(Key.K, ctrlOrMeta = true), expanded))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.One, ctrlOrMeta = true), expanded))
        assertNull(resolveAppShortcut(ShortcutKeyStroke(Key.DirectionLeft, alt = true), expanded))
    }

    @Test
    fun seekClampAndPlayModeCycleWorkAsExpected() {
        assertEquals(0, seekTargetMs(2_000, -5_000, 60_000))
        assertEquals(60_000, seekTargetMs(58_000, 5_000, 60_000))
        assertEquals(20_000, seekTargetMs(10_000, 10_000, 60_000))
        assertEquals(0, seekTargetMs(10_000, 5_000, 0))

        assertEquals(PlayMode.RANDOM, nextPlayMode(PlayMode.LIST_LOOP))
        assertEquals(PlayMode.SINGLE_LOOP, nextPlayMode(PlayMode.RANDOM))
        assertEquals(PlayMode.LIST_LOOP, nextPlayMode(PlayMode.SINGLE_LOOP))

        assertEquals(0.90f, steppedVolume(0.85f, VOLUME_STEP), 0.0001f)
        assertEquals(1.0f, steppedVolume(0.98f, VOLUME_STEP), 0.0001f)
        assertEquals(0.0f, steppedVolume(0.02f, -VOLUME_STEP), 0.0001f)
    }
}
