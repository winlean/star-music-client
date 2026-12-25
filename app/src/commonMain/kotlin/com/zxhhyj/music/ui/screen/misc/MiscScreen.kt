package com.zxhhyj.music.ui.screen.misc
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.misc
import com.zxhhyj.music.ui.feature.SettingsRow
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemDivider
import org.jetbrains.compose.resources.stringResource

/** 渲染当前平台安装的播放设置。 / Renders the playback settings installed for the current platform. */
@Composable
internal fun MiscScreen(rows: List<SettingsRow>) {
    AppScaffold(
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.misc)) })
        },
        modifier = Modifier.fillMaxSize(),
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(), contentPadding = insets) {
            if (rows.isNotEmpty()) {
                item {
                    RoundColumn {
                        rows.sortedBy { it.order }.forEachIndexed { index, row ->
                            key(row.id) {
                                if (index > 0) ItemDivider()
                                row.content()
                            }
                        }
                    }
                }
            }
        }
    }
}
