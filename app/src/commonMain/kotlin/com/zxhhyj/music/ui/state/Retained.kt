package com.zxhhyj.music.ui.state

import androidx.compose.runtime.Composable

/**
 * 跨配置变更保留对象：Android 用 ViewModel 存活于旋转/窗口重建；其它平台退化为组合内 remember。
 * Retain an object across configuration changes: Android keeps it in a ViewModel through rotation and window
 * recreation; other platforms fall back to composition-scoped remember.
 *
 * [onDisposed] 只在真正释放时调用，不会因 Android 配置变更触发。
 * [onDisposed] runs only on real release, never on an Android configuration change.
 */
@Composable
expect fun <T : Any> rememberRetained(
    key: String,
    factory: () -> T,
    onDisposed: (T) -> Unit = {},
): T
