package com.zxhhyj.music.ui.sheet

import com.zxhhyj.sae.platform.Equalizer
import com.zxhhyj.sae.platform.audio.EqualizerEffect
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EqualizerTuningTest {
    @Test
    fun readingTheEditorDoesNotResetBandsOrEnableEffects() {
        val engine = EqualizerEffect().apply {
            setEnableEqualizer(false)
            setBandLevel(1, 155)
        }
        val tuning = EqualizerTuning(engine, intArrayOf(500), null) { _, _ -> error("Unexpected save") }
        assertEquals(155, tuning.levels[1])
        assertEquals(155, engine.getBandLevel(1))
        assertEquals(1000, tuning.frequencies[tuning.selected])
        assertEquals(EqPreset.Custom, tuning.preset)
        assertFalse(engine.enabled)
        tuning.commit()
        tuning.choose(EqPreset.Custom)
        tuning.restore()
    }

    @Test
    fun dragAppliesLiveButPersistsOnlyAtReleaseAndClampsToTheEngine() {
        val engine = EqualizerEffect().apply { setEnableEqualizer(false) }
        val saved = mutableListOf<IntArray>()
        val tuning = EqualizerTuning(engine, null, null) { active, _ -> saved += active }
        tuning.adjust(1, 100)
        tuning.adjust(1, 2500)
        tuning.adjust(2, -3000)
        assertEquals(1200, engine.getBandLevel(1))
        assertEquals(-1200, engine.getBandLevel(2))
        assertTrue(saved.isEmpty())
        tuning.commit()
        tuning.commit()
        assertEquals(1, saved.size)
        assertEquals(1200, saved.single()[1])
        assertFalse(engine.enabled)
        tuning.adjust(1, 0)
        tuning.commit()
        assertEquals(1200, saved.first()[1])
        assertEquals(0, engine.getBandLevel(1))
        assertEquals(-1200, engine.getBandLevel(2))
    }

    @Test
    fun customCurveSurvivesPresetsAndReopening() {
        val engine = EqualizerEffect()
        var current: IntArray? = null
        var custom: IntArray? = null
        fun open() = EqualizerTuning(engine, current, custom) { active, manual ->
            current = active
            custom = manual
        }
        val tuning = open()
        assertFalse(tuning.hasCustom)
        tuning.adjust(8, -185)
        tuning.commit()
        val manual = current!!.copyOf()
        for (preset in listOf(EqPreset.Bass, EqPreset.Vocals, EqPreset.Bright, EqPreset.Flat)) {
            tuning.choose(preset)
            assertEquals(preset, tuning.preset)
            assertContentEquals(manual, custom)
        }
        val reopened = open()
        assertEquals(EqPreset.Flat, reopened.preset)
        reopened.choose(EqPreset.Custom)
        assertContentEquals(manual, current)
        assertEquals(-185, engine.getBandLevel(8))
        reopened.restore()
        assertFalse(reopened.canRestore)
        assertEquals(0, engine.getBandLevel(8))
        assertContentEquals(manual, custom)
    }

    @Test
    fun revertRestoresTheOriginalAndDoesNotLeaveAnUnwantedManualCurve() {
        val engine = EqualizerEffect()
        var last: IntArray? = null
        val tuning = EqualizerTuning(engine, null, null) { _, custom -> last = custom }
        tuning.adjust(5, 10)
        tuning.commit()
        assertTrue(tuning.canRestore)
        tuning.restore()
        assertNull(last)
        assertFalse(tuning.hasCustom)
        assertEquals(EqPreset.Flat, tuning.preset)
    }

    @Test
    fun emptyEngineCannotReceiveEdits() {
        val noBands = object : Equalizer by EqualizerEffect() {
            override fun getNumberOfBands() = 0
        }
        val tuning = EqualizerTuning(noBands, null, null) { _, _ -> error("Unexpected save") }
        assertFalse(tuning.available)
        tuning.choose(EqPreset.Vocals)
        tuning.adjust(0, 20)
        tuning.commit()
    }

    @Test
    fun gainsAndFrequenciesHaveUnambiguousUnits() {
        assertEquals("0.0 dB", formatEqGainDb(0))
        assertEquals("+0.1 dB", formatEqGainDb(10))
        assertEquals("-12.0 dB", formatEqGainDb(-1200))
        assertEquals("31", shortFrequency(31))
        assertEquals("16k", shortFrequency(16_000))
    }
}
