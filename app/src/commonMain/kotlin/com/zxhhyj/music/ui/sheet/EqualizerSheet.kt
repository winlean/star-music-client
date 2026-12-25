package com.zxhhyj.music.ui.sheet

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.settings.SettingsController

import androidx.compose.foundation.layout.fillMaxWidth
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import com.zxhhyj.music.ui.state.rememberComponentState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.zxhhyj.music.resources.Res
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSlider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSwitcher
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.zxhhyj.music.resources.eq
import com.zxhhyj.music.resources.ic_material_equalizer
import com.zxhhyj.sae.platform.Equalizer
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun EqualizerSheet(equalizer: Equalizer) {
    val bandCount = equalizer.getNumberOfBands()
    val bandRange = equalizer.getBandRange()
    LaunchedEffect(bandCount) {
        // 段数变化时丢弃旧频段映射。 / Discard the old band mapping when the band count changes.
        if (SettingsController.EqualizerConfig?.size != bandCount) {
            SettingsController.EqualizerConfig = IntArray(bandCount)
        }
    }
    MusicLazyColumn(modifier = Modifier.fillMaxWidth()) {
        item {
            ItemSpacer()
        }
        item {
            RoundColumn {
                ItemSwitcher(
                    icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_equalizer),
                            contentDescription = null
                        )
                    },
                    text = { Text(text = stringResource(Res.string.eq)) },
                    subText = { },
                    checked = SettingsController.EnableEqualizer,
                    onCheckedChange = {
                        SettingsController.EnableEqualizer = it
                        equalizer.setEnableEqualizer(it)
                    }
                )
            }
        }
        item {
            ItemSpacer()
        }
        item {
            RoundColumn {
                val storedConfig = SettingsController.EqualizerConfig?.takeIf { it.size == bandCount }
                for (bandIndex in 0 until bandCount) {
                    var bandLevel by rememberComponentState("eq_band_${bandCount}_$bandIndex") {
                        (storedConfig?.get(bandIndex) ?: 0).coerceIn(bandRange.first, bandRange.last)
                    }
                    val bandFreqRange = equalizer.getBandFreqRange(bandIndex)
                    ItemSlider(
                        text = { Text(text = "${bandFreqRange.min() / 1000}Hz") },
                        subText = { Text(text = formatEqGainDb(bandLevel)) },
                        value = bandLevel.toFloat(),
                        onValueChange = { newLevel ->
                            equalizer.setBandLevel(bandIndex, newLevel.toInt())
                            bandLevel = equalizer.getBandLevel(bandIndex)
                            val previous = SettingsController.EqualizerConfig?.takeIf { it.size == bandCount }
                            SettingsController.EqualizerConfig = IntArray(bandCount) { index ->
                                if (index == bandIndex) bandLevel else previous?.get(index) ?: 0
                            }
                        },
                        valueRange = bandRange.first.toFloat()..bandRange.last.toFloat(),
                        enabled = SettingsController.EnableEqualizer
                    )

                    if (bandIndex != bandCount - 1) {
                        ItemDivider()
                    }
                }
            }
        }
    }
}

private fun formatEqGainDb(levelHundredths: Int): String {
    val tenths = (levelHundredths / 10f).roundToInt()
    val prefix = when {
        tenths > 0 -> "+"
        tenths < 0 -> "-"
        else -> ""
    }
    val absTenths = abs(tenths)
    return "$prefix${absTenths / 10}.${absTenths % 10} dB"
}
