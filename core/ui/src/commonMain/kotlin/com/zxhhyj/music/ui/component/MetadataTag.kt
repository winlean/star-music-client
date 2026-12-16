package com.zxhhyj.music.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.ui.basic.Text

/**
 * 歌曲元数据小标签；尺寸、圆角和内边距与音质标签一致。
 * Compact metadata tag matching the sound-quality badge's size, corner radius and padding.
 */
@Composable
fun MetadataTag(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier
            .background(tint.copy(alpha = 0.12f), RoundedRectangle(2.dp))
            .padding(horizontal = 3.dp, vertical = 1.dp),
        color = tint,
        fontSize = 8.sp,
        lineHeight = 9.sp,
        textAlign = TextAlign.Center,
        maxLines = 1,
    )
}
