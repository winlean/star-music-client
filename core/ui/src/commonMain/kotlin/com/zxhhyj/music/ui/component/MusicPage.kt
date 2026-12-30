package com.zxhhyj.music.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.Text

/** The title and back action stay mounted while the body loads or retries. */
@Composable
fun MusicPage(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                trailingActions = actions,
            )
        },
        content = content,
    )
}

@Composable
fun <T> LibraryPage(
    title: String,
    state: UiState<T>,
    onRetry: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (T, PaddingValues) -> Unit,
) {
    MusicPage(title, actions = { if (state is UiState.Content) actions() }) { insets ->
        if (state is UiState.Content) {
            content(state.data, insets)
        } else {
            Box(Modifier.fillMaxSize().padding(insets)) {
                LibraryReadStatus(state, onRetry)
            }
        }
    }
}

@Composable
fun MusicListPage(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    empty: (@Composable () -> Unit)? = null,
    extraBottom: Dp = 0.dp,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.() -> Unit,
) {
    MusicPage(title, actions) { insets ->
        if (empty != null) {
            Box(Modifier.fillMaxSize().padding(insets)) { empty() }
        } else {
            val direction = LocalLayoutDirection.current
            MusicLazyColumn(
                modifier = Modifier.fillMaxSize(),
                scrollbarInsets = insets,
                contentPadding = PaddingValues(
                    start = insets.calculateStartPadding(direction),
                    end = insets.calculateEndPadding(direction),
                    top = insets.calculateTopPadding(),
                    bottom = insets.calculateBottomPadding() + extraBottom,
                ),
                verticalArrangement = verticalArrangement,
                content = content,
            )
        }
    }
}
