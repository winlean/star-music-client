package com.zxhhyj.music.ui.screen.play

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.playback.lyrics.LyricsDocument
import com.zxhhyj.music.domain.playback.lyrics.LyricsParser
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** 播放层持续挂载，切换封面、歌词和队列都复用当前歌曲的解析结果。null 表示尚未读完。 */
@Composable
internal fun rememberPlaybackLyrics(song: SongBean?, enabled: Boolean): LyricsDocument? {
    if (song == null) return LyricsDocument.Empty
    var document by remember(song.playbackKey, song.dateModified, song.lyric) {
        mutableStateOf<LyricsDocument?>(null)
    }
    if (enabled && document == null) {
        LaunchedEffect(song.playbackKey, song.dateModified, song.lyric) {
            document = loadPlaybackLyrics(song)
        }
    }
    return document
}

internal suspend fun loadPlaybackLyrics(
    song: SongBean,
    fetch: suspend (SongBean) -> String? = MediaLibraryController::lyricsFor,
): LyricsDocument {
    val text = song.lyric?.takeIf { it.isNotBlank() } ?: try {
        fetch(song)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    return withContext(Dispatchers.Default) { LyricsParser.parse(text) }
}
