package com.zxhhyj.music.ui.navigation

import com.zxhhyj.music.domain.model.playlist.PlayListBean
import com.zxhhyj.sae.domain.model.song.SongBean
import kotlinx.serialization.Serializable
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.music.ui.media.Lyric
import androidx.navigation3.runtime.NavKey

/**
 * 所有屏幕级导航目的地。
 * Every screen-level navigation destination.
 *
 * 条目身份由导航层（Decompose 的 `Child.key`）保存；路由本身保持纯数据，同值路由仍可重复入栈。
 * Entry identity lives in the navigation layer (Decompose's `Child.key`); routes stay pure data and equal routes can
 * be pushed again.
 */
@Serializable
sealed class ScreenDestination : NavKey {
    /** 顶层根：媒体库 / Top-level root: media library. */
    @Serializable
    data object MediaLibraryKey : ScreenDestination()

    /** 顶层根：更多/设置 / Top-level root: more/settings. */
    @Serializable
    data object MoreKey : ScreenDestination()

    /** 顶层根：搜索 / Top-level root: search. */
    @Serializable
    data object SearchKey : ScreenDestination()

    /** 主页 / Home. */
    @Serializable
    data object Main : ScreenDestination()

    /** 搜索 / Search. */
    @Serializable
    data class Search(val start: SearchScreenTabs) : ScreenDestination()

    /** 合并来源管理与媒体库选项的设置页。 / Library settings combining source management and library options. */
    @Serializable
    data object MediaLibrarySettings : ScreenDestination()

    /** 统一媒体来源详情。 / Shared detail page for any media source. */
    @Serializable
    data class MediaSource(val sourceId: String) : ScreenDestination()

    /** 歌词设置 / Lyric settings. */
    @Serializable
    data object Lyric : ScreenDestination()

    /** 隐藏的歌曲 / Hidden songs. */
    @Serializable
    data object HiddenSong : ScreenDestination()

    /** 专辑 / Albums. */
    @Serializable
    data object Album : ScreenDestination()

    /** 设置 / Settings. */
    @Serializable
    data object Setting : ScreenDestination()

    /** 关于 / About. */
    @Serializable
    data object About : ScreenDestination()

    /** 歌手 / Singers. */
    @Serializable
    data object Singer : ScreenDestination()

    /** 播放列表 / Playlists. */
    @Serializable
    data object PlayList : ScreenDestination()

    /** 实验室 / Lab. */
    @Serializable
    data object Lab : ScreenDestination()

    /** 杂项 / Misc. */
    @Serializable
    data object Misc : ScreenDestination()

    /** 个性化 / Personalization. */
    @Serializable
    data object Personalize : ScreenDestination()

    /** 主题 / Theme. */
    @Serializable
    data object Theme : ScreenDestination()

    /** 歌手详情 / Singer detail. */
    @Serializable
    data class SingerCnt(val artistName: String) : ScreenDestination()

    /** 专辑详情 / Album detail. */
    @Serializable
    data class AlbumCnt(val albumName: String) : ScreenDestination()

    /** 播放列表详情 / Playlist detail. @param id [PlayListBean.uuid] */
    @Serializable
    data class PlayListCnt(val id: String) : ScreenDestination()

    /** 账号与云服务 / Account and cloud services. */
    @Serializable
    data object Account : ScreenDestination()

    /** 旧本地设置路由，兼容指向统一媒体库设置。 / Legacy local-settings route mapped to unified library settings. */
    @Serializable
    data object LocalMediaLib : ScreenDestination()

    /** 统计 / Stats. */
    @Serializable
    data object Stats : ScreenDestination()

    /** 已下载的本地副本管理 / Explicitly downloaded local copies. */
    @Serializable
    data object Downloads : ScreenDestination()

    /** 音频设置 / Audio settings. */
    @Serializable
    data object Audio : ScreenDestination()

    /** 音频输出信息：输出参数与支持的解码器 / Audio output info: output parameters and supported decoders. */
    @Serializable
    data object AudioOutput : ScreenDestination()

    /** 歌曲标签编辑独立页 / Standalone song tag editor. */
    @Serializable
    data class SongTagEdit(val songBean: SongBean) : ScreenDestination()
}

/** 所有 Dialog 级导航目的地；同一时刻只显示一个。 / Every dialog-level destination; only one is shown at a time. */
@Serializable
sealed class DialogDestination {

    /** 媒体库为空时的提示 / Media library empty hint. */
    @Serializable
    data object MediaLibsEmpty : DialogDestination()

    /** 创建播放列表 / Create playlist. */
    @Serializable
    data object CreatePlayList : DialogDestination()

    /** 刷新本地媒体库 / Refresh local media library. */
    @Serializable
    data object RefreshLocalMediaLib : DialogDestination()

    @Serializable
    data class EditPlayListTitle(val model: PlayListBean) : DialogDestination()

    @Serializable
    data class DeleteSong(val songBean: SongBean) : DialogDestination()


    @Serializable
    data class DeleteSongs(val songs: List<SongBean>) : DialogDestination()

    @Serializable
    data object CustomTimer : DialogDestination()
}

/** 所有 Sheet 级导航目的地；保留栈语义（播放面板 → 菜单 → 子菜单）。 / Sheet destinations keeping stack semantics. */
@Serializable
sealed class SheetDestination {

    @Serializable
    data class SongParameters(val songBean: SongBean) : SheetDestination()

    @Serializable
    data class SongMenu(val songBean: SongBean) : SheetDestination()

    @Serializable
    data class SongPanel(val songBean: SongBean) : SheetDestination()

    @Serializable
    data class AddToPlayList(val songBean: SongBean) : SheetDestination()

    @Serializable
    data class PlaylistMenu(val playListBean: PlayListBean) : SheetDestination()

    @Serializable
    data object MediaLibMenu : SheetDestination()

    @Serializable
    data object LibraryLayout : SheetDestination()

    @Serializable
    data object Timer : SheetDestination()

    @Serializable
    data object Start : SheetDestination()

    /** 均衡器 Sheet；播放器不提供均衡器时不注册该路由。 / Equalizer sheet; not routable when the player has no equalizer. */
    @Serializable
    data object Equalizer : SheetDestination()

    /** 输出采样率选择 Sheet（自动或指定采样率）。 / Output sample rate picker sheet (auto or fixed). */
    @Serializable
    data object OutputSampleRate : SheetDestination()

    /** 重采样质量选择 Sheet。 / Resampler quality picker sheet. */
    @Serializable
    data object ResamplerQuality : SheetDestination()

    /** 键盘快捷键说明 Sheet。 / Keyboard shortcuts legend sheet. */
    @Serializable
    data object KeyboardShortcuts : SheetDestination()
}

/** 首页标签目的地；首页标签栈最多只保留两个标签。 / Home-tab destinations; the home stack holds at most the two tabs. */
@Serializable
enum class HomeNavigationDestination {
    MediaLib,
    More,
}
