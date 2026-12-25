package com.zxhhyj.music.ui.screen.audio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.audio
import com.zxhhyj.music.resources.audio_engine_unsupported
import com.zxhhyj.music.resources.audio_output_info
import com.zxhhyj.music.resources.audio_output_info_summary
import com.zxhhyj.music.resources.current_gain
import com.zxhhyj.music.resources.eq
import com.zxhhyj.music.resources.ic_material_equalizer
import com.zxhhyj.music.resources.ic_material_speaker
import com.zxhhyj.music.resources.mixer
import com.zxhhyj.music.resources.mute
import com.zxhhyj.music.resources.muted
import com.zxhhyj.music.resources.playback_speed
import com.zxhhyj.music.resources.resampler_quality
import com.zxhhyj.music.resources.resampler_quality_info
import com.zxhhyj.music.resources.resampler_quality_linear
import com.zxhhyj.music.resources.resampler_quality_sinc_16
import com.zxhhyj.music.resources.resampler_quality_sinc_32
import com.zxhhyj.music.resources.resampler_quality_sinc_8
import com.zxhhyj.music.resources.sample_rate
import com.zxhhyj.music.resources.sample_rate_auto
import com.zxhhyj.music.resources.sample_rate_info
import com.zxhhyj.music.resources.volume
import com.zxhhyj.music.resources.volume_balance
import com.zxhhyj.music.resources.volume_balance_info
import com.zxhhyj.music.resources.volume_balance_no_tag
import com.zxhhyj.music.resources.volume_value
import com.zxhhyj.music.ui.feature.SettingsRow
import com.zxhhyj.music.ui.feature.audioEffectSettingRows
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.sae.platform.audio.ResamplerQuality
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSlider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSwitcher
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 音频设置页：参照主流播放器的「音频」页，把播放速度、均衡器、响度与输出选项集中在一处。
 *
 * 只有音频引擎真正提供能力时才允许操作；其余项保留位置并明确标记「当前播放引擎暂不支持」。
 * Audio settings hub: playback speed, equalizer, loudness and output in one place. Controls are enabled only when
 * the audio engine actually provides the capability; the rest stay visible with an explicit unsupported note.
 */
@Composable
internal fun AudioScreen(
    onOpenOutputInfo: () -> Unit,
) {
    val capabilities = PlayerManager.capabilities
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

    LaunchedEffect(currentSong, paused, capabilities.volumeBalance) {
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

    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.audio)) })
        },
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = insets,
        ) {
            item(key = "audio-speed") {
                RoundColumn {
                    ItemSlider(
                        text = { Text(text = stringResource(Res.string.playback_speed)) },
                        subText = { Text(text = formatPlaybackSpeed(playbackSpeed)) },
                        value = playbackSpeed,
                        onValueChange = { value ->
                            SettingsController.PlaybackSpeed = ((value * 20f).roundToInt() / 20f).coerceIn(0.5f, 4f)
                        },
                        valueRange = 0.5f..4f,
                        enabled = capabilities.tempo,
                    )
                    SpeedScaleLabels(
                        enabled = capabilities.tempo && playbackSpeed != 1f,
                        onReset = { SettingsController.PlaybackSpeed = 1.0f },
                    )
                    if (!capabilities.tempo) {
                        UnsupportedHint()
                    }
                }
            }
            item(key = "audio-speed-gap") { ItemSpacer() }

            if (capabilities.volumeControl) {
                item(key = "audio-volume-control") {
                    RoundColumn {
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
                item(key = "audio-volume-control-gap") { ItemSpacer() }
            }

            item(key = "audio-effects") {
                RoundColumn {
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_equalizer),
                                contentDescription = null,
                            )
                        },
                        text = { Text(text = stringResource(Res.string.eq)) },
                        subText = {
                            if (equalizer == null) {
                                Text(text = stringResource(Res.string.audio_engine_unsupported))
                            }
                        },
                        enabled = equalizer != null,
                        onClick = { overlayActions.showSheet(SheetDestination.Equalizer) },
                    )
                    effectRows.forEach { row ->
                        ItemDivider()
                        row.content()
                    }
                }
            }
            item(key = "audio-effects-gap") { ItemSpacer() }

            item(key = "audio-volume-balance") {
                val gainText = when {
                    !capabilities.volumeBalance || currentSong == null -> "—"
                    replayGainDb != null -> formatGainDb(replayGainDb!!)
                    else -> stringResource(Res.string.volume_balance_no_tag)
                }
                RoundColumn {
                    ItemSwitcher(
                        text = { Text(text = stringResource(Res.string.volume_balance)) },
                        subText = {},
                        checked = capabilities.volumeBalance && SettingsController.EnableVolumeBalance,
                        onCheckedChange = { enabled ->
                            SettingsController.EnableVolumeBalance = enabled
                        },
                        enabled = capabilities.volumeBalance,
                    )
                    ItemDivider()
                    AudioValueRow(
                        title = stringResource(Res.string.current_gain),
                        value = gainText,
                        enabled = capabilities.volumeBalance,
                    )
                }
            }
            item(key = "audio-volume-description") {
                AudioDescription(text = stringResource(Res.string.volume_balance_info))
                if (!capabilities.volumeBalance) {
                    UnsupportedHint()
                }
            }
            item(key = "audio-volume-gap") { ItemSpacer() }

            item(key = "audio-output-info") {
                RoundColumn {
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_speaker),
                                contentDescription = null,
                            )
                        },
                        text = { Text(text = stringResource(Res.string.audio_output_info)) },
                        subText = { Text(text = stringResource(Res.string.audio_output_info_summary)) },
                        onClick = onOpenOutputInfo,
                    )
                }
            }
            item(key = "audio-output-info-gap") { ItemSpacer() }

            item(key = "audio-sample-rate") {
                val selectedSampleRate = SettingsController.OutputSampleRate.takeIf { it > 0 }
                val sampleRateLabel = selectedSampleRate?.let(::formatSampleRate)
                    ?: stringResource(Res.string.sample_rate_auto)
                RoundColumn {
                    if (capabilities.outputSampleRate) {
                        ItemArrowRight(
                            text = { Text(text = stringResource(Res.string.sample_rate)) },
                            subText = {},
                            actions = {
                                Text(
                                    text = sampleRateLabel,
                                    color = StarTheme.colors.onSurfaceVariant,
                                    style = StarTheme.typography.body,
                                )
                            },
                            onClick = { overlayActions.showSheet(SheetDestination.OutputSampleRate) },
                        )
                    } else {
                        AudioValueRow(
                            title = stringResource(Res.string.sample_rate),
                            value = sampleRateLabel,
                        )
                    }
                }
            }
            item(key = "audio-sample-rate-description") {
                AudioDescription(text = stringResource(Res.string.sample_rate_info))
                if (!capabilities.outputSampleRate) {
                    UnsupportedHint()
                }
            }
            item(key = "audio-sample-rate-gap") { ItemSpacer() }

            item(key = "audio-mixer-title") {
                AudioSectionTitle(stringResource(Res.string.mixer))
            }
            item(key = "audio-mixer") {
                val qualityLabel = resamplerQualityLabel(selectedResampler)
                RoundColumn {
                    if (capabilities.resamplerQuality) {
                        ItemArrowRight(
                            text = { Text(text = stringResource(Res.string.resampler_quality)) },
                            subText = {},
                            actions = {
                                Text(
                                    text = qualityLabel,
                                    color = StarTheme.colors.onSurfaceVariant,
                                    style = StarTheme.typography.body,
                                )
                            },
                            onClick = { overlayActions.showSheet(SheetDestination.ResamplerQuality) },
                        )
                    } else {
                        AudioValueRow(
                            title = stringResource(Res.string.resampler_quality),
                            value = "—",
                        )
                    }
                }
            }
            item(key = "audio-mixer-description") {
                AudioDescription(text = stringResource(Res.string.resampler_quality_info))
                if (!capabilities.resamplerQuality) {
                    UnsupportedHint()
                }
            }
        }
    }
}

@Composable
private fun AudioValueRow(
    title: String,
    value: String,
    enabled: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.sizes.itemVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = if (enabled) StarTheme.colors.onSurface else StarTheme.colors.onSurfaceDisabled,
            style = StarTheme.typography.body,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(StarTheme.spacing.md))
        Text(
            text = value,
            color = if (enabled) StarTheme.colors.onSurfaceVariant else StarTheme.colors.onSurfaceDisabled,
            style = StarTheme.typography.body,
        )
    }
}

@Composable
private fun AudioDescription(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.xs),
        color = StarTheme.colors.onSurfaceVariant,
        style = StarTheme.typography.caption,
    )
}

@Composable
private fun UnsupportedHint() {
    Text(
        text = stringResource(Res.string.audio_engine_unsupported),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.xs),
        color = StarTheme.colors.onSurfaceVariant,
        style = StarTheme.typography.caption,
    )
}

@Composable
private fun AudioSectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = adaptiveContentHorizontalPadding)
            .padding(horizontal = StarTheme.spacing.lg)
            .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.sm),
        color = StarTheme.colors.onSurfaceVariant,
        style = StarTheme.typography.caption,
    )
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
