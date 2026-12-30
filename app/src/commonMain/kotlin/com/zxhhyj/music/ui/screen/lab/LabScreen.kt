package com.zxhhyj.music.ui.screen.lab

import androidx.compose.runtime.Composable
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.lab
import com.zxhhyj.music.ui.component.MusicListPage
import com.zxhhyj.music.ui.feature.SettingsRow
import com.zxhhyj.music.ui.feature.SettingsRows
import com.zxhhyj.ui.basic.RoundColumn
import org.jetbrains.compose.resources.stringResource

/** 渲染已安装的实验室设置。 / Renders the installed lab settings. */
@Composable
internal fun LabScreen(rows: List<SettingsRow>) {
    MusicListPage(stringResource(Res.string.lab)) {
        if (rows.isNotEmpty()) {
            item { RoundColumn { SettingsRows(rows.sortedBy { it.order }) } }
        }
    }
}
