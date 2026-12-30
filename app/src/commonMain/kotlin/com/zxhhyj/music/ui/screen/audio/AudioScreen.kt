package com.zxhhyj.music.ui.screen.audio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.audio_effects_section
import com.zxhhyj.music.resources.audio_output
import com.zxhhyj.music.resources.audio_path
import com.zxhhyj.music.resources.audio_path_summary
import com.zxhhyj.music.resources.pure_playback
import com.zxhhyj.music.resources.pure_playback_note
import com.zxhhyj.music.resources.audio_output_info
import com.zxhhyj.music.resources.audio_output_info_summary
import com.zxhhyj.music.resources.current_gain
import com.zxhhyj.music.resources.eq
import com.zxhhyj.music.resources.eq_active
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_equalizer
import com.zxhhyj.music.resources.ic_material_remove
import com.zxhhyj.music.resources.ic_material_speaker
import com.zxhhyj.music.resources.mute
import com.zxhhyj.music.resources.muted
import com.zxhhyj.music.resources.offed
import com.zxhhyj.music.resources.playback_audio
import com.zxhhyj.music.resources.playback_behavior
import com.zxhhyj.music.resources.playback_speed
import com.zxhhyj.music.resources.resampler_quality
import com.zxhhyj.music.resources.resampler_quality_linear
import com.zxhhyj.music.resources.resampler_quality_sinc_16
import com.zxhhyj.music.resources.resampler_quality_sinc_32
import com.zxhhyj.music.resources.resampler_quality_sinc_8
import com.zxhhyj.music.resources.sample_rate_auto
import com.zxhhyj.music.resources.sample_rate_short
import com.zxhhyj.music.resources.sound_controls
import com.zxhhyj.music.resources.unavailable_audio_options
import com.zxhhyj.music.resources.volume
import com.zxhhyj.music.resources.volume_balance
import com.zxhhyj.music.resources.volume_balance_info
import com.zxhhyj.music.resources.volume_balance_no_tag
import com.zxhhyj.music.resources.volume_value
import com.zxhhyj.music.ui.component.MusicListPage
import com.zxhhyj.music.ui.feature.SettingsRow
import com.zxhhyj.music.ui.feature.SettingsRows
import com.zxhhyj.music.ui.feature.audioEffectSettingRows
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.screen.settings.SettingsRowSection
import com.zxhhyj.sae.platform.audio.ResamplerQuality
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSlider
import com.zxhhyj.ui.basic.item.ItemSwitcher
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun AudioScreen(
    playbackRows: List<SettingsRow>,
    onOpenOutputInfo: () -> Unit,
) {
    val capabilities = PlayerManager.capabilities
    val pure = capabilities.purePlayback && SettingsController.PurePlayback
    val showSpeed = capabilities.tempo && !pure
    val equalizer = PlayerManager.equalizer
    val overlayActions = LocalOverlayActions.current
    val currentSong by PlayerManager.currentSong.collectAsState()
    val paused by PlayerManager.pause.collectAsState()
    val playbackSpeed = SettingsController.PlaybackSpeed.coerceIn(0.5f, 4f)
    val playbackVolume = SettingsController.PlaybackVolume.coerceIn(0f, 1f)
    val playbackMuted = SettingsController.PlaybackMuted
    val selectedResampler = ResamplerQuality.fromId(SettingsController.ResamplerQuality)
    val effectRows: List<SettingsRow> = audioEffectSettingRows(
        supportsCrossfade = capabilities.crossfade,
        supportsSpatial = capabilities.spatial,
    )
    var replayGainDb by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(currentSong, paused, capabilities.volumeBalance, pure) {
        if (pure) return@LaunchedEffect
        replayGainDb = if (capabilities.volumeBalance) PlayerManager.activeReplayGainDb() else null
        if (capabilities.volumeBalance && currentSong != null && replayGainDb == null) {
            repeat(20) {
                delay(150L)
                replayGainDb = PlayerManager.activeReplayGainDb()
                if (replayGainDb != null) return@LaunchedEffect
            }
            repeat(54) {
                delay(500L)
                replayGainDb = PlayerManager.activeReplayGainDb()
                if (replayGainDb != null) return@LaunchedEffect
            }
        }
    }

    val unavailable = buildList {
        if (!capabilities.tempo) add(Res.string.playback_speed)
        if (equalizer == null) add(Res.string.eq)
        if (!capabilities.volumeBalance) add(Res.string.volume_balance)
        if (!capabilities.outputSampleRate) add(Res.string.sample_rate_short)
        if (!capabilities.resamplerQuality) add(Res.string.resampler_quality)
    }
    MusicListPage(stringResource(Res.string.playback_audio), extraBottom = StarTheme.spacing.lg) {
        item(key = "playback") {
            SettingsRowSection(stringResource(Res.string.playback_behavior)) {
                SettingsRows(playbackRows)
            }
        }
        if (showSpeed || capabilities.volumeControl || capabilities.purePlayback) {
            item(key = "sound") {
                SettingsRowSection(stringResource(Res.string.sound_controls)) {
                    if (capabilities.purePlayback) {
                        ItemSwitcher(
                            text = { Text(stringResource(Res.string.pure_playback)) },
                            subText = { Text(stringResource(Res.string.pure_playback_note)) },
                            checked = pure,
                            onCheckedChange = { enabled ->
                                if (SettingsController.PurePlayback != enabled) {
                                    SettingsController.PurePlayback = enabled
                                    PlayerManager.reconfigureOutput()
                                }
                            },
                        )
                        if (showSpeed || capabilities.volumeControl) ItemDivider()
                    }
                    if (showSpeed) {
                        ItemSlider(
                            text = { Text(text = stringResource(Res.string.playback_speed)) },
                            subText = { Text(text = formatPlaybackSpeed(playbackSpeed)) },
                            value = playbackSpeed,
                            onValueChange = { value ->
                                SettingsController.PlaybackSpeed = ((value * 20f).roundToInt() / 20f).coerceIn(0.5f, 4f)
                            },
                            valueRange = 0.5f..4f,
                        )
                        SpeedScaleLabels(
                            enabled = playbackSpeed != 1f,
                            onReset = { SettingsController.PlaybackSpeed = 1.0f },
                        )
                    }
                    if (capabilities.volumeControl) {
                        if (showSpeed) ItemDivider()
                        ItemSwitcher(
                            text = { Text(text = stringResource(Res.string.mute)) },
                            subText = {},
                            checked = playbackMuted,
                            onCheckedChange = { SettingsController.PlaybackMuted = it },
                        )
                        ItemDivider()
                        ItemSlider(
                            text = { Text(text = stringResource(Res.string.volume)) },
                            subText = {
                                Text(
                                    text = if (playbackMuted) {
                                        stringResource(Res.string.muted)
                                    } else {
                                        stringResource(Res.string.volume_value, (playbackVolume * 100f).roundToInt())
                                    },
                                )
                            },
                            value = playbackVolume,
                            onValueChange = { value ->
                                val stepped = ((value * 20f).roundToInt() / 20f).coerceIn(0f, 1f)
                                SettingsController.PlaybackVolume = stepped
                                if (stepped > 0f && playbackMuted) {
                                    SettingsController.PlaybackMuted = false
                                }
                            },
                            valueRange = 0f..1f,
                        )
                    }
                }
            }
        }
        if (!pure && (equalizer != null || effectRows.isNotEmpty() || capabilities.volumeBalance)) {
            item(key = "effects") {
                SettingsRowSection(stringResource(Res.string.audio_effects_section)) {
                    if (equalizer != null) {
                        ItemArrowRight(
                            icon = { Icon(vectorResource(Res.drawable.ic_material_equalizer), null) },
                            text = { Text(stringResource(Res.string.eq)) },
                            subText = {
                                Text(stringResource(if (SettingsController.EnableEqualizer) Res.string.eq_active else Res.string.offed))
                            },
                            onClick = { overlayActions.showSheet(SheetDestination.Equalizer) },
                        )
                        if (effectRows.isNotEmpty()) ItemDivider()
                    }
                    SettingsRows(effectRows)
                    if (capabilities.volumeBalance) {
                        if (effectRows.isNotEmpty() || equalizer != null) ItemDivider()
                        ItemSwitcher(
                            text = { Text(stringResource(Res.string.volume_balance)) },
                            subText = { Text(stringResource(Res.string.volume_balance_info)) },
                            checked = SettingsController.EnableVolumeBalance,
                            onCheckedChange = { SettingsController.EnableVolumeBalance = it },
                        )
                        ItemDivider()
                        AudioValueRow(
                            title = stringResource(Res.string.current_gain),
                            value = when {
                                currentSong == null -> "—"
                                replayGainDb != null -> formatGainDb(replayGainDb!!)
                                else -> stringResource(Res.string.volume_balance_no_tag)
                            },
                        )
                    }
                }
            }
        }
        item(key = "output") {
            SettingsRowSection(stringResource(Res.string.audio_output)) {
                ItemArrowRight(
                    icon = { Icon(vectorResource(Res.drawable.ic_material_speaker), null) },
                    text = {
                        Text(stringResource(if (capabilities.purePlayback) Res.string.audio_path else Res.string.audio_output_info))
                    },
                    subText = {
                        Text(stringResource(if (capabilities.purePlayback) Res.string.audio_path_summary else Res.string.audio_output_info_summary))
                    },
                    onClick = onOpenOutputInfo,
                )
                if (capabilities.outputSampleRate && !pure) {
                    ItemDivider()
                    val rate = SettingsController.OutputSampleRate.takeIf { it > 0 }?.let(::formatSampleRate)
                        ?: stringResource(Res.string.sample_rate_auto)
                    ItemArrowRight(
                        text = { Text(stringResource(Res.string.sample_rate_short)) },
                        subText = { Text(rate) },
                        onClick = { overlayActions.showSheet(SheetDestination.OutputSampleRate) },
                    )
                }
                if (capabilities.resamplerQuality && !pure) {
                    ItemDivider()
                    ItemArrowRight(
                        text = { Text(stringResource(Res.string.resampler_quality)) },
                        subText = { Text(resamplerQualityLabel(selectedResampler)) },
                        onClick = { overlayActions.showSheet(SheetDestination.ResamplerQuality) },
                    )
                }
            }
        }
        if (unavailable.isNotEmpty()) {
            item(key = "unsupported") {
                var expanded by rememberSaveable { mutableStateOf(false) }
                val title = stringResource(Res.string.unavailable_audio_options)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = adaptiveContentHorizontalPadding)
                        .semantics {
                            if (expanded) collapse { expanded = false; true }
                            else expand { expanded = true; true }
                        }
                        .clickable { expanded = !expanded }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.md),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            modifier = Modifier.weight(1f),
                            style = StarTheme.typography.caption,
                            color = StarTheme.colors.onSurfaceVariant,
                        )
                        Icon(
                            imageVector = vectorResource(
                                if (expanded) Res.drawable.ic_material_remove else Res.drawable.ic_material_add,
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(StarTheme.sizes.iconSmall),
                            tint = StarTheme.colors.onSurfaceVariant,
                        )
                    }
                    if (expanded) {
                        val labels = unavailable.map { stringResource(it) }
                        Text(
                            text = labels.joinToString(" · "),
                            style = StarTheme.typography.body,
                            color = StarTheme.colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioValueRow(
    title: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.sizes.itemVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = StarTheme.colors.onSurface,
            style = StarTheme.typography.body,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(StarTheme.spacing.md))
        Text(
            text = value,
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.body,
        )
    }
}

@Composable
internal fun resamplerQualityLabel(quality: ResamplerQuality): String = when (quality) {
    ResamplerQuality.LINEAR -> stringResource(Res.string.resampler_quality_linear)
    ResamplerQuality.SINC_8 -> stringResource(Res.string.resampler_quality_sinc_8)
    ResamplerQuality.SINC_16 -> stringResource(Res.string.resampler_quality_sinc_16)
    ResamplerQuality.SINC_32 -> stringResource(Res.string.resampler_quality_sinc_32)
}

private const val SPEED_MIN = 0.5f
private const val SPEED_MAX = 4.0f
private const val SPEED_DEFAULT = 1.0f
private const val SPEED_DEFAULT_FRACTION = (SPEED_DEFAULT - SPEED_MIN) / (SPEED_MAX - SPEED_MIN)

/** 按真实线性滑块位置对齐 1.00× 刻度，并在窄屏上避免与 0.5× 重叠。 */
@Composable
private fun SpeedScaleLabels(
    enabled: Boolean,
    onReset: () -> Unit,
) {
    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StarTheme.spacing.lg)
            .padding(bottom = StarTheme.spacing.sm),
        content = {
            Text(text = "0.5×", color = StarTheme.colors.onSurfaceVariant, style = StarTheme.typography.caption)
            Text(
                text = "1.00×",
                color = if (enabled) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
                modifier = Modifier.clickable(enabled = enabled, onClick = onReset),
            )
            Text(text = "4.0×", color = StarTheme.colors.onSurfaceVariant, style = StarTheme.typography.caption)
        },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0)
        val left = measurables[0].measure(childConstraints)
        val mid = measurables[1].measure(childConstraints)
        val right = measurables[2].measure(childConstraints)
        val height = maxOf(left.height, mid.height, right.height)
        val width = constraints.maxWidth
        val thumbRadiusPx = 10.dp.roundToPx()
        val minGapPx = 8.dp.roundToPx()
        val trackWidth = (width - thumbRadiusPx * 2).coerceAtLeast(0)
        val targetCenterX = thumbRadiusPx + (trackWidth * SPEED_DEFAULT_FRACTION).roundToInt()
        val minMidX = left.width + minGapPx
        val maxMidX = (width - right.width - minGapPx - mid.width).coerceAtLeast(minMidX)
        val midX = (targetCenterX - mid.width / 2).coerceIn(minMidX, maxMidX)
        layout(width, height) {
            left.placeRelative(0, (height - left.height) / 2)
            mid.placeRelative(midX, (height - mid.height) / 2)
            right.placeRelative((width - right.width).coerceAtLeast(0), (height - right.height) / 2)
        }
    }
}

/** 播放速度显示两位小数，例如 1.00×。 / Two decimals for playback speed, for example 1.00×. */
private fun formatPlaybackSpeed(value: Float): String {
    val hundredths = (value * 100f).roundToInt().coerceAtLeast(0)
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}×"
}

private fun formatGainDb(db: Float): String {
    val tenths = (db * 10f).roundToInt()
    val prefix = when {
        tenths > 0 -> "+"
        tenths < 0 -> "-"
        else -> ""
    }
    val absTenths = abs(tenths)
    return "$prefix${absTenths / 10}.${absTenths % 10} dB"
}
