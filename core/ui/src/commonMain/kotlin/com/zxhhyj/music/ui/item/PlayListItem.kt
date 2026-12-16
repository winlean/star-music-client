package com.zxhhyj.music.ui.item

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.domain.library.MediaCatalog
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.song_count
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.silentClickable
import com.zxhhyj.ui.theme.LocalContentColor
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.pluralStringResource

@Composable
fun PlayListItem(
    playListBean: PlayListBean,
    actions: @Composable () -> Unit = {},
    onClick: () -> Unit
) {
    val catalog: MediaCatalog? = LocalMediaCatalog.current
    val cover = remember(catalog, playListBean.songDataList) {
        catalog?.resolveReferences(playListBean.songDataList)?.firstOrNull()?.coverUrl
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .silentClickable(onClick = onClick)
    ) {
        AppAsyncImage(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            data = cover,
            onClick = onClick,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1.0f)
                    .padding(vertical = 8.dp)
            ) {
                Text(
                    text = playListBean.name,
                    modifier = Modifier.fillMaxWidth(),
                    color = StarTheme.colors.onSurface,
                    fontSize = 15.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Start,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = pluralStringResource(
                        Res.plurals.song_count,
                        playListBean.songDataList.size,
                        playListBean.songDataList.size,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    color = StarTheme.colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    maxLines = 1,
                    textAlign = TextAlign.Start,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CompositionLocalProvider(LocalContentColor provides StarTheme.colors.onSurfaceVariant) {
                actions.invoke()
            }
        }
    }
}
