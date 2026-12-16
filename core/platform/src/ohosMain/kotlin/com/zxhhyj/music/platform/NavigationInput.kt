package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable

/** 不抢占 HarmonyOS 系统返回与播放器返回；公共历史按钮仍可工作。 / Leaves HarmonyOS/player back untouched; shared history buttons remain usable. */
@Composable
actual fun PlatformNavigationInput(
    enabled: Boolean,
    backBlocked: Boolean,
    entryIds: List<Long>,
    currentEntryId: Long,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Boolean,
    onForward: () -> Unit,
    onHistoryEntry: (Long) -> Unit,
) = Unit
