package com.zxhhyj.music.ui.screen.audio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.audio_output_backend
import com.zxhhyj.music.resources.audio_output_browser_codecs_hint
import com.zxhhyj.music.resources.audio_output_browser_managed
import com.zxhhyj.music.resources.audio_output_buffer
import com.zxhhyj.music.resources.audio_output_buffer_value
import com.zxhhyj.music.resources.audio_output_channels_count
import com.zxhhyj.music.resources.audio_output_channels_mono
import com.zxhhyj.music.resources.audio_output_channels_stereo
import com.zxhhyj.music.resources.audio_output_decoder_available
import com.zxhhyj.music.resources.audio_output_decoder_backend
import com.zxhhyj.music.resources.audio_output_decoder_status
import com.zxhhyj.music.resources.audio_output_decoder_unavailable
import com.zxhhyj.music.resources.audio_output_device
import com.zxhhyj.music.resources.audio_output_device_bluetooth
import com.zxhhyj.music.resources.audio_output_device_hdmi
import com.zxhhyj.music.resources.audio_output_device_idle
import com.zxhhyj.music.resources.audio_output_device_named
import com.zxhhyj.music.resources.audio_output_device_other
import com.zxhhyj.music.resources.audio_output_device_sample_rate
import com.zxhhyj.music.resources.audio_output_device_speaker
import com.zxhhyj.music.resources.audio_output_device_usb
import com.zxhhyj.music.resources.audio_output_device_wired
import com.zxhhyj.music.resources.audio_output_format_f32
import com.zxhhyj.music.resources.audio_output_format_pcm16
import com.zxhhyj.music.resources.audio_output_info
import com.zxhhyj.music.resources.audio_path
import com.zxhhyj.music.resources.pure_playback
import com.zxhhyj.music.resources.audio_path_source
import com.zxhhyj.music.resources.audio_path_stream
import com.zxhhyj.music.resources.audio_path_rate
import com.zxhhyj.music.resources.audio_path_unchanged
import com.zxhhyj.music.resources.audio_path_direct
import com.zxhhyj.music.resources.audio_path_system
import com.zxhhyj.music.resources.audio_path_spatial_device
import com.zxhhyj.music.resources.audio_path_spatial_switch
import com.zxhhyj.music.resources.audio_path_spatial_format
import com.zxhhyj.music.resources.audio_path_no_spatial
import com.zxhhyj.music.resources.audio_path_effects
import com.zxhhyj.music.resources.audio_path_default
import com.zxhhyj.music.resources.audio_path_supported
import com.zxhhyj.music.resources.audio_path_unsupported
import com.zxhhyj.music.resources.audio_path_on
import com.zxhhyj.music.resources.audio_path_note
import com.zxhhyj.music.resources.audio_path_idle
import com.zxhhyj.music.resources.audio_path_preferred
import com.zxhhyj.music.resources.audio_path_configured
import com.zxhhyj.music.resources.audio_path_rate_list
import com.zxhhyj.music.resources.offed
import com.zxhhyj.music.resources.audio_output_sample_format
import com.zxhhyj.music.resources.audio_output_section_decoder
import com.zxhhyj.music.resources.audio_output_section_output
import com.zxhhyj.music.resources.audio_output_supported_codecs
import com.zxhhyj.music.resources.audio_output_supported_containers
import com.zxhhyj.music.resources.audio_output_unsupported
import com.zxhhyj.music.resources.channels
import com.zxhhyj.music.resources.sample_rate
import com.zxhhyj.music.resources.sample_rate_auto
import com.zxhhyj.music.resources.unknown
import com.zxhhyj.music.ui.component.InfoRow
import com.zxhhyj.music.ui.component.MusicListPage
import com.zxhhyj.sae.platform.audio.AudioDecoderInfo
import com.zxhhyj.sae.platform.audio.AudioOutputDevice
import com.zxhhyj.sae.platform.audio.AudioOutputDeviceType
import com.zxhhyj.sae.platform.audio.AudioOutputInfo
import com.zxhhyj.sae.platform.audio.AudioPipelineInfo
import com.zxhhyj.sae.platform.audio.AudioSourceInfo
import com.zxhhyj.sae.platform.audio.PcmEncoding
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemTint
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** 输出路由、曲目切换都可能随时发生，页面可见期间按此间隔刷新快照。 / Snapshot refresh interval while visible. */
private const val REFRESH_INTERVAL_MS = 1_000L

/**
 * 音频输出信息页：展示送往输出设备的 PCM 参数，以及解码后端支持的编码与封装。
 * 数据来自播放引擎的只读快照；平台拿不到的值显示为「未知」，不做猜测。
 * 版式与「音频」页一致：分组标题与卡片内文字左对齐，参数用单行键值行，说明文字跟在分组卡片下方。
 *
 * Audio output info: the PCM parameters handed to the output device and the codecs/containers the decoder
 * backend supports. Values come from a read-only engine snapshot; anything the
 * platform cannot report is shown as unknown rather than guessed. The layout matches the audio page: section titles
 * align with the card text, parameters are single-line key/value rows, and notes sit below each card.
 */
@Composable
internal fun AudioOutputScreen() {
    var loaded by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<AudioPipelineInfo?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            info = withContext(Dispatchers.Default) { runCatching { PlayerManager.audioPipelineInfo() }.getOrNull() }
            loaded = true
            delay(REFRESH_INTERVAL_MS)
        }
    }

    val nativePath = PlayerManager.capabilities.purePlayback
    MusicListPage(stringResource(if (nativePath) Res.string.audio_path else Res.string.audio_output_info)) {
        val snapshot = info
        val output = snapshot?.output
        val decoder = snapshot?.decoder
        // 浏览器等托管输出不提供 PCM 格式；此时编码列表是浏览器的探测结果。
        // Managed outputs (browser) expose no PCM format; their codec list comes from a browser probe.
        val managedOutput = output != null && output.encoding == null
        when {
            !loaded -> Unit
            output == null && decoder == null -> {
                item(key = "unsupported-gap") { ItemSpacer() }
                item(key = "unsupported") {
                    RoundColumn {
                        ItemTint { Text(text = stringResource(Res.string.audio_output_unsupported)) }
                    }
                }
            }
            else -> {
                if (nativePath) {
                    item(key = "path") { PlaybackSection(snapshot) }
                }
                if (output != null) {
                    item(key = "output") { OutputSection(output) }
                    if (output.directPlaybackSupported != null || output.spatialization != null ||
                        output.systemEffectsDisabled != null
                    ) {
                        item(key = "system") { SystemAudioSection(output) }
                    }
                }
                if (decoder != null) {
                    item(key = "decoder") { DecoderSection(decoder) }
                    if (managedOutput && decoder.codecs.isNotEmpty()) {
                        item(key = "decoder-note") { SectionNote(stringResource(Res.string.audio_output_browser_codecs_hint)) }
                    }
                }
            }
        }
        // 首个快照到达前列表保持为空：否则先出现的底部留白会被 LazyColumn 当作锚点，插入内容后页面停在底部。
        // Keep the list empty until the first snapshot; otherwise the bottom gap becomes the scroll anchor.
        if (loaded) item(key = "bottom-gap") { ItemSpacer() }
    }
}

internal fun sourceSummary(source: AudioSourceInfo): String = listOfNotNull(
    source.codec?.uppercase(),
    source.bitsPerSample?.let { "$it bit" },
    source.sampleRate?.let(::formatSampleRate),
).joinToString(" · ")

@Composable
private fun PlaybackSection(info: AudioPipelineInfo) {
    val source = info.source
    val output = info.output
    InfoSection(stringResource(Res.string.audio_path_stream)) {
        InfoRow(stringResource(Res.string.pure_playback), switchLabel(info.purePlayback))
        if (source != null) {
            ItemDivider()
            val summary = sourceSummary(source)
            val channelLabel = source.channels?.let { channelsLabel(it) }
            InfoRow(
                stringResource(Res.string.audio_path_source),
                listOfNotNull(summary.takeIf { it.isNotEmpty() }, channelLabel).joinToString(" · ")
                    .ifEmpty { stringResource(Res.string.unknown) },
            )
            val rate = source.sampleRate
            val target = output?.takeIf { it.streamActive }?.sampleRate
            if (rate != null && target != null) {
                ItemDivider()
                InfoRow(
                    stringResource(Res.string.audio_path_rate),
                    if (rate == target) stringResource(Res.string.audio_path_unchanged)
                    else "${formatSampleRate(rate)} → ${formatSampleRate(target)}",
                )
            }
        }
    }
    if (output?.streamActive != true) SectionNote(stringResource(Res.string.audio_path_idle))
}

@Composable
private fun switchLabel(enabled: Boolean?): String = stringResource(
    when (enabled) {
        true -> Res.string.audio_path_on
        false -> Res.string.offed
        null -> Res.string.unknown
    },
)

@Composable
private fun supportLabel(supported: Boolean): String = stringResource(
    if (supported) Res.string.audio_path_supported else Res.string.audio_path_unsupported,
)

@Composable
private fun SystemAudioSection(output: AudioOutputInfo) {
    val spatial = output.spatialization
    val rows = listOfNotNull(
        output.directPlaybackSupported?.let { Res.string.audio_path_direct to supportLabel(it) },
        output.systemEffectsDisabled?.let {
            Res.string.audio_path_effects to stringResource(if (it) Res.string.offed else Res.string.audio_path_default)
        },
        spatial?.deviceSupported?.let { available ->
            Res.string.audio_path_spatial_device to stringResource(
                if (available) Res.string.audio_output_decoder_available else Res.string.audio_output_decoder_unavailable,
            )
        },
        spatial?.enabled?.let { Res.string.audio_path_spatial_switch to switchLabel(it) },
        if (spatial?.excludedByApp == true) {
            Res.string.audio_path_spatial_format to stringResource(Res.string.audio_path_no_spatial)
        } else spatial?.formatSupported?.let { Res.string.audio_path_spatial_format to supportLabel(it) },
    )
    if (rows.isEmpty()) return
    InfoSection(stringResource(Res.string.audio_path_system)) {
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) ItemDivider()
            InfoRow(stringResource(label), value)
        }
    }
    SectionNote(stringResource(Res.string.audio_path_note))
}

@Composable
private fun OutputSection(output: AudioOutputInfo) {
    val managed = output.encoding == null
    val fallback = if (managed) stringResource(Res.string.audio_output_browser_managed) else stringResource(Res.string.unknown)
    InfoSection(title = stringResource(Res.string.audio_output_section_output)) {
        InfoRow(stringResource(Res.string.audio_output_backend), output.backend)
        ItemDivider()
        InfoRow(
            stringResource(if (output.preferredDevice) Res.string.audio_path_preferred else Res.string.audio_output_device),
            output.device?.let { deviceLabel(it) } ?: if (output.streamActive || managed) {
                fallback
            } else {
                stringResource(Res.string.audio_output_device_idle)
            },
        )
        ItemDivider()
        InfoRow(
            stringResource(if (output.streamActive || managed) Res.string.sample_rate else Res.string.audio_path_configured),
            output.sampleRate?.let(::formatSampleRate)
                ?: if (managed || output.streamActive) fallback else stringResource(Res.string.sample_rate_auto),
        )
        ItemDivider()
        InfoRow(stringResource(Res.string.channels), output.channels?.let { channelsLabel(it) } ?: fallback)
        ItemDivider()
        InfoRow(
            stringResource(Res.string.audio_output_sample_format),
            when (output.encoding) {
                PcmEncoding.Pcm16 -> stringResource(Res.string.audio_output_format_pcm16)
                PcmEncoding.Float32 -> stringResource(Res.string.audio_output_format_f32)
                null -> fallback
            },
        )
        val bufferFrames = output.bufferFrames
        val sampleRate = output.sampleRate
        if (bufferFrames != null && sampleRate != null && sampleRate > 0) {
            ItemDivider()
            InfoRow(
                stringResource(Res.string.audio_output_buffer),
                stringResource(Res.string.audio_output_buffer_value, bufferFrames, (bufferFrames * 1000L / sampleRate).toInt()),
            )
        }
        if (output.preferredDevice && output.supportedSampleRates.isNotEmpty()) {
            ItemDivider()
            InfoRow(
                stringResource(Res.string.audio_path_rate_list),
                output.supportedSampleRates.joinToString(" · ", transform = ::formatSampleRate),
            )
        }
        output.deviceSampleRate?.let { native ->
            ItemDivider()
            InfoRow(stringResource(Res.string.audio_output_device_sample_rate), formatSampleRate(native))
        }
    }
}

@Composable
private fun DecoderSection(decoder: AudioDecoderInfo) {
    InfoSection(title = stringResource(Res.string.audio_output_section_decoder)) {
        InfoRow(
            stringResource(Res.string.audio_output_decoder_backend),
            listOfNotNull(decoder.backend, decoder.version).joinToString(" "),
        )
        ItemDivider()
        InfoRow(
            stringResource(Res.string.audio_output_decoder_status),
            if (decoder.available) {
                stringResource(Res.string.audio_output_decoder_available)
            } else {
                listOfNotNull(stringResource(Res.string.audio_output_decoder_unavailable), decoder.unavailableReason)
                    .joinToString(" · ")
            },
        )
        if (decoder.codecs.isNotEmpty()) {
            ItemDivider()
            ListItem(stringResource(Res.string.audio_output_supported_codecs), decoder.codecs.joinToString(" · "))
        }
        if (decoder.containers.isNotEmpty()) {
            ItemDivider()
            ListItem(stringResource(Res.string.audio_output_supported_containers), decoder.containers.joinToString(" · "))
        }
    }
}

/** 分组：标题与卡片内文字左对齐（同「音频」页的分组标题），下方一张圆角卡片。 / Section title aligned with card text, then one card. */
@Composable
private fun InfoSection(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = adaptiveContentHorizontalPadding)
                .padding(horizontal = StarTheme.spacing.lg)
                .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.sm),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        RoundColumn { content() }
    }
}

/** 长列表（编码、封装）用标题 + 副标题的标准 `Item`，允许换行。 / Long lists use the standard two-line `Item`. */
@Composable
private fun ListItem(title: String, values: String) {
    Item(
        text = { Text(text = title) },
        subText = { Text(text = values) },
        onClick = {},
    )
}

/** 分组卡片下方的说明，与卡片内文字左对齐（同「音频」页）。 / Note below a card, aligned with the card's text. */
@Composable
private fun SectionNote(text: String) {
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
private fun deviceLabel(device: AudioOutputDevice): String {
    val type = when (device.type) {
        AudioOutputDeviceType.Speaker -> stringResource(Res.string.audio_output_device_speaker)
        AudioOutputDeviceType.WiredHeadphones -> stringResource(Res.string.audio_output_device_wired)
        AudioOutputDeviceType.Bluetooth -> stringResource(Res.string.audio_output_device_bluetooth)
        AudioOutputDeviceType.Usb -> stringResource(Res.string.audio_output_device_usb)
        AudioOutputDeviceType.Hdmi -> stringResource(Res.string.audio_output_device_hdmi)
        AudioOutputDeviceType.Other -> stringResource(Res.string.audio_output_device_other)
    }
    val name = device.name
    return if (name == null || device.type == AudioOutputDeviceType.Speaker) type
    else stringResource(Res.string.audio_output_device_named, type, name)
}

@Composable
private fun channelsLabel(channels: Int): String = when (channels) {
    1 -> stringResource(Res.string.audio_output_channels_mono)
    2 -> stringResource(Res.string.audio_output_channels_stereo)
    else -> stringResource(Res.string.audio_output_channels_count, channels)
}

/** 44100 → 44.1 kHz，48000 → 48 kHz，22050 → 22.05 kHz。 */
internal fun formatSampleRate(hz: Int): String {
    if (hz < 1_000) return "$hz Hz"
    val fraction = (hz % 1_000).toString().padStart(3, '0').trimEnd('0')
    return if (fraction.isEmpty()) "${hz / 1_000} kHz" else "${hz / 1_000}.$fraction kHz"
}
