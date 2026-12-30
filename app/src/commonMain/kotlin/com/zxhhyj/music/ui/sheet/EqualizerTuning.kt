package com.zxhhyj.music.ui.sheet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.custom
import com.zxhhyj.music.resources.eq_air
import com.zxhhyj.music.resources.eq_bass
import com.zxhhyj.music.resources.eq_bright
import com.zxhhyj.music.resources.eq_flat
import com.zxhhyj.music.resources.eq_presence
import com.zxhhyj.music.resources.eq_sparkle
import com.zxhhyj.music.resources.eq_sub
import com.zxhhyj.music.resources.eq_thump
import com.zxhhyj.music.resources.eq_vocals
import com.zxhhyj.music.resources.eq_voice
import com.zxhhyj.music.resources.eq_warm
import com.zxhhyj.sae.platform.Equalizer
import kotlin.math.abs
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource

// The engine reports frequencies in millihertz and gains in hundredths of a decibel.
internal enum class EqPreset(val title: StringResource) {
    Flat(Res.string.eq_flat),
    Bass(Res.string.eq_bass),
    Vocals(Res.string.eq_vocals),
    Bright(Res.string.eq_bright),
    Custom(Res.string.custom);

    fun gain(hz: Int): Int = when (this) {
        Flat -> 0
        Bass -> when {
            hz < 90 -> 300
            hz < 180 -> 200
            hz < 350 -> 100
            else -> 0
        }
        Vocals -> when {
            hz < 180 -> -150
            hz < 350 -> -50
            hz < 700 -> 50
            hz < 1500 -> 150
            hz < 3000 -> 250
            hz < 6000 -> 150
            else -> 0
        }
        Bright -> when {
            hz < 1500 -> 0
            hz < 3000 -> 50
            hz < 6000 -> 150
            hz < 12000 -> 250
            else -> 200
        }
        Custom -> error("Custom levels come from the saved curve")
    }
}

internal fun eqBandDescription(hz: Int): StringResource = when {
    hz < 50 -> Res.string.eq_sub
    hz < 180 -> Res.string.eq_thump
    hz < 600 -> Res.string.eq_warm
    hz < 1500 -> Res.string.eq_voice
    hz < 5000 -> Res.string.eq_presence
    hz < 12000 -> Res.string.eq_sparkle
    else -> Res.string.eq_air
}

internal fun formatEqGainDb(level: Int): String {
    val tenths = (level / 10f).roundToInt()
    val sign = if (tenths > 0) "+" else if (tenths < 0) "-" else ""
    return "$sign${abs(tenths) / 10}.${abs(tenths) % 10} dB"
}

internal fun shortFrequency(hz: Int): String =
    if (hz >= 1000 && hz % 1000 == 0) "${hz / 1000}k" else hz.toString()

/** Reading a sheet never writes to settings. Drags update the engine live and commit on release. */
internal class EqualizerTuning(
    private val engine: Equalizer,
    stored: IntArray?,
    savedCustom: IntArray?,
    private val save: (IntArray, IntArray?) -> Unit,
) {
    val range = engine.getBandRange()
    val frequencies = List(engine.getNumberOfBands()) { band ->
        (engine.getBandFreqRange(band).firstOrNull() ?: 0) / 1000
    }
    val available = frequencies.isNotEmpty() && range.first < range.last
    private val presets = EqPreset.entries.filter { it != EqPreset.Custom }.associateWith { preset ->
        if (available) frequencies.map { preset.gain(it).coerceIn(range) } else emptyList()
    }
    private fun valid(values: IntArray?): List<Int>? =
        values?.takeIf { available && it.size == frequencies.size }?.map { it.coerceIn(range) }

    private val original = valid(stored) ?: if (available) {
        frequencies.indices.map { engine.getBandLevel(it).coerceIn(range) }
    } else emptyList()
    private val originalCustom = original.takeUnless { it in presets.values } ?: valid(savedCustom)
    private var custom by mutableStateOf(originalCustom)
    private var committed = original
    var levels by mutableStateOf(original)
        private set
    var selected by mutableIntStateOf(frequencies.indices.minByOrNull { abs(frequencies[it] - 1000) } ?: 0)
        private set
    val preset: EqPreset get() = presets.entries.firstOrNull { it.value == levels }?.key ?: EqPreset.Custom
    val canRestore get() = levels != original || custom != originalCustom
    val hasCustom get() = custom != null || preset == EqPreset.Custom

    fun select(band: Int) {
        if (band in frequencies.indices) selected = band
    }

    fun adjust(band: Int, level: Int) {
        if (!available || band !in levels.indices) return
        selected = band
        val target = level.coerceIn(range)
        if (target == levels[band]) return
        engine.setBandLevel(band, target)
        levels = levels.toMutableList().apply { this[band] = engine.getBandLevel(band).coerceIn(range) }
    }

    fun commit() {
        if (levels == committed) return
        if (preset == EqPreset.Custom) custom = levels
        persist()
    }

    fun choose(preset: EqPreset) {
        if (!available) return
        val target = presets[preset] ?: custom ?: return
        if (levels == target) return
        applyCurve(target)
        commit()
    }

    fun restore() {
        if (!available || !canRestore) return
        applyCurve(original)
        custom = originalCustom
        persist()
    }

    private fun applyCurve(target: List<Int>) {
        levels = target.mapIndexed { index, level ->
            if (levels[index] != level) engine.setBandLevel(index, level)
            engine.getBandLevel(index).coerceIn(range)
        }
    }

    private fun persist() {
        committed = levels
        save(levels.toIntArray(), custom?.toIntArray())
    }
}
