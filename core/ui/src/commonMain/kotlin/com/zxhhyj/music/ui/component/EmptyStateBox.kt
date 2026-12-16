package com.zxhhyj.music.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.zxhhyj.ui.basic.LocalStarTopBarScrollBehavior

/** 空列表占位避开可滚动标题栏。 / Centers the empty-list placeholder below the scrollable top bar. */
@Composable
fun EmptyStateBox(empty: Boolean, content: @Composable () -> Unit) {
    if (empty) {
        val topBarHeight = LocalStarTopBarScrollBehavior.current.state.currentHeight
        EmptyContent(
            modifier = Modifier.fillMaxSize().padding(bottom = with(LocalDensity.current) { topBarHeight.toDp() }),
        )
    } else {
        content()
    }
}
