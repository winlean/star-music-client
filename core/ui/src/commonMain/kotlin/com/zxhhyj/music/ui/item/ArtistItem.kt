package com.zxhhyj.music.ui.item

import com.zxhhyj.music.domain.library.MediaCatalog

import com.zxhhyj.ui.basic.silentClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.song_count
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.pluralStringResource

@Composable
fun ArtistItem(artistName: String, onClick: () -> Unit) {
    val songs = (LocalMediaCatalog.current as? MediaCatalog)?.artist(artistName).orEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .silentClickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppAsyncImage(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(CircleShape),
            data = songs.getOrNull(0)?.coverUrl,
            onClick = onClick,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = artistName,
            modifier = Modifier.fillMaxWidth(),
            color = StarTheme.colors.onSurface,
            fontSize = 15.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = pluralStringResource(Res.plurals.song_count, songs.size, songs.size),
            modifier = Modifier.fillMaxWidth(),
            color = StarTheme.colors.onSurfaceVariant,
            fontSize = 13.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}
