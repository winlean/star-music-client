package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.sample_rate_auto
import com.zxhhyj.music.resources.sample_rate_info
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.screen.audio.formatSampleRate
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemCheckbox
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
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
    MusicLazyColumn(modifier = Modifier.fillMaxWidth()) {
        item(key = "top-gap") { ItemSpacer() }
        item(key = "options") {
            RoundColumn {
                OutputSampleRateOptions.forEachIndexed { index, rate ->
                    val label = if (rate == 0) stringResource(Res.string.sample_rate_auto) else formatSampleRate(rate)
                    val supported = rate == 0 || supportedRates.isEmpty() || rate in supportedRates
                    if (supported) {
                        ItemCheckbox(
                            text = { Text(text = label) },
                            subText = {},
                            checked = current == rate,
                            onCheckedChange = {
                                if (SettingsController.OutputSampleRate != rate) {
                                    SettingsController.OutputSampleRate = rate
                                    PlayerManager.reconfigureOutput()
                                }
                                overlayActions.dismissSheet()
                            },
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.sizes.itemVerticalPadding),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                color = StarTheme.colors.onSurfaceDisabled,
                                style = StarTheme.typography.body,
                            )
                        }
                    }
                    if (index != OutputSampleRateOptions.lastIndex) {
                        ItemDivider()
                    }
                }
            }
        }
        item(key = "note") {
            Text(
                text = stringResource(Res.string.sample_rate_info),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = adaptiveContentHorizontalPadding)
                    .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.sm),
                color = StarTheme.colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
            )
        }
        item(key = "bottom-gap") { ItemSpacer() }
    }
}
