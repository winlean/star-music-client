package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import com.zxhhyj.ui.basic.item.ItemDivider

/** 功能贡献的设置行；宿主管理顺序、分组和分隔线。 / A feature's settings row; the host renders the order, grouping, and separators. */
internal class SettingsRow(val id: String, val order: Int, val content: @Composable () -> Unit)


@Composable
internal fun SettingsRows(rows: List<SettingsRow>) {
    rows.forEachIndexed { index, row ->
        key(row.id) {
            if (index > 0) ItemDivider()
            row.content()
        }
    }
}
