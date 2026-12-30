package com.zxhhyj.music.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme

/** Keep file names and device details readable on narrow screens. */
@Composable
internal fun InfoRow(title: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.sizes.itemVerticalPadding)
            .heightIn(min = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.widthIn(max = 128.dp),
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.body,
        )
        Text(
            text = value,
            modifier = Modifier.weight(1f),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.body,
            textAlign = TextAlign.End,
        )
    }
}
