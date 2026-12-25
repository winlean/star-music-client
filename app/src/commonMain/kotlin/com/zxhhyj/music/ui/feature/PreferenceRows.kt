package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.auto_play_music
import com.zxhhyj.music.resources.auto_play_music_info
import com.zxhhyj.music.resources.crossfade
import com.zxhhyj.music.resources.crossfade_duration
import com.zxhhyj.music.resources.crossfade_duration_title
import com.zxhhyj.music.resources.crossfade_info
import com.zxhhyj.music.resources.ic_material_equalizer
import com.zxhhyj.music.resources.ic_material_library_music
import com.zxhhyj.music.resources.ic_material_pause
import com.zxhhyj.music.resources.ic_material_play_arrow
import com.zxhhyj.music.resources.ic_material_save
import com.zxhhyj.music.resources.is_playing_with_other_apps
import com.zxhhyj.music.resources.play_memory
import com.zxhhyj.music.resources.spatial_audio
import com.zxhhyj.music.resources.spatial_audio_info
import com.zxhhyj.music.resources.spatial_width
import com.zxhhyj.music.resources.spatial_width_value
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemSlider
import com.zxhhyj.ui.basic.item.ItemSwitcher
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 共享的实验室设置行。 / Shared lab settings rows. */
internal val StarLabSettingRows: List<SettingsRow> = emptyList()

/** 所有平台共用的播放设置行。 / Playback settings rows shared by every platform. */
internal val StarCommonPlaybackSettingRows: List<SettingsRow> = listOf(
    switchRow(
        id = "playback.auto-play",
        order = 0,
        icon = Res.drawable.ic_material_play_arrow,
        title = Res.string.auto_play_music,
        description = Res.string.auto_play_music_info,
        checked = { SettingsController.EnableAutoPlayMusic },
        onCheckedChange = { SettingsController.EnableAutoPlayMusic = it },
    ),
    switchRow(
        id = "playback.memory",
        order = 50,
        icon = Res.drawable.ic_material_save,
        title = Res.string.play_memory,
        checked = { SettingsController.EnablePlayMemory },
        onCheckedChange = { SettingsController.EnablePlayMemory = it },
    ),
)

/** 后端支持手动切歌交叉淡化时提供的播放设置行。 / Playback rows for backends that crossfade manual track changes. */
private val crossfadeRows: List<SettingsRow> = listOf(
    switchRow(
        id = "playback.crossfade",
        order = 20,
        icon = Res.drawable.ic_material_library_music,
        title = Res.string.crossfade,
        description = Res.string.crossfade_info,
        checked = { SettingsController.EnableCrossfade },
        onCheckedChange = { SettingsController.EnableCrossfade = it },
    ),
    SettingsRow("playback.crossfade-duration", 21) {
        ItemSlider(
            text = { Text(text = stringResource(Res.string.crossfade_duration_title)) },
            subText = { Text(text = stringResource(Res.string.crossfade_duration, SettingsController.CrossfadeDurationMs)) },
            value = SettingsController.CrossfadeDurationMs.toFloat(),
            onValueChange = { SettingsController.CrossfadeDurationMs = (it / 100f).roundToInt() * 100 },
            valueRange = 200f..3_000f,
            enabled = SettingsController.EnableCrossfade,
        )
    },
)

/** 支持空间音频的原生播放配置提供的设置行。 / Rows for native playback profiles that support spatial audio. */
private val spatialRows: List<SettingsRow> = listOf(
    switchRow(
        id = "playback.spatial-audio",
        order = 30,
        icon = Res.drawable.ic_material_equalizer,
        title = Res.string.spatial_audio,
        description = Res.string.spatial_audio_info,
        checked = { SettingsController.EnableSpatialAudio },
        onCheckedChange = {
            SettingsController.EnableSpatialAudio = it
            PlayerManager.spatialAudio?.setEnableSpatial(it)
        },
    ),
    SettingsRow("playback.spatial-width", 31) {
        ItemSlider(
            text = { Text(text = stringResource(Res.string.spatial_width)) },
            subText = {
                Text(text = stringResource(Res.string.spatial_width_value, SettingsController.SpatialWidth.toString()))
            },
            value = SettingsController.SpatialWidth,
            onValueChange = {
                val width = (it * 100f).roundToInt() / 100f
                SettingsController.SpatialWidth = width
                PlayerManager.spatialAudio?.setWidth(width)
            },
            valueRange = 0.5f..2f,
            enabled = SettingsController.EnableSpatialAudio,
        )
    },
)

/** 原生平台共用的「与其他 App 同时播放」设置行。 / Shared co-playback setting row for native platforms. */
internal val AllowConcurrentPlaybackSettingRow: SettingsRow = switchRow(
    id = "playback.audio-focus",
    order = 10,
    icon = Res.drawable.ic_material_pause,
    title = Res.string.is_playing_with_other_apps,
    checked = { SettingsController.EnableIsPlayingWithOtherApps },
    onCheckedChange = { SettingsController.EnableIsPlayingWithOtherApps = it },
)

/** 按后端能力与平台附加项组装播放设置行，统一按 order 排序。 / Assembles playback rows from backend capabilities and platform extras, sorted by order. */
internal fun playbackSettingRows(
    supportsCrossfade: Boolean,
    supportsSpatial: Boolean,
    extra: List<SettingsRow> = emptyList(),
): List<SettingsRow> = buildList<SettingsRow> {
    addAll(StarCommonPlaybackSettingRows)
    if (supportsCrossfade) addAll(crossfadeRows)
    if (supportsSpatial) addAll(spatialRows)
    addAll(extra)
}.sortedBy { it.order }

/** 音频页独占的 DSP 设置行：按后端能力提供均衡器入口之外的空间音频与交叉淡化控制。 / DSP rows shown on the audio page. */
internal fun audioEffectSettingRows(
    supportsCrossfade: Boolean,
    supportsSpatial: Boolean,
): List<SettingsRow> = buildList<SettingsRow> {
    if (supportsCrossfade) addAll(crossfadeRows)
    if (supportsSpatial) addAll(spatialRows)
}.sortedBy { it.order }

/** 共用设置开关的外观，功能仍由调用者决定。 / Shares the setting-switch appearance while callers supply the behavior. */
internal fun switchRow(
    id: String,
    order: Int,
    icon: DrawableResource,
    title: StringResource,
    description: StringResource? = null,
    checked: () -> Boolean,
    onCheckedChange: (Boolean) -> Unit,
): SettingsRow = SettingsRow(id, order) {
    ItemSwitcher(
        icon = { Icon(imageVector = vectorResource(icon), contentDescription = null) },
        text = { Text(text = stringResource(title)) },
        subText = { if (description != null) Text(text = stringResource(description)) },
        checked = checked(),
        onCheckedChange = onCheckedChange,
    )
}
