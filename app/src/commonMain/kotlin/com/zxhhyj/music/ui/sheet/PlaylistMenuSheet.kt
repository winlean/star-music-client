package com.zxhhyj.music.ui.sheet

import androidx.compose.runtime.Composable
import com.zxhhyj.music.domain.library.PlaylistController
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.delete
import com.zxhhyj.music.resources.edit_playlist_title
import com.zxhhyj.music.resources.ic_material_delete
import com.zxhhyj.music.resources.ic_material_edit
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun PlaylistMenuSheet(
    playListBean: PlayListBean
) {
    val actions = LocalOverlayActions.current
    MusicMenuList(playListBean.name) {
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
                            tint = StarTheme.colors.error,
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.delete), color = StarTheme.colors.error) },
                    subText = { }) {
                    PlaylistController.remove(playListBean)
                    actions.dismissSheet()
                }
            }
        }
    }
}
