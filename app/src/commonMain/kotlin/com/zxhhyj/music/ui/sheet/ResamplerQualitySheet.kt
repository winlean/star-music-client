package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.resampler_quality_info
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions
import com.zxhhyj.music.ui.screen.audio.resamplerQualityLabel
import com.zxhhyj.sae.platform.audio.ResamplerQuality
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemCheckbox
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ResamplerQualitySheet() {
    val overlayActions = LocalOverlayActions.current
    val current = ResamplerQuality.fromId(SettingsController.ResamplerQuality)
    MusicLazyColumn(modifier = Modifier.fillMaxWidth()) {
        item(key = "top-gap") { ItemSpacer() }
        item(key = "options") {
            RoundColumn {
                val supported = PlayerManager.capabilities.resamplerQuality
                ResamplerQuality.entries.forEachIndexed { index, quality ->
                    if (supported) {
                        ItemCheckbox(
                            text = { Text(text = resamplerQualityLabel(quality)) },
                            subText = {},
                            checked = current == quality,
                            onCheckedChange = {
                                if (SettingsController.ResamplerQuality != quality.id) {
                                    SettingsController.ResamplerQuality = quality.id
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
                                text = resamplerQualityLabel(quality),
                                color = StarTheme.colors.onSurfaceDisabled,
                                style = StarTheme.typography.body,
                            )
                        }
                    }
                    if (index != ResamplerQuality.entries.lastIndex) {
                        ItemDivider()
                    }
                }
            }
        }
        item(key = "note") {
            Text(
                text = stringResource(Res.string.resampler_quality_info),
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
