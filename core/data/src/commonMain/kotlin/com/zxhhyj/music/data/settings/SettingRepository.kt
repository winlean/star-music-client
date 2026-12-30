package com.zxhhyj.music.data.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.zxhhyj.music.domain.model.playlist.PlayMemoryBean
import com.zxhhyj.music.domain.settings.LibraryHomeLayout
import com.zxhhyj.music.domain.settings.SongSortEnum
import com.zxhhyj.music.data.settings.mutableSettingStateOf
import com.zxhhyj.sae.domain.model.playback.PlayMode as PlayerPlayMode
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import com.zxhhyj.music.platform.KeyValueStore

/**
 * 应用设置仓库。
 *
 * 迁移说明：原实现基于 ComposeDataSaver 的 `mutableDataSaverStateOf` + FastKV。
 * KMP 版本改用 `mutableSettingStateOf`（Compose 状态 + 自研 KeyValueStore + kotlinx-serialization）。 */
object SettingRepository {

    /** Star Music API 服务地址。 */
    var MusicServerUrl by mutableSettingStateOf(
        key = "StarMusicServerUrl",
        initialValue = com.zxhhyj.music.platform.defaultMusicServerUrl()
    )

    /**
     * 上次登录邮箱。
     *
     * 键名带 Star Music 前缀：旧 `KausLastLoginEmail` 不做迁移、不复制旧值（旧账号直接废弃）。
     */
    var LastLoginEmail by mutableSettingStateOf(
        key = "StarMusicLastLoginEmail",
        initialValue = ""
    )

    /**
     * 本地媒体库。
     */
    var EnableLocalMediaLibs by mutableSettingStateOf(
        key = "EnableAndroidMediaLibs",
        initialValue = false
    )

    /**
     * 首次启动APP(同意隐私政策)
     */
    var AgreePrivacyPolicy by mutableSettingStateOf(
        key = "AgreePrivacyPolicy",
        initialValue = false
    )

    /**
     * 显示歌词翻译
     */
    var EnableLyricsTranslation by mutableSettingStateOf(
        key = "EnableLyricsTranslation",
        initialValue = false
    )

    /** 手动切歌交叉淡化 / Crossfade when changing tracks manually. */
    var EnableCrossfade by mutableSettingStateOf(
        key = "EnableCrossfade",
        initialValue = true
    )

    /** 交叉淡化时长（毫秒）/ Crossfade duration in milliseconds. */
    var CrossfadeDurationMs by mutableSettingStateOf(
        key = "CrossfadeDurationMs",
        initialValue = 800
    )

    var PurePlayback by mutableSettingStateOf(
        key = "PurePlayback",
        initialValue = false
    )

    val EffectivePlaybackSpeed: Float get() = if (PurePlayback) 1f else PlaybackSpeed.coerceIn(0.5f, 4f)

    /** 立体声空间化 / Stereo spatialization. */
    var EnableSpatialAudio by mutableSettingStateOf(
        key = "EnableSpatialAudio",
        initialValue = false
    )

    /** 空间化声场宽度 / Spatial width. */
    var SpatialWidth by mutableSettingStateOf(
        key = "SpatialWidth",
        initialValue = 1.35f
    )

    /**
     * app 启动后自动播放音乐。
     */
    var EnableAutoPlayMusic by mutableSettingStateOf(
        key = "EnableAutoPlayMusic",
        initialValue = false
    )

    /**
     * 排除一分钟以内的歌曲。
     */
    var EnableExcludeSongsUnderOneMinute by mutableSettingStateOf(
        key = "EnableExcludeSongsUnderOneMinute",
        initialValue = true
    )

    /**
     * 在歌曲 Item 中显示音质标签。
     */
    var EnableShowSoundQualityLabel by mutableSettingStateOf(
        key = "EnableShowSoundQualityLabel",
        initialValue = true
    )

    var HomeLayout by mutableSettingStateOf(
        key = "LibraryHomeLayout",
        initialValue = LibraryHomeLayout(),
        serializer = LibraryHomeLayout.serializer(),
    )

    /**
     * 歌曲排序方式
     */
    var SongSort by mutableSettingStateOf(
        key = "SongSort",
        initialValue = SongSortEnum.SONG_NAME.ordinal
    )

    /**
     * 歌词字体大小
     */
    var LyricFontSize by mutableSettingStateOf(
        key = "LyricFontSize_V2",
        initialValue = 26
    )

    /**
     * 歌词字体行高
     */
    var LyricFontLineHeight by mutableSettingStateOf(
        key = "LyricFontLineHeight",
        initialValue = 38
    )

    /**
     * 歌词字体加粗
     */
    var LyricFontBold by mutableSettingStateOf(
        key = "LyricFontBold",
        initialValue = false
    )

    /**
     * 与其他App同时播放
     */
    var EnableIsPlayingWithOtherApps by mutableSettingStateOf(
        key = "EnableIsPlayingWithOtherApps",
        initialValue = false
    )

    /**
     * 均衡器。
     */
    var EnableEqualizer by mutableSettingStateOf(
        key = "EnableEqualizer",
        initialValue = false
    )

    /**
     * 均衡器配置。
     */
    var EqualizerConfig: IntArray? by mutableSettingStateOf(
        key = "EqualizerConfig",
        initialValue = null
    )

    // Keep the last manual curve when switching to a preset.
    var CustomEqualizerConfig: IntArray? by mutableSettingStateOf(
        key = "CustomEqualizerConfig",
        initialValue = null
    )

    /**
     * 播放模式
     */
    var PlayMode by mutableSettingStateOf(
        key = "PlayMode",
        initialValue = PlayerPlayMode.LIST_LOOP
    )

    @Serializable
    enum class DarkModeEnum {
        AUTO, LIGHT, DARK
    }

    /**
     * 深色模式
     */
    var DarkMode: DarkModeEnum by mutableSettingStateOf(
        key = "DarkMode_V2",
        initialValue = DarkModeEnum.AUTO,
        serializer = DarkModeEnum.serializer(),
    )

    /**
     * 播放记忆
     */
    var PlayMemory: PlayMemoryBean? by mutableSettingStateOf(
        key = "PlayMemory",
        initialValue = null
    )

    /**
     * 是否启用播放记忆
     */
    var EnablePlayMemory by mutableSettingStateOf(
        key = "EnablePlayMemory",
        initialValue = true
    )

    @Serializable
    enum class ThemeModeEnum {
        DEFAULT
    }

    // 旧版本可能存过 MONET；这里按字符串解码，未知值一律回落 DEFAULT，避免升级后崩溃。
    // Old builds may have stored MONET; decode by name and fall back to DEFAULT for unknown values.
    private object ThemeModeEnumSerializer : KSerializer<ThemeModeEnum> {
        override val descriptor = PrimitiveSerialDescriptor("ThemeModeEnum", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: ThemeModeEnum) {
            encoder.encodeString(value.name)
        }

        override fun deserialize(decoder: Decoder): ThemeModeEnum {
            val name = decoder.decodeString()
            return ThemeModeEnum.entries.firstOrNull { it.name == name } ?: ThemeModeEnum.DEFAULT
        }
    }

    /**
     * 固定主题（当前只有白月朱砂）。 / Fixed theme (currently only Moonlight and Cinnabar).
     */
    var ThemeMode: ThemeModeEnum by mutableSettingStateOf(
        key = "ThemeMode_V3",
        initialValue = ThemeModeEnum.DEFAULT,
        serializer = ThemeModeEnumSerializer,
    )

    /**
     * 启用匹配屏幕圆角
     */
    var EnableAndroid12ScreenRoundedCorners by mutableSettingStateOf(
        key = "EnableAndroid12ScreenRoundedCorners",
        initialValue = false
    )

    /**
     * 是否是降序。
     */
    var EnableDescending by mutableSettingStateOf(
        key = "EnableDescending",
        initialValue = false
    )

    /** 输出采样率（Hz）；0 表示自动跟随音源。 / Output sample rate in Hz; 0 follows the source automatically. */
    var OutputSampleRate by mutableSettingStateOf(
        key = "OutputSampleRate",
        initialValue = 0,
    )

    /** 播放速度倍率（0.5..4.0）。 / Playback speed multiplier. */
    var PlaybackSpeed by mutableSettingStateOf(
        key = "PlaybackSpeed",
        initialValue = 1.0f,
    )

    /** 是否启用回放增益音量平衡。 / Whether ReplayGain loudness normalization is enabled. */
    var EnableVolumeBalance by mutableSettingStateOf(
        key = "EnableVolumeBalance",
        initialValue = false,
    )

    /** 混音器重采样质量档位 id。 / Mixer resampler quality preset id. */
    var ResamplerQuality by mutableSettingStateOf(
        key = "ResamplerQuality",
        initialValue = "SINC_8",
    )

    /** 应用内输出音量（0.0..1.0）。 / In-app output volume (0.0..1.0). */
    var PlaybackVolume by mutableSettingStateOf(
        key = "PlaybackVolume",
        initialValue = 1.0f,
    )

    /** 是否静音。 / Whether output is muted. */
    var PlaybackMuted by mutableSettingStateOf(
        key = "PlaybackMuted",
        initialValue = false,
    )

    /** 是否需要在下次启动时重试本地内嵌封面重扫（避免迁移中途退出导致封面永久为空）。 */
    var PendingLocalCoverRescan by mutableSettingStateOf(
        key = "PendingLocalCoverRescan",
        initialValue = false,
    )

    /** 最近搜索词，新的在前。 / Recent search queries, newest first. */
    var SearchHistory by mutableSettingStateOf(
        key = "StarMusicSearchHistory",
        initialValue = emptyList<String>(),
    )

}
