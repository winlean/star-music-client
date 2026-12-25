package com.zxhhyj.sae.platform.audio

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AudioMetricsTest {

    @Test
    fun replayGainParserSupportsTrackAlbumR128AndPeakProtection() {
        assertNull(ReplayGainParser.parseDb())
        assertNull(ReplayGainParser.parseDb(mapOf("TITLE" to "Demo")))
        assertNull(ReplayGainParser.parseDb(mapOf("REPLAYGAIN_TRACK_GAIN" to "invalid")))

        // 优先轨增益，忽略大小写与空白。
        val track = assertNotNull(
            ReplayGainParser.parseDb(
                mapOf(
                    " replaygain_track_gain " to "-6.5 dB",
                    "REPLAYGAIN_ALBUM_GAIN" to "-2.0 dB",
                ),
            ),
        )
        assertEquals(-6.5f, track, 0.001f)

        // 无轨增益时回退专辑增益。
        val album = assertNotNull(
            ReplayGainParser.parseDb(mapOf("replaygain_album_gain" to "+3.25 dB")),
        )
        assertEquals(3.25f, album, 0.001f)

        // R128 Q7.8 (-23 LUFS -> -18 LUFS 加 5 dB)：-1280 / 256 + 5 = 0 dB。
        val r128 = assertNotNull(
            ReplayGainParser.parseDb(mapOf("R128_TRACK_GAIN" to "-1280")),
        )
        assertEquals(0f, r128, 0.001f)

        // 峰值防削波：peak = 0.5 -> 最大不削波增益约 +6.02 dB，限制原 +10 dB。
        val protectedGain = assertNotNull(
            ReplayGainParser.parseDb(
                mapOf(
                    "REPLAYGAIN_TRACK_GAIN" to "+10.0 dB",
                    "REPLAYGAIN_TRACK_PEAK" to "0.5",
                ),
            ),
        )
        assertTrue(abs(protectedGain - 6.0206f) < 0.01f, "Expected ~6.02 dB, got $protectedGain")

        // 范围钳制 -24..+12 dB。
        assertEquals(-24f, ReplayGainParser.parseDb(mapOf("REPLAYGAIN_TRACK_GAIN" to "-40 dB")))
        assertEquals(12f, ReplayGainParser.parseDb(mapOf("REPLAYGAIN_TRACK_GAIN" to "+30 dB")))
    }

    @Test
    fun replayGainParserMergesContainerAndStreamMetadataWithContainerPriority() {
        // 音频流级 R128 标签（常见于 Opus/OGG）：容器无标签时回退到流元数据。
        // -768 / 256 + 5.0 = +2.0 dB。
        val streamOnly = assertNotNull(
            ReplayGainParser.parseDb(
                mapOf("TITLE" to "Opus Stream Track"),
                mapOf("R128_TRACK_GAIN" to "-768"),
            ),
        )
        assertEquals(2.0f, streamOnly, 0.001f)

        // 流级 ReplayGain 标签与容器级并存时，容器级同名标签优先；未覆盖字段仍可从流级补齐。
        val containerWins = assertNotNull(
            ReplayGainParser.parseDb(
                mapOf("REPLAYGAIN_TRACK_GAIN" to "-3.5 dB"),
                mapOf(
                    "REPLAYGAIN_TRACK_GAIN" to "-8.0 dB",
                    "REPLAYGAIN_TRACK_PEAK" to "0.9",
                ),
            ),
        )
        assertEquals(-3.5f, containerWins, 0.001f)

        // 流级专辑 R128 标签回退：-1536 / 256 + 5.0 = -1.0 dB。
        val streamAlbumR128 = assertNotNull(
            ReplayGainParser.parseDb(
                emptyMap(),
                mapOf("r128_album_gain" to "-1536"),
            ),
        )
        assertEquals(-1.0f, streamAlbumR128, 0.001f)
    }

    @Test
    fun replayGainDbToLinearMatchesExpectedAmplitude() {
        assertEquals(1f, ReplayGainParser.dbToLinear(0f), 0.0001f)
        assertEquals(0.5012f, ReplayGainParser.dbToLinear(-6f), 0.001f)
        assertEquals(1.9953f, ReplayGainParser.dbToLinear(6f), 0.001f)
    }

    @Test
    fun measureLevelsComputePeakRmsAndFloor() {
        val silence = measureAudioLevel(FloatArray(64), frames = 32, channels = 2)
        assertEquals(-96f, silence.peakDb)
        assertEquals(-96f, silence.rmsDb)
        assertEquals(0f, silence.leftPeak)
        assertEquals(0f, silence.rightPeak)

        val stereo = floatArrayOf(0.5f, 0.25f, -0.5f, 0.25f)
        val level = measureAudioLevel(stereo, frames = 2, channels = 2)
        assertEquals(0.5f, level.leftPeak, 0.0001f)
        assertEquals(0.25f, level.rightPeak, 0.0001f)
        assertEquals(-6.0206f, level.peakDb, 0.01f)
        assertTrue(level.rmsDb < level.peakDb)

        val pcm16 = shortArrayOf(16_384, -8_192, -16_384, 8_192)
        val pcm16Level = measurePcm16Level(pcm16, sampleCount = 4, channels = 2)
        assertEquals(0.5f, pcm16Level.leftPeak, 0.001f)
        assertEquals(0.25f, pcm16Level.rightPeak, 0.001f)
    }

    @Test
    fun audioLevelMeterMeasuresOnlyDuringActiveDemandWindow() {
        var nowMs = 100L
        var clockReads = 0
        val meter = AudioLevelMeter(demandWindowMs = 500L) {
            clockReads++
            nowMs
        }
        val stereo = floatArrayOf(0.5f, 0.25f, -0.5f, 0.25f)

        // 未被读取时连时钟都不读取，直接 O(1) 返回。
        meter.recordFloat(stereo, frames = 2, channels = 2)
        assertEquals(0, clockReads)

        // 首次 snapshot 激活 500ms 需求窗口（当前尚无样本）。
        assertEquals(null, meter.snapshot())
        meter.recordFloat(stereo, frames = 2, channels = 2)
        val floatLevel = meter.snapshot()!!
        assertEquals(0.5f, floatLevel.leftPeak, 0.0001f)
        assertEquals(0.25f, floatLevel.rightPeak, 0.0001f)

        // 需求窗口内 PCM16 更新生效；reset 清空当前快照。
        meter.recordPcm16(shortArrayOf(16_384, -8_192), sampleCount = 2, channels = 2)
        assertEquals(0.5f, meter.snapshot()!!.leftPeak, 0.001f)
        meter.reset()
        assertEquals(null, meter.snapshot())
        assertEquals(null, meter.snapshot(paused = true))

        // 超过需求窗口后不再测量新样本。
        nowMs = 1_000L
        meter.recordFloat(floatArrayOf(1f, 1f), frames = 1, channels = 2)
        assertEquals(null, meter.snapshot())
    }

    @Test
    fun resamplerQualityFromIdFallsBackToSinc8() {
        assertEquals(ResamplerQuality.LINEAR, ResamplerQuality.fromId("LINEAR"))
        assertEquals(ResamplerQuality.SINC_16, ResamplerQuality.fromId("SINC_16"))
        assertEquals(ResamplerQuality.SINC_32, ResamplerQuality.fromId("SINC_32"))
        assertEquals(ResamplerQuality.SINC_8, ResamplerQuality.fromId("UNKNOWN"))
        assertEquals(ResamplerQuality.SINC_8, ResamplerQuality.fromId(null))
    }
}
