package com.zxhhyj.music.ui.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.zxhhyj.sae.domain.model.playback.PlayMode
import kotlin.math.roundToInt

internal const val SHORT_SEEK_STEP_MS = 5_000
internal const val LONG_SEEK_STEP_MS = 10_000
internal const val VOLUME_STEP = 0.05f

/** 全局键盘快捷键动作集合（平台无关，便于单测）。 / Platform-neutral global keyboard shortcut actions. */
internal enum class AppShortcutAction {
    TogglePlayPause,
    Play,
    Pause,
    NextTrack,
    PreviousTrack,
    SeekBackwardShort,
    SeekForwardShort,
    SeekBackwardLong,
    SeekForwardLong,
    CyclePlayMode,
    ToggleQueuePanel,
    VolumeUp,
    VolumeDown,
    ToggleMute,
    OpenSearch,
    NavigateLibrary,
    NavigateSearch,
    NavigatePlaylists,
    NavigateSettings,
    NavigateBack,
    NavigateForward,
    Escape,
    ToggleShortcutsHelp,
}

/** 快捷键解析所需的最小按键快照。 / Minimal key-stroke snapshot used for shortcut resolution. */
internal data class ShortcutKeyStroke(
    val key: Key,
    val ctrlOrMeta: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val isKeyDown: Boolean = true,
) {
    companion object {
        fun from(event: KeyEvent): ShortcutKeyStroke = ShortcutKeyStroke(
            key = event.key,
            ctrlOrMeta = event.isCtrlPressed || event.isMetaPressed,
            alt = event.isAltPressed,
            shift = event.isShiftPressed,
            isKeyDown = event.type == KeyEventType.KeyDown,
        )
    }
}

/** 决定快捷键是否可用的界面与播放上下文。 / UI and playback state gating whether a shortcut may fire. */
internal data class ShortcutContext(
    val privacyAgreed: Boolean = true,
    val textInputActive: Boolean = false,
    val hasSheet: Boolean = false,
    val isShortcutsSheetOpen: Boolean = false,
    val isStartSheetOpen: Boolean = false,
    val hasDialog: Boolean = false,
    val navigationBlocked: Boolean = false,
    val panelExpanded: Boolean = false,
    val hasCurrentSong: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
    val durationMs: Int = 0,
    val canControlVolume: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
) {
    val canNavigatePages: Boolean
        get() = privacyAgreed && !panelExpanded && !hasDialog && !hasSheet && !navigationBlocked

    val canControlPlayback: Boolean
        get() = privacyAgreed && !hasDialog && !hasSheet && !navigationBlocked
}

/**
 * 将按键解析为全局快捷键动作；不匹配或被当前状态屏蔽时返回 null。
 * Resolves a key stroke into a global shortcut action, or null when unmatched or gated.
 */
internal fun resolveAppShortcut(
    stroke: ShortcutKeyStroke,
    context: ShortcutContext,
): AppShortcutAction? {
    if (!stroke.isKeyDown) return null

    // 硬件媒体键始终响应（不受输入框聚焦与播放面板状态影响，隐私同意前屏蔽）。
    if (context.privacyAgreed) {
        when (stroke.key) {
            Key.MediaPlayPause -> return if (context.hasCurrentSong) AppShortcutAction.TogglePlayPause else null
            Key.MediaPlay -> return if (context.hasCurrentSong) AppShortcutAction.Play else null
            Key.MediaPause, Key.MediaStop -> return if (context.hasCurrentSong) AppShortcutAction.Pause else null
            Key.MediaNext -> return if (context.canSkipNext) AppShortcutAction.NextTrack else null
            Key.MediaPrevious -> return if (context.canSkipPrevious) AppShortcutAction.PreviousTrack else null
        }
    }

    // 隐私政策未确认时，只屏蔽所有快捷键（避免 Esc 误退出或跳过确认）。
    if (!context.privacyAgreed || context.isStartSheetOpen) return null

    val noMod = !stroke.ctrlOrMeta && !stroke.alt && !stroke.shift
    val primaryOnly = stroke.ctrlOrMeta && !stroke.alt && !stroke.shift
    val altOnly = stroke.alt && !stroke.ctrlOrMeta && !stroke.shift

    // Escape：优先关浮层、收面板、清输入框焦点或返回上一页。
    if (stroke.key == Key.Escape && noMod) {
        return AppShortcutAction.Escape
    }

    // 快捷键帮助面板：F1、Ctrl/Cmd + /、或在非输入态下按 ?（Shift + /）。
    val isHelpChord = (stroke.key == Key.F1 && noMod) ||
        (stroke.key == Key.Slash && primaryOnly) ||
        (stroke.key == Key.Slash && stroke.shift && !stroke.ctrlOrMeta && !stroke.alt && !context.textInputActive)
    if (isHelpChord && !context.hasDialog && (!context.hasSheet || context.isShortcutsSheetOpen)) {
        return AppShortcutAction.ToggleShortcutsHelp
    }

    // 其余导航快捷键不允许穿透对话框、底部面板或局部模态窗。
    if (context.hasDialog || context.hasSheet || context.navigationBlocked) return null

    // 搜索快捷键：Ctrl/Cmd + K 或 Ctrl/Cmd + F（输入态也可用，已展开播放层时收起）。
    if (primaryOnly && (stroke.key == Key.K || stroke.key == Key.F)) {
        return AppShortcutAction.OpenSearch
    }

    // 导航快捷键：Ctrl/Cmd + 1..4、Ctrl/Cmd + ,、Alt + ←/→。
    if (context.canNavigatePages) {
        if (primaryOnly) {
            when (stroke.key) {
                Key.One -> return AppShortcutAction.NavigateLibrary
                Key.Two -> return AppShortcutAction.NavigateSearch
                Key.Three -> return AppShortcutAction.NavigatePlaylists
                Key.Four, Key.Comma -> return AppShortcutAction.NavigateSettings
            }
        }
        if (altOnly) {
            when (stroke.key) {
                Key.DirectionLeft -> return if (context.canGoBack) AppShortcutAction.NavigateBack else null
                Key.DirectionRight -> return if (context.canGoForward) AppShortcutAction.NavigateForward else null
            }
        }
    }

    // 以下单键及文本编辑冲突组合键，在输入框聚焦时一律放行给输入法/文本框。
    if (context.textInputActive) return null

    if (noMod && stroke.key == Key.Slash) {
        return AppShortcutAction.OpenSearch
    }

    if (!context.canControlPlayback) return null

    if (primaryOnly) {
        return when (stroke.key) {
            Key.DirectionLeft -> if (context.canSkipPrevious) AppShortcutAction.PreviousTrack else null
            Key.DirectionRight -> if (context.canSkipNext) AppShortcutAction.NextTrack else null
            else -> null
        }
    }

    if (!noMod) return null

    return when (stroke.key) {
        Key.Spacebar -> if (context.hasCurrentSong) AppShortcutAction.TogglePlayPause else null
        Key.DirectionLeft -> if (context.hasCurrentSong && context.durationMs > 0) AppShortcutAction.SeekBackwardShort else null
        Key.DirectionRight -> if (context.hasCurrentSong && context.durationMs > 0) AppShortcutAction.SeekForwardShort else null
        Key.J -> if (context.hasCurrentSong && context.durationMs > 0) AppShortcutAction.SeekBackwardLong else null
        Key.L -> if (context.hasCurrentSong && context.durationMs > 0) AppShortcutAction.SeekForwardLong else null
        Key.LeftBracket -> if (context.canSkipPrevious) AppShortcutAction.PreviousTrack else null
        Key.RightBracket -> if (context.canSkipNext) AppShortcutAction.NextTrack else null
        Key.R -> if (context.hasCurrentSong) AppShortcutAction.CyclePlayMode else null
        Key.Q -> if (context.hasCurrentSong) AppShortcutAction.ToggleQueuePanel else null
        Key.DirectionUp -> if (context.canControlVolume) AppShortcutAction.VolumeUp else null
        Key.DirectionDown -> if (context.canControlVolume) AppShortcutAction.VolumeDown else null
        Key.M -> if (context.canControlVolume) AppShortcutAction.ToggleMute else null
        else -> null
    }
}

/** 计算快进/快退后的目标位置（毫秒），并钳制在 0..durationMs。 */
internal fun seekTargetMs(currentMs: Int, deltaMs: Int, durationMs: Int): Int {
    if (durationMs <= 0) return 0
    return (currentMs.toLong() + deltaMs.toLong()).coerceIn(0L, durationMs.toLong()).toInt()
}

/** 按 列表循环 → 随机 → 单曲循环 顺序切换播放模式。 */
internal fun nextPlayMode(current: PlayMode): PlayMode = when (current) {
    PlayMode.LIST_LOOP -> PlayMode.RANDOM
    PlayMode.RANDOM -> PlayMode.SINGLE_LOOP
    PlayMode.SINGLE_LOOP -> PlayMode.LIST_LOOP
}

/** 步进音量并钳制在 0.0..1.0（保留 5% 精度）。 */
internal fun steppedVolume(current: Float, delta: Float): Float {
    val raw = (current + delta).coerceIn(0f, 1f)
    return ((raw * 20f).roundToInt() / 20f).coerceIn(0f, 1f)
}
