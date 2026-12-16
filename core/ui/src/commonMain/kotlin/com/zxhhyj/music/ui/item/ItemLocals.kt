package com.zxhhyj.music.ui.item

import androidx.compose.runtime.staticCompositionLocalOf
import com.zxhhyj.music.domain.library.MediaCatalog
import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.media.DownloadState
import com.zxhhyj.sae.domain.model.song.SongBean

/** 当前媒体目录快照；由 app 在根界面提供。 / Current media catalog snapshot provided by the host app. */
val LocalMediaCatalog = staticCompositionLocalOf<MediaCatalog?> { null }

/** 歌曲条目所需的浮层动作；避免共享组件直接依赖 app 的 OverlayActions。 / Overlay actions required by song rows. */
interface SongActions {

    fun showSongMenu(song: SongBean)

    fun showSongPanel(song: SongBean)

    fun showSongParameters(song: SongBean)

    fun showAddToPlayList(song: SongBean)

    fun showPlaylistMenu(playList: PlayListBean)
}

/** 空实现，供未提供宿主时安全降级。 / No-op fallback for hosts that do not provide actions. */
val EmptySongActions: SongActions = object : SongActions {
    override fun showSongMenu(song: SongBean) = Unit
    override fun showSongPanel(song: SongBean) = Unit
    override fun showSongParameters(song: SongBean) = Unit
    override fun showAddToPlayList(song: SongBean) = Unit
    override fun showPlaylistMenu(playList: PlayListBean) = Unit
}

/** 宿主提供的浮层动作。 / Overlay actions provided by the host. */
val LocalSongActions = staticCompositionLocalOf { EmptySongActions }

/** 远程歌曲下载状态（按下载键索引）；由 app 收集后提供。 / Remote download states keyed by download key. */
val LocalDownloadStates = staticCompositionLocalOf<Map<String, DownloadState>> { emptyMap() }
