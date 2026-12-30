package com.zxhhyj.music.ui.sheet

import androidx.compose.runtime.Composable
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.resampler_quality
import com.zxhhyj.music.resources.resampler_quality_info
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.screen.audio.resamplerQualityLabel
import com.zxhhyj.sae.platform.audio.ResamplerQuality
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ResamplerQualitySheet() {
    val overlayActions = LocalOverlayActions.current
    val current = ResamplerQuality.fromId(SettingsController.ResamplerQuality)
    MusicChoiceSheet(
        title = stringResource(Res.string.resampler_quality),
        options = ResamplerQuality.entries,
        selected = current,
        label = { resamplerQualityLabel(it) },
        enabled = { PlayerManager.capabilities.resamplerQuality },
        note = stringResource(Res.string.resampler_quality_info),
    ) { quality ->
        if (SettingsController.ResamplerQuality != quality.id) {
            SettingsController.ResamplerQuality = quality.id
            PlayerManager.reconfigureOutput()
        }
        overlayActions.dismissSheet()
    }
}
