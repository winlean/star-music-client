package com.zxhhyj.music.ui.dialog

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.media_add_local
import com.zxhhyj.music.resources.media_add_music
import com.zxhhyj.music.resources.media_add_online
import com.zxhhyj.music.ui.feature.MediaSourceAction
import com.zxhhyj.music.ui.screen.medialib.providerTint
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AddMediaSourceSheet(
    visible: Boolean,
    actions: List<MediaSourceAction>,
    onDismiss: () -> Unit,
    onSelect: (MediaSourceAction, String) -> Unit,
) {
    SourceMenuSheet(
        key = "add-media-source",
        visible = visible,
        title = stringResource(Res.string.media_add_music),
        onDismiss = onDismiss,
    ) {
        val (local, online) = actions.partition { it.kind.pickerKind != null }
        if (local.isNotEmpty()) SourceOptions(stringResource(Res.string.media_add_local), local, onSelect)
        if (online.isNotEmpty()) SourceOptions(stringResource(Res.string.media_add_online), online, onSelect)
    }
}

@Composable
private fun SourceOptions(
    label: String,
    actions: List<MediaSourceAction>,
    onSelect: (MediaSourceAction, String) -> Unit,
) {
    SourceMenuGroup(label) {
        SourceOptionRows(actions, onSelect = onSelect)
    }
}

@Composable
internal fun SourceOptionRows(
    actions: List<MediaSourceAction>,
    enabled: Boolean = true,
    onSelect: (MediaSourceAction, String) -> Unit,
) {
    actions.forEachIndexed { index, action ->
        if (index > 0) ItemDivider()
        val title = stringResource(action.title)
        ItemArrowRight(
            icon = {
                SourceIconTile(
                    icon = action.icon,
                    tint = providerTint(action.providerType),
                    size = StarTheme.sizes.action,
                )
            },
            text = { Text(title, style = StarTheme.typography.bodyMedium) },
            subText = { Text(action.subtitle(), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            enabled = enabled,
            onClick = { onSelect(action, title) },
        )
    }
}
