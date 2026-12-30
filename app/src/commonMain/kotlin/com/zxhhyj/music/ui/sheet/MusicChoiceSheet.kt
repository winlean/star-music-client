package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemCheckbox
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding

@Composable
internal fun <T> MusicChoiceSheet(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    enabled: (T) -> Boolean = { true },
    note: String? = null,
    detail: @Composable (T) -> Unit = {},
    onSelect: (T) -> Unit,
) {
    MusicMenuList(title) {
        item(key = "options") {
            RoundColumn {
                options.forEachIndexed { index, option ->
                    if (index > 0) ItemDivider()
                    if (enabled(option)) {
                        ItemCheckbox(
                            text = { Text(label(option)) },
                            subText = { detail(option) },
                            checked = option == selected,
                            onCheckedChange = { onSelect(option) },
                        )
                    } else {
                        Item(
                            text = { Text(label(option), color = StarTheme.colors.onSurfaceDisabled) },
                            subText = {},
                            enabled = false,
                            onClick = {},
                        )
                    }
                }
            }
        }
        if (note != null) {
            item(key = "note") {
                Text(
                    text = note,
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = adaptiveContentHorizontalPadding)
                        .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.sm),
                    color = StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.caption,
                )
            }
        }
    }
}
