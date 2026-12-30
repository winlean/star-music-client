package com.zxhhyj.music.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding

@Composable
fun <T> MusicGridPage(
    title: String,
    state: UiState<List<T>>,
    onRetry: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    empty: @Composable () -> Unit,
    key: (T) -> Any,
    card: @Composable (T) -> Unit,
) {
    LibraryPage(title, state, onRetry, actions) { items, insets ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(insets)) { empty() }
        } else {
            val direction = LocalLayoutDirection.current
            val margin = adaptiveContentHorizontalPadding
            MusicItemGrid(
                items, key,
                PaddingValues(
                    start = insets.calculateStartPadding(direction) + margin,
                    top = insets.calculateTopPadding(),
                    end = insets.calculateEndPadding(direction) + margin,
                    bottom = insets.calculateBottomPadding(),
                ),
                card,
            )
        }
    }
}

/** Search owns its own header and supplies the padding below the search field. */
@Composable
fun <T> MusicItemGrid(
    entries: List<T>,
    key: (T) -> Any,
    padding: PaddingValues,
    card: @Composable (T) -> Unit,
) {
    MusicAdaptiveGrid(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
        items(items = entries, key = key) { card(it) }
    }
}
