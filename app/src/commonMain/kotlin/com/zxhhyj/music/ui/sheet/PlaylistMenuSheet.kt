package com.zxhhyj.music.ui.sheet

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.library.PlaylistController

import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.edit_playlist_title
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_edit
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun PlaylistMenuSheet(
    playListBean: PlayListBean
) {
    val actions = LocalOverlayActions.current
    MusicLazyColumn {
        item {
            ItemSpacer()
        }
        item {
            RoundColumn() {
                Item(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_edit),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.edit_playlist_title)) },
                    subText = { }) {
                    actions.dismissSheet()
                    actions.showEditPlayListTitle(playListBean)
                }
                ItemDivider()
                Item(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_delete),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.delete)) },
                    subText = { }) {
                    PlaylistController.remove(playListBean)
                    actions.dismissSheet()
                }
            }
        }
    }
}
