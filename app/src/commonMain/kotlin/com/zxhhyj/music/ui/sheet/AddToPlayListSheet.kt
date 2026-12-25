package com.zxhhyj.music.ui.sheet

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.library.PlaylistController

import androidx.compose.foundation.lazy.items
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.ui.item.PlayListItem
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.roundColumn
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.zxhhyj.music.resources.create_playlist
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

@Composable
fun AddToPlayListSheet(
    songBean: SongBean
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
                            imageVector = vectorResource(Res.drawable.ic_material_add),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.create_playlist)) },
                    subText = { }) {
                    actions.showCreatePlayList()
                }
            }
        }
        item {
            ItemSpacer()
        }
        roundColumn {
            items(PlaylistController.playList) {
                PlayListItem(it) {
                    PlaylistController.addSong(it, songBean)
                    actions.dismissSheet()
                }
            }
        }
    }

}
