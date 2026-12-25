package com.zxhhyj.music.ui.sheet

import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.model.playback.PlayMode
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.ui.feature.PlayerMenuAction
import com.zxhhyj.music.ui.feature.PlayerMenuTarget
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemCheckbox
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.zxhhyj.music.resources.ic_material_keyboard_arrow_right
import com.zxhhyj.music.resources.ic_material_repeat
import com.zxhhyj.music.resources.ic_material_repeat_one
import com.zxhhyj.music.resources.ic_material_shuffle
import com.zxhhyj.music.resources.list_loop
import com.zxhhyj.music.resources.random
import com.zxhhyj.music.resources.single_loop
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

private val PlayMode.itemIcon: ImageVector
    // vectorResource 是 @Composable 函数，因此图标在组合期读取。
    @Composable get() = when (this) {
        PlayMode.SINGLE_LOOP -> vectorResource(Res.drawable.ic_material_repeat_one)
        PlayMode.LIST_LOOP -> vectorResource(Res.drawable.ic_material_repeat)
        PlayMode.RANDOM -> vectorResource(Res.drawable.ic_material_shuffle)
    }

private val PlayMode.itemName
    @Composable get() = when (this) {
        PlayMode.SINGLE_LOOP -> stringResource(Res.string.single_loop)
        PlayMode.LIST_LOOP -> stringResource(Res.string.list_loop)
        PlayMode.RANDOM -> stringResource(Res.string.random)
    }

@Composable
internal fun SongPanelSheet(
    mainNavigation: MainNavigator,
    songBean: SongBean,
    playerMenuActions: List<PlayerMenuAction>,
) {
    val actions = LocalOverlayActions.current
    MusicLazyColumn {
        item {
            ItemSpacer()
        }
        item {
            RoundColumn {
                SongItem(
                    songBean = songBean,
                    actions = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_keyboard_arrow_right),
                            contentDescription = null
                        )
                    },
                    onClick = {
                        actions.showSongMenu(songBean)
                    })
            }
        }
        item {
            ItemSpacer()
        }
        item {
            RoundColumn {
                val currentPlayMode by PlayerManager.playMode.collectAsState()
                PlayMode.entries.forEachIndexed { index, playMode ->
                    ItemCheckbox(
                        icon = {
                            Icon(
                                imageVector = playMode.itemIcon,
                                contentDescription = playMode.itemName
                            )
                        },
                        text = { Text(text = playMode.itemName) },
                        subText = { },
                        checked = currentPlayMode == playMode,
                        onCheckedChange = {
                            PlayerManager.setPlayMode(playMode)
                        }
                    )
                    if (index != PlayMode.entries.size - 1) {
                        ItemDivider()
                    }
                }
            }
        }
        for ((group, entries) in playerMenuActions.groupBy { it.group }.entries.sortedBy { it.key }) {
            item(key = "player-menu-space-$group") { ItemSpacer() }
            item(key = "player-menu-$group") {
                RoundColumn {
                    entries.forEachIndexed { index, action ->
                        if (index > 0) ItemDivider()
                        ItemArrowRight(
                            icon = { Icon(vectorResource(action.icon), contentDescription = null) },
                            text = { Text(stringResource(action.title)) },
                            subText = { action.summary()?.let { Text(it) } },
                        ) {
                            when (val target = action.target) {
                                is PlayerMenuTarget.OpenSheet -> actions.showSheet(target.route)
                                is PlayerMenuTarget.OpenPage -> {
                                    actions.popSheet()
                                    mainNavigation.push(target.route)
                                }
                                is PlayerMenuTarget.ReplaceWithSheet -> actions.replaceSheet(target.route)
                            }
                        }
                    }
                }
            }
        }
    }
}
