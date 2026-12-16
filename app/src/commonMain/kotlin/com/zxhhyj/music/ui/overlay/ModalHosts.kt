package com.zxhhyj.music.ui.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

@Composable
internal fun <T> DialogSlotHost(
    state: List<OverlayEntry<T>>,
    content: @Composable (OverlayEntry<T>) -> Unit,
) {
    val entry = state.lastOrNull() ?: return
    val stateHolder = rememberSaveableStateHolder()
    stateHolder.SaveableStateProvider(entry.id) { content(entry) }
}
