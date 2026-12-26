package com.zxhhyj.music.ui.screen.play

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlin.coroutines.cancellation.CancellationException

/**
 * 内嵌歌词为空时向来源要一份（云端 / Navidrome 同名 .lrc）。
 *
 * 只在切歌时发一次请求：控制器按条目缓存结果，来回切歌不会重复打接口；
 * 拿不到就返回 null，播放页继续显示「无歌词」，不打断播放。
 * Fetches lyrics from the owning provider when the song has none embedded. One request per track:
 * the controller caches by item, and a miss simply renders "no lyrics".
 */
@Composable
internal fun rememberFetchedLyrics(song: SongBean?): String? {
    if (song == null || !song.lyric.isNullOrBlank()) return null
    var lyrics by remember(song.playbackKey) { mutableStateOf<String?>(null) }
    LaunchedEffect(song.playbackKey) {
        lyrics = try {
            MediaLibraryController.lyricsFor(song)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
    return lyrics
}
