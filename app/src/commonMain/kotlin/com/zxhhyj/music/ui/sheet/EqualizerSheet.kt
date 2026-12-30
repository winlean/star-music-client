package com.zxhhyj.music.ui.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.eq
import com.zxhhyj.music.resources.eq_active
import com.zxhhyj.music.resources.eq_bypass
import com.zxhhyj.music.resources.eq_hint
import com.zxhhyj.music.resources.eq_less
import com.zxhhyj.music.resources.eq_more
import com.zxhhyj.music.resources.eq_no_bands
import com.zxhhyj.music.resources.eq_reset_band
import com.zxhhyj.music.resources.eq_restore
import com.zxhhyj.music.resources.eq_toggle
import com.zxhhyj.music.resources.ic_material_add
import com.zxhhyj.music.resources.ic_material_remove
import com.zxhhyj.sae.platform.Equalizer
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.AppSwitch
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.StarSegmentedControl
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun EqualizerSheet(equalizer: Equalizer) {
    val tuning = remember(equalizer) {
        EqualizerTuning(equalizer, SettingsController.EqualizerConfig, SettingsController.CustomEqualizerConfig) { active, custom ->
            SettingsController.EqualizerConfig = active
            if (!custom.contentEquals(SettingsController.CustomEqualizerConfig)) {
                SettingsController.CustomEqualizerConfig = custom
            }
        }
    }
    val enabled = SettingsController.EnableEqualizer
    val toggleLabel = stringResource(Res.string.eq_toggle)
    val status = when {
        !tuning.available -> stringResource(Res.string.eq_no_bands)
        !enabled -> stringResource(Res.string.eq_bypass)
        else -> stringResource(Res.string.eq_active) + " · " + stringResource(tuning.preset.title)
    }
    MusicMenuList(
        title = stringResource(Res.string.eq),
        subtitle = status,
        trailing = {
            AppSwitch(
                modifier = Modifier.semantics { contentDescription = toggleLabel },
                checked = enabled,
                enabled = tuning.available,
                onCheckedChange = {
                    equalizer.setEnableEqualizer(it)
                    SettingsController.EnableEqualizer = it
                },
            )
        },
    ) {
        if (!tuning.available) return@MusicMenuList
        item(key = "editor") {
            RoundColumn {
                StarSegmentedControl(
                    items = EqPreset.entries,
                    selected = tuning.preset,
                    enabled = { it != EqPreset.Custom || tuning.hasCustom },
                    onSelect = tuning::choose,
                    label = { stringResource(it.title) },
                    modifier = Modifier.fillMaxWidth().padding(StarTheme.spacing.sm),
                )
                EqualizerGraph(tuning)
                ItemDivider()
                BandControls(tuning)
            }
        }
        item(key = "help") {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = adaptiveContentHorizontalPadding)
                    .padding(start = StarTheme.spacing.md, top = StarTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.eq_hint),
                    modifier = Modifier.weight(1f),
                    style = StarTheme.typography.caption,
                    color = StarTheme.colors.onSurfaceVariant,
                )
                TextButton(enabled = tuning.canRestore, onClick = tuning::restore) {
                    Text(stringResource(Res.string.eq_restore))
                }
            }
        }
    }
}

@Composable
private fun BandControls(tuning: EqualizerTuning) {
    val band = tuning.selected
    val hz = tuning.frequencies[band]
    val level = tuning.levels[band]
    fun update(value: Int) {
        tuning.adjust(band, value)
        tuning.commit()
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(start = StarTheme.spacing.lg, end = StarTheme.spacing.xs)
            .padding(vertical = StarTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs)) {
            Text(text = "$hz Hz", style = StarTheme.typography.labelStrong)
            Text(
                text = stringResource(eqBandDescription(hz)),
                style = StarTheme.typography.caption,
                color = StarTheme.colors.onSurfaceVariant,
            )
        }
        AppIconButton(
            modifier = Modifier.size(44.dp),
            enabled = level > tuning.range.first,
            onClick = { update(level - 10) },
        ) {
            Icon(vectorResource(Res.drawable.ic_material_remove), stringResource(Res.string.eq_less))
        }
        Text(
            text = formatEqGainDb(level),
            modifier = Modifier.widthIn(min = 74.dp)
                .clickable(enabled = level != 0, onClickLabel = stringResource(Res.string.eq_reset_band)) { update(0) }
                .padding(vertical = StarTheme.spacing.md),
            style = StarTheme.typography.labelStrong,
            textAlign = TextAlign.Center,
            color = if (level == 0) StarTheme.colors.onSurface else StarTheme.colors.primary,
        )
        AppIconButton(
            modifier = Modifier.size(44.dp),
            enabled = level < tuning.range.last,
            onClick = { update(level + 10) },
        ) {
            Icon(vectorResource(Res.drawable.ic_material_add), stringResource(Res.string.eq_more))
        }
    }
}
