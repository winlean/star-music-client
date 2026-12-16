package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable

/**
 * 接入平台历史输入；调用方持续组合此函数，只通过 enabled 屏蔽模态界面下的导航。
 * Connects platform history input; keep this composed and gate modal navigation with enabled.
 *
 * entryIds 是当前会话按顺序排列的稳定 ID，不保存到下一次启动；原生返回仍由原有处理器负责。
 * entryIds are ordered, stable IDs for this session only; existing handlers retain system back.
 */
@Composable
expect fun PlatformNavigationInput(
    enabled: Boolean,
    backBlocked: Boolean,
    entryIds: List<Long>,
    currentEntryId: Long,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Boolean,
    onForward: () -> Unit,
    onHistoryEntry: (Long) -> Unit,
)
