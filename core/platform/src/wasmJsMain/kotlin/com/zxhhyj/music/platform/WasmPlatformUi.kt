package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp

/**
 * 浏览器端的 UI 平台钩子。
 *
 * 大部分是空实现：没有系统返回键、没有屏幕常亮开关、没有权限模型。
 * 本地媒体相关的能力在 wasm 端整体不提供（见 WasmUnsupported.kt）。
 */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit

@Composable
actual fun KeepScreenOn(enable: Boolean) = Unit

@Composable
actual fun PlatformEdgeToEdge(light: Boolean) = Unit

@Composable
actual fun screenCornerRadius(): Dp = Dp(0f)

private object AlwaysGranted : PermissionState {
    override val granted: Boolean = true
    override fun request() = Unit
}

@Composable
actual fun rememberMediaPermissionState(): PermissionState = AlwaysGranted

@Composable
actual fun rememberNotificationPermissionState(): PermissionState = AlwaysGranted

@Composable
actual fun rememberAllFilesPermissionState(): PermissionState = AlwaysGranted

actual fun exitApplication() {
    // 浏览器不允许脚本关闭非脚本打开的窗口，这里只是尽力而为。
}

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
