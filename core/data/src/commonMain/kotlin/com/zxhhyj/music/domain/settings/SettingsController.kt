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

    var EnableLinkUI: Boolean
        get() = SettingRepository.EnableLinkUI
        set(value) { SettingRepository.EnableLinkUI = value }

    var EnableCrossfade: Boolean
        get() = SettingRepository.EnableCrossfade
        set(value) { SettingRepository.EnableCrossfade = value }

    var CrossfadeDurationMs: Int
        get() = SettingRepository.CrossfadeDurationMs
        set(value) { SettingRepository.CrossfadeDurationMs = value }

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
}
