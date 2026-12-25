package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.ui.item.SongItem
import com.zxhhyj.ui.basic.roundColumn

@Composable
fun SongsPreviewSheet(
    songs: List<SongBean>
) {
    MusicLazyColumn(modifier = Modifier.fillMaxSize()) {
        roundColumn {
            items(songs) {
                SongItem(songBean = it)
            }
        }
    }
}
