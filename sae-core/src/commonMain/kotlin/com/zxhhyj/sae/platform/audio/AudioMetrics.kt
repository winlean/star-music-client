package com.zxhhyj.sae.platform.audio

import kotlin.concurrent.Volatile
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.time.TimeSource

/**
 * 实时音频电平快照（经音效与音量平衡处理后、送往输出设备前测量）。
 * Real-time output level snapshot measured after effects and loudness normalization.
 */
data class AudioLevelSnapshot(
    /** 瞬时峰值（dBFS，范围 -96..0）。 / Instantaneous peak in dBFS. */
    val peakDb: Float,
    /** 均方根电平（dBFS，范围 -96..0）。 / RMS loudness in dBFS. */
    val rmsDb: Float,
    /** 左声道线性峰值（0..1）。 / Left channel linear peak. */
    val leftPeak: Float,
    /** 右声道线性峰值（0..1）。 / Right channel linear peak. */
    val rightPeak: Float,
)

/**
 * 混音器重采样质量档位；[taps] 为 Sinc 窗抽头数，[LINEAR] 使用线性插值。
 * Resampler quality presets; [taps] is the windowed-sinc tap count ([LINEAR] uses linear interpolation).
 */
enum class ResamplerQuality(val id: String, val taps: Int) {
    LINEAR("LINEAR", 2),
    SINC_8("SINC_8", 8),
    SINC_16("SINC_16", 16),
    SINC_32("SINC_32", 32),
    ;

    companion object {
        fun fromId(id: String?): ResamplerQuality =
            entries.firstOrNull { it.id == id } ?: SINC_8
    }
}

/** 回放增益标签解析结果（dB，已做峰值防削波和范围钳制）。 / Parsed ReplayGain offset in dB. */
object ReplayGainParser {
    private const val MIN_GAIN_DB = -24f
    private const val MAX_GAIN_DB = 12f
    private const val R128_TO_REPLAYGAIN_OFFSET_DB = 5.0

    /**
     * 从音频标签中解析回放增益（优先轨增益，其次专辑增益；支持 ReplayGain 与 Opus R128）。
     * 无法解析时返回 null。
     */
    fun parseDb(vararg tagMaps: Map<String, String>): Float? {
        if (tagMaps.isEmpty()) return null
        val merged = HashMap<String, String>()
        for (map in tagMaps) {
            for ((key, value) in map) {
                val normalized = key.trim().uppercase()
                if (normalized !in merged) merged[normalized] = value.trim()
            }
        }
        val rawGainDb = parseDbValue(merged["REPLAYGAIN_TRACK_GAIN"])
            ?: parseR128Value(merged["R128_TRACK_GAIN"])
            ?: parseDbValue(merged["REPLAYGAIN_ALBUM_GAIN"])
            ?: parseR128Value(merged["R128_ALBUM_GAIN"])
            ?: return null

        val peak = (merged["REPLAYGAIN_TRACK_PEAK"] ?: merged["REPLAYGAIN_ALBUM_PEAK"])
            ?.toFloatOrNull()
            ?.takeIf { it.isFinite() && it > 0f }

        val clamped = rawGainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        if (peak == null) return clamped
        val maxNoClipDb = (-20.0 * log10(peak.toDouble())).toFloat()
        return minOf(clamped, maxNoClipDb).coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
    }

    /** dB 转为线性幅度增益。 / Converts dB gain to linear multiplier. */
    fun dbToLinear(db: Float): Float = 10f.pow(db / 20f)

    private fun parseDbValue(raw: String?): Float? {
        if (raw.isNullOrEmpty()) return null
        val cleaned = raw.lowercase().removeSuffix("db").trim()
        return cleaned.toFloatOrNull()?.takeIf { it.isFinite() }
    }

    /** Opus R128 标签使用 Q7.8 整数（1/256 dB），相对 -23 LUFS，换算到 ReplayGain (-18 LUFS) 加 5 dB。 */
    private fun parseR128Value(raw: String?): Float? {
        val value = raw?.trim()?.toIntOrNull() ?: return null
        return (value / 256.0 + R128_TO_REPLAYGAIN_OFFSET_DB).toFloat().takeIf { it.isFinite() }
    }
}

private const val FLOOR_DB = -96f
private const val FLOOR_LINEAR = 1.5848932e-5f // 10^(-96/20)

fun measureAudioLevel(buffer: FloatArray, frames: Int, channels: Int): AudioLevelSnapshot {
    var result: AudioLevelSnapshot? = null
    computeFloatLevel(buffer, frames, channels) { peakDb, rmsDb, leftPeak, rightPeak ->
        result = AudioLevelSnapshot(peakDb, rmsDb, leftPeak, rightPeak)
    }
    return result!!
}

fun measurePcm16Level(buffer: ShortArray, sampleCount: Int, channels: Int): AudioLevelSnapshot {
    var result: AudioLevelSnapshot? = null
    computePcm16Level(buffer, sampleCount, channels) { peakDb, rmsDb, leftPeak, rightPeak ->
        result = AudioLevelSnapshot(peakDb, rmsDb, leftPeak, rightPeak)
    }
    return result!!
}

/**
 * 零分配、按需采样的实时电平表。
 * - 从未被读取时，`recordFloat` / `recordPcm16` 仅做一次 volatile 读取即返回（不调时钟、不计算、不分配）；
 * - 需求窗口（默认 500ms）内，音频线程仅写入基本类型字段；
 * - [snapshot] 在读取线程构造 [AudioLevelSnapshot]，并用单写者序号校验避免撕裂读。
 */
class AudioLevelMeter(
    private val demandWindowMs: Long = DEFAULT_DEMAND_WINDOW_MS,
    private val clockMs: () -> Long = defaultMonotonicMs(),
) {
    @Volatile private var demandExpiresAtMs: Long = Long.MIN_VALUE
    @Volatile private var sequence: Long = 0L
    @Volatile private var hasSample: Boolean = false
    @Volatile private var peakDb: Float = FLOOR_DB
    @Volatile private var rmsDb: Float = FLOOR_DB
    @Volatile private var leftPeak: Float = 0f
    @Volatile private var rightPeak: Float = 0f

    fun recordFloat(buffer: FloatArray, frames: Int, channels: Int) {
        if (!isDemandActive()) return
        computeFloatLevel(buffer, frames, channels, ::publish)
    }

    fun recordPcm16(buffer: ShortArray, sampleCount: Int, channels: Int) {
        if (!isDemandActive()) return
        computePcm16Level(buffer, sampleCount, channels, ::publish)
    }

    fun snapshot(paused: Boolean = false): AudioLevelSnapshot? {
        demandExpiresAtMs = clockMs() + demandWindowMs
        if (paused) return null
        repeat(4) {
            val s1 = sequence
            if ((s1 and 1L) != 0L) return@repeat
            if (!hasSample) return null
            val pDb = peakDb
            val rDb = rmsDb
            val lPeak = leftPeak
            val rPeak = rightPeak
            val s2 = sequence
            if (s1 == s2) return AudioLevelSnapshot(pDb, rDb, lPeak, rPeak)
        }
        return null
    }

    fun reset() {
        hasSample = false
    }

    private fun isDemandActive(): Boolean {
        val expiresAt = demandExpiresAtMs
        return expiresAt != Long.MIN_VALUE && clockMs() <= expiresAt
    }

    private fun publish(peakDb: Float, rmsDb: Float, leftPeak: Float, rightPeak: Float) {
        val next = sequence + 1L
        sequence = next
        this.peakDb = peakDb
        this.rmsDb = rmsDb
        this.leftPeak = leftPeak
        this.rightPeak = rightPeak
        hasSample = true
        sequence = next + 1L
    }

    companion object {
        const val DEFAULT_DEMAND_WINDOW_MS: Long = 500L

        private fun defaultMonotonicMs(): () -> Long {
            val origin = TimeSource.Monotonic.markNow()
            return { origin.elapsedNow().inWholeMilliseconds }
        }
    }
}

private inline fun computeFloatLevel(
    buffer: FloatArray,
    frames: Int,
    channels: Int,
    emit: (peakDb: Float, rmsDb: Float, leftPeak: Float, rightPeak: Float) -> Unit,
) {
    if (frames <= 0 || channels <= 0) {
        emit(FLOOR_DB, FLOOR_DB, 0f, 0f)
        return
    }
    var leftPeak = 0f
    var rightPeak = 0f
    var sumSquares = 0.0
    val samples = minOf(frames * channels, buffer.size)
    var index = 0
    while (index < samples) {
        val left = abs(buffer[index].takeIf { it.isFinite() } ?: 0f)
        if (left > leftPeak) leftPeak = left
        sumSquares += (left * left).toDouble()
        if (channels >= 2 && index + 1 < samples) {
            val right = abs(buffer[index + 1].takeIf { it.isFinite() } ?: 0f)
            if (right > rightPeak) rightPeak = right
            sumSquares += (right * right).toDouble()
            for (ch in 2 until channels) {
                if (index + ch < samples) {
                    val sample = abs(buffer[index + ch].takeIf { it.isFinite() } ?: 0f)
                    sumSquares += (sample * sample).toDouble()
                }
            }
        } else {
            rightPeak = leftPeak
        }
        index += channels
    }
    val peak = maxOf(leftPeak, rightPeak)
    val rms = sqrt(sumSquares / samples.coerceAtLeast(1)).toFloat()
    emit(linearToDb(peak), linearToDb(rms), leftPeak.coerceIn(0f, 1f), rightPeak.coerceIn(0f, 1f))
}

private inline fun computePcm16Level(
    buffer: ShortArray,
    sampleCount: Int,
    channels: Int,
    emit: (peakDb: Float, rmsDb: Float, leftPeak: Float, rightPeak: Float) -> Unit,
) {
    if (sampleCount <= 0 || channels <= 0) {
        emit(FLOOR_DB, FLOOR_DB, 0f, 0f)
        return
    }
    val scale = 1f / 32_768f
    var leftPeak = 0f
    var rightPeak = 0f
    var sumSquares = 0.0
    val samples = minOf(sampleCount, buffer.size)
    var index = 0
    while (index < samples) {
        val left = abs(buffer[index].toInt() * scale)
        if (left > leftPeak) leftPeak = left
        sumSquares += (left * left).toDouble()
        if (channels >= 2 && index + 1 < samples) {
            val right = abs(buffer[index + 1].toInt() * scale)
            if (right > rightPeak) rightPeak = right
            sumSquares += (right * right).toDouble()
            for (ch in 2 until channels) {
                if (index + ch < samples) {
                    val sample = abs(buffer[index + ch].toInt() * scale)
                    sumSquares += (sample * sample).toDouble()
                }
            }
        } else {
            rightPeak = leftPeak
        }
        index += channels
    }
    val peak = maxOf(leftPeak, rightPeak)
    val rms = sqrt(sumSquares / samples.coerceAtLeast(1)).toFloat()
    emit(linearToDb(peak), linearToDb(rms), leftPeak.coerceIn(0f, 1f), rightPeak.coerceIn(0f, 1f))
}

private fun linearToDb(value: Float): Float =
    if (value <= FLOOR_LINEAR) FLOOR_DB else (20f * log10(value)).coerceIn(FLOOR_DB, 0f)
