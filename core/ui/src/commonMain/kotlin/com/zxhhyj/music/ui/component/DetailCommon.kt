package com.zxhhyj.music.ui.component

import androidx.compose.runtime.Composable
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.detail_stats_multiple_sources
import com.zxhhyj.music.ui.screen.medialib.localProviderNameResource
import com.zxhhyj.music.resources.unknown
import org.jetbrains.compose.resources.stringResource

/**
 * 统计行里的「来源」：单一来源显示提供方，多来源合并显示「多来源」。
 * The "source" stat: a single provider name, or "multiple sources" when the list mixes providers.
 */
@Composable
fun detailSourceLabel(songs: List<SongBean>, sources: List<MediaSource>): String {
    val ids = songs.map { it.sourceId ?: LOCAL_MEDIA_SOURCE_ID }.distinct()
    if (ids.size > 1) return stringResource(Res.string.detail_stats_multiple_sources)
    val id = ids.firstOrNull() ?: LOCAL_MEDIA_SOURCE_ID
    if (id == LOCAL_MEDIA_SOURCE_ID) return stringResource(localProviderNameResource())
    return sources.firstOrNull { it.id == id }?.displayName ?: stringResource(Res.string.unknown)
}
