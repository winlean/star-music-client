package com.zxhhyj.music.ui.screen.more
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.resources.more
import com.zxhhyj.music.resources.settings
import com.zxhhyj.music.ui.feature.SettingsLink
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.theme.LocalAppWindowSize
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 按装配清单渲染设置入口，空组不占用空间。/ Renders installed settings links without reserving space for empty groups. */
@Composable
internal fun MoreScreen(
    links: List<SettingsLink>,
    onOpenPage: (ScreenDestination) -> Unit,
) {
    val groups = remember(links) {
        links.sortedWith(compareBy(SettingsLink::group, SettingsLink::order))
            .groupBy(SettingsLink::group)
            .entries.toList()
    }
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = {
                Text(stringResource(if (LocalAppWindowSize.current.isCompact) Res.string.more else Res.string.settings))
            })
        },
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = insets,
        ) {
            groups.forEachIndexed { groupIndex, (group, entries) ->
                if (groupIndex > 0) {
                    item(key = "settings-spacing-$group") { ItemSpacer() }
                }
                item(key = "settings-group-$group") {
                    RoundColumn {
                        entries.forEachIndexed { entryIndex, link ->
                            if (entryIndex > 0) ItemDivider()
                            ItemArrowRight(
                                icon = {
                                    Icon(
                                        imageVector = vectorResource(link.icon),
                                        contentDescription = null,
                                    )
                                },
                                text = { Text(text = stringResource(link.title)) },
                                subText = { Text(text = link.summary()) },
                            ) {
                                onOpenPage(link.route)
                            }
                        }
                    }
                }
            }
        }
    }
}
