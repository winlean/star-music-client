package com.zxhhyj.music.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding

/** Static placeholders need no fonts, animation clock or access to the last signed-in account. */
@Composable
fun LibraryLoadingList(modifier: Modifier = Modifier) {
    val tint = StarTheme.colors.onSurface.copy(alpha = 0.075f)
    Column(
        modifier.fillMaxWidth().clipToBounds().progressSemantics()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .background(StarTheme.colors.surface, StarTheme.shapes.card),
    ) {
        repeat(8) { index ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.sizes.itemVerticalPadding),
                horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.size(50.dp).background(tint, StarTheme.shapes.iconBadge))
                PlaceholderLabel(index)
            }
        }
    }
}

@Composable
fun LibraryLoadingTile(index: Int, artist: Boolean) {
    val tint = StarTheme.colors.onSurface.copy(alpha = 0.075f)
    Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md)) {
        Spacer(
            Modifier.fillMaxWidth().aspectRatio(1f)
                .background(tint, if (artist) CircleShape else StarTheme.shapes.card),
        )
        PlaceholderLabel(index)
    }
}

@Composable
private fun PlaceholderLabel(index: Int) {
    val tint = StarTheme.colors.onSurface
    val width = when (index % 3) {
        0 -> 0.58f
        1 -> 0.43f
        else -> 0.68f
    }
    Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm)) {
        Spacer(Modifier.fillMaxWidth(width).height(12.dp).background(tint.copy(alpha = 0.10f), CircleShape))
        Spacer(Modifier.fillMaxWidth(0.3f).height(9.dp).background(tint.copy(alpha = 0.06f), CircleShape))
    }
}
