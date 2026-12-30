package com.zxhhyj.music.ui.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.sample_rate_auto
import com.zxhhyj.music.resources.sample_rate_info
import com.zxhhyj.music.resources.sample_rate_short
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.screen.audio.formatSampleRate
import org.jetbrains.compose.resources.stringResource

/** 输出采样率可选项（Hz）；0 表示自动跟随音源。 / Selectable output sample rates in Hz; 0 means auto. */
internal val OutputSampleRateOptions: List<Int> = listOf(
    0,
    44_100,
    48_000,
    88_200,
    96_000,
    176_400,
    192_000,
)

@Composable
internal fun OutputSampleRateSheet() {
    val overlayActions = LocalOverlayActions.current
    val current = SettingsController.OutputSampleRate.takeIf { it in OutputSampleRateOptions } ?: 0
    val supportedRates = remember {
        PlayerManager.audioPipelineInfo()?.output?.supportedSampleRates.orEmpty().toSet()
    }
    MusicChoiceSheet(
        title = stringResource(Res.string.sample_rate_short),
        options = OutputSampleRateOptions,
        selected = current,
        label = { if (it == 0) stringResource(Res.string.sample_rate_auto) else formatSampleRate(it) },
        enabled = { it == 0 || supportedRates.isEmpty() || it in supportedRates },
        note = stringResource(Res.string.sample_rate_info),
    ) { rate ->
        if (SettingsController.OutputSampleRate != rate) {
            SettingsController.OutputSampleRate = rate
            PlayerManager.reconfigureOutput()
        }
        overlayActions.dismissSheet()
    }
}
