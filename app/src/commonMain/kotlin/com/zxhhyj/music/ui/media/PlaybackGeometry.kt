package com.zxhhyj.music.ui.media

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 黄金分割只决定理想比例，实际排版优先保证控件能放下。 */
internal object PlaybackGeometry {
    const val major = 0.618034f
    const val minor = 1f - major
    const val pausedScale = 0.96f

    fun artworkSize(width: Dp, height: Dp, availableHeight: Dp): Dp =
        minOf(width, height * major, availableHeight).coerceAtLeast(0.dp)

    // 仅在不挤压封面、标题和传输控件的长屏上显示两句歌词。
    fun hasRoomForLyrics(width: Dp, height: Dp, fontScale: Float): Boolean =
        height - minOf(width, height * major) >= 204.dp + 116.dp * fontScale.coerceAtLeast(1f)

    fun lyricTop(viewport: Int, line: Int): Int = ((viewport - line) / 2).coerceAtLeast(0)
}
