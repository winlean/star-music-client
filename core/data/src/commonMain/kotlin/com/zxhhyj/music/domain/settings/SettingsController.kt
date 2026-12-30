package com.zxhhyj.music.domain.settings

import com.zxhhyj.music.data.settings.SettingRepository
import com.zxhhyj.music.domain.model.playlist.PlayMemoryBean
import com.zxhhyj.sae.domain.model.playback.PlayMode

/** 设置项枚举的类型别名：UI 通过 domain 包引用，不必直接 import data 层。/ Type aliases so the UI never imports the data layer. */

typealias DarkModeEnum = SettingRepository.DarkModeEnum
typealias ThemeModeEnum = SettingRepository.ThemeModeEnum

/**
 * 设置的唯一读写入口。
 *
 * UI 层只依赖本控制器；实际持久化仍由 [SettingRepository] + Storm 键值表完成。
 * 属性名与数据层保持一一对应，便于机械迁移；后续可在此加入校验、联动等业务规则。
 * Single read/write entry point for settings. The UI depends only on this controller; persistence is
 * still handled by SettingRepository + the Storm key-value table. Property names mirror the data layer
 * so the migration stays mechanical, and business rules (validation, side effects) can be added here.
 */
object SettingsController {

    var MusicServerUrl: String
        get() = SettingRepository.MusicServerUrl
        set(value) { SettingRepository.MusicServerUrl = value }

    var LastLoginEmail: String
        get() = SettingRepository.LastLoginEmail
        set(value) { SettingRepository.LastLoginEmail = value }

    var EnableLocalMediaLibs: Boolean
        get() = SettingRepository.EnableLocalMediaLibs
        set(value) { SettingRepository.EnableLocalMediaLibs = value }

    var AgreePrivacyPolicy: Boolean
        get() = SettingRepository.AgreePrivacyPolicy
        set(value) { SettingRepository.AgreePrivacyPolicy = value }

    var EnableLyricsTranslation: Boolean
        get() = SettingRepository.EnableLyricsTranslation
        set(value) { SettingRepository.EnableLyricsTranslation = value }

    var EnableCrossfade: Boolean
        get() = SettingRepository.EnableCrossfade
        set(value) { SettingRepository.EnableCrossfade = value }

    var CrossfadeDurationMs: Int
        get() = SettingRepository.CrossfadeDurationMs
        set(value) { SettingRepository.CrossfadeDurationMs = value }

    var PurePlayback: Boolean
        get() = SettingRepository.PurePlayback
        set(value) { SettingRepository.PurePlayback = value }

    val EffectivePlaybackSpeed: Float get() = SettingRepository.EffectivePlaybackSpeed

    var EnableSpatialAudio: Boolean
        get() = SettingRepository.EnableSpatialAudio
        set(value) { SettingRepository.EnableSpatialAudio = value }

    var SpatialWidth: Float
        get() = SettingRepository.SpatialWidth
        set(value) { SettingRepository.SpatialWidth = value }

    var EnableAutoPlayMusic: Boolean
        get() = SettingRepository.EnableAutoPlayMusic
        set(value) { SettingRepository.EnableAutoPlayMusic = value }

    var EnableExcludeSongsUnderOneMinute: Boolean
        get() = SettingRepository.EnableExcludeSongsUnderOneMinute
        set(value) { SettingRepository.EnableExcludeSongsUnderOneMinute = value }

    var EnableShowSoundQualityLabel: Boolean
        get() = SettingRepository.EnableShowSoundQualityLabel
        set(value) { SettingRepository.EnableShowSoundQualityLabel = value }

    var HomeLayout: LibraryHomeLayout
        get() = SettingRepository.HomeLayout
        set(value) { SettingRepository.HomeLayout = value }

    var SongSort: Int
        get() = SettingRepository.SongSort
        set(value) { SettingRepository.SongSort = value }

    var LyricFontSize: Int
        get() = SettingRepository.LyricFontSize
        set(value) { SettingRepository.LyricFontSize = value }

    var LyricFontLineHeight: Int
        get() = SettingRepository.LyricFontLineHeight
        set(value) { SettingRepository.LyricFontLineHeight = value }

    var LyricFontBold: Boolean
        get() = SettingRepository.LyricFontBold
        set(value) { SettingRepository.LyricFontBold = value }

    var EnableIsPlayingWithOtherApps: Boolean
        get() = SettingRepository.EnableIsPlayingWithOtherApps
        set(value) { SettingRepository.EnableIsPlayingWithOtherApps = value }

    var EnableEqualizer: Boolean
        get() = SettingRepository.EnableEqualizer
        set(value) { SettingRepository.EnableEqualizer = value }

    var EqualizerConfig: IntArray?
        get() = SettingRepository.EqualizerConfig
        set(value) { SettingRepository.EqualizerConfig = value }

    var CustomEqualizerConfig: IntArray?
        get() = SettingRepository.CustomEqualizerConfig
        set(value) { SettingRepository.CustomEqualizerConfig = value }

    var PlayMode: PlayMode
        get() = SettingRepository.PlayMode
        set(value) { SettingRepository.PlayMode = value }

    var DarkMode: DarkModeEnum
        get() = SettingRepository.DarkMode
        set(value) { SettingRepository.DarkMode = value }

    var PlayMemory: PlayMemoryBean?
        get() = SettingRepository.PlayMemory
        set(value) { SettingRepository.PlayMemory = value }

    var EnablePlayMemory: Boolean
        get() = SettingRepository.EnablePlayMemory
        set(value) { SettingRepository.EnablePlayMemory = value }

    var ThemeMode: ThemeModeEnum
        get() = SettingRepository.ThemeMode
        set(value) { SettingRepository.ThemeMode = value }

    var EnableAndroid12ScreenRoundedCorners: Boolean
        get() = SettingRepository.EnableAndroid12ScreenRoundedCorners
        set(value) { SettingRepository.EnableAndroid12ScreenRoundedCorners = value }

    var EnableDescending: Boolean
        get() = SettingRepository.EnableDescending
        set(value) { SettingRepository.EnableDescending = value }

    /** 输出采样率（Hz）；0 表示自动跟随音源。 / Output sample rate in Hz; 0 follows the source automatically. */
    var OutputSampleRate: Int
        get() = SettingRepository.OutputSampleRate
        set(value) { SettingRepository.OutputSampleRate = value }

    /** 播放速度倍率（0.5..4.0）。 / Playback speed multiplier. */
    var PlaybackSpeed: Float
        get() = SettingRepository.PlaybackSpeed
        set(value) { SettingRepository.PlaybackSpeed = value }

    /** 是否启用回放增益音量平衡。 / Whether ReplayGain loudness normalization is enabled. */
    var EnableVolumeBalance: Boolean
        get() = SettingRepository.EnableVolumeBalance
        set(value) { SettingRepository.EnableVolumeBalance = value }

    /** 混音器重采样质量档位 id。 / Mixer resampler quality preset id. */
    var ResamplerQuality: String
        get() = SettingRepository.ResamplerQuality
        set(value) { SettingRepository.ResamplerQuality = value }

    /** 应用内输出音量（0.0..1.0）。 / In-app output volume (0.0..1.0). */
    var PlaybackVolume: Float
        get() = SettingRepository.PlaybackVolume
        set(value) { SettingRepository.PlaybackVolume = value }

    /** 是否静音。 / Whether output is muted. */
    var PlaybackMuted: Boolean
        get() = SettingRepository.PlaybackMuted
        set(value) { SettingRepository.PlaybackMuted = value }

    /** 是否需要在下次启动时重试本地内嵌封面重扫。 */
    var PendingLocalCoverRescan: Boolean
        get() = SettingRepository.PendingLocalCoverRescan
        set(value) { SettingRepository.PendingLocalCoverRescan = value }

    /** 最近搜索词，新的在前。 / Recent search queries, newest first. */
    var SearchHistory: List<String>
        get() = SettingRepository.SearchHistory
        set(value) { SettingRepository.SearchHistory = value }
}
