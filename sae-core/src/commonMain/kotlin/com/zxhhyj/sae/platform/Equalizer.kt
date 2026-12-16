package com.zxhhyj.sae.platform

/**
 * 可选能力：系统 / 引擎均衡器；不支持该能力的平台不实现此接口。
 * Optional capability: system or engine equalizer; platforms without EQ do not implement it.
 */
interface Equalizer {
    fun setEnableEqualizer(enabled: Boolean)
    fun setBandLevel(band: Int, level: Int)
    fun getBandLevel(band: Int): Int

    /** 替代 android.util.Range<Int> */
    fun getBandRange(): IntRange
    fun getNumberOfBands(): Int
    fun getBandFreqRange(band: Int): IntArray
    fun getBand(frequency: Int): Int
}
