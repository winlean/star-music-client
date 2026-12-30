package com.zxhhyj.music.ui.dialog

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.component.MusicMenuSheet
import com.zxhhyj.music.ui.component.MusicScrollableColumn
import com.zxhhyj.music.ui.component.PageSheet
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.vectorResource

/** Keep the title and drag handle fixed when the menu body scrolls. */
@Composable
internal fun SourceMenuSheet(
    key: String,
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    PageSheet(key, visible, onDismiss) {
        MusicMenuSheet(title, subtitle, leading) {
            val spacing = StarTheme.spacing
            MusicScrollableColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(start = spacing.lg, end = spacing.lg, bottom = spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                content()
            }
        }
    }
}

@Composable
internal fun SourceMenuGroup(label: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm)) {
        if (label != null) {
            Text(
                text = label,
                modifier = Modifier.semantics { heading() },
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
            )
        }
        AppCard(modifier = Modifier.fillMaxWidth(), backgroundColor = StarTheme.colors.surfaceContainer) {
            Column { content() }
        }
    }
}

/** Shared source identity in the library, the add menu and the source header. */
@Composable
internal fun SourceIconTile(
    icon: DrawableResource,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    Box(
        modifier = modifier.size(size).background(tint.copy(alpha = 0.14f), RoundedCornerShape(size / 3.4f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = vectorResource(icon),
            contentDescription = null,
            modifier = Modifier.size(size * 0.54f),
            tint = tint,
        )
    }
}
