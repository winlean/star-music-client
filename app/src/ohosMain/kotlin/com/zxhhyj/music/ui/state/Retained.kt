package com.zxhhyj.music.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember

/** 该平台没有 Android 式配置重建，保留对象随组合生命周期释放。 / This platform has no Android-style configuration recreation, so the object follows composition lifetime. */
@Composable
actual fun <T : Any> rememberRetained(
    key: String,
    factory: () -> T,
    onDisposed: (T) -> Unit,
): T {
    val value = remember(key) { factory() }
    DisposableEffect(value) {
        onDispose { onDisposed(value) }
    }
    return value
}
