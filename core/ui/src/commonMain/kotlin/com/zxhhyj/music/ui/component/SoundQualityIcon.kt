package com.zxhhyj.music.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.sae.domain.model.song.SongBean

private val fontSize = 8.sp
private val shape = RoundedRectangle(2.dp)

@Composable
fun SoundQualityIcon(modifier: Modifier = Modifier, song: SongBean) {
    // 模型层独立成模块后，跨模块对属性的智能转换不再成立，先取到局部变量。
    // With the model kernel in its own module, cross-module smart casts on properties no longer hold,
    // so read them into locals first.
    val bitrate = song.bitrate
    val bitDepth = song.bitDepth
    val samplingRate = song.samplingRate
    when {
        (bitrate != null && bitrate >= 960 && bitDepth != null && bitDepth >= 24) -> {
            Text(
                text = "HR",
                modifier = modifier
                    .background(Color.Yellow.copy(0.5f), shape)
                    .padding(horizontal = 2.dp),
                fontSize = fontSize,
                textAlign = TextAlign.Center
            )
        }

        (samplingRate != null && samplingRate >= 44100 && bitDepth != null && bitDepth >= 16) -> {
            Text(
                text = "SQ",
                modifier = modifier
                    .background(Color.Red.copy(0.1f), shape)
                    .padding(horizontal = 2.dp),
                fontSize = fontSize,
                textAlign = TextAlign.Center
            )
        }

        bitrate != null && bitrate >= 128 -> {
            Text(
                text = "HQ",
                modifier = modifier
                    .background(Color.Blue.copy(0.1f), shape)
                    .padding(horizontal = 2.dp),
                fontSize = fontSize,
                textAlign = TextAlign.Center
            )
        }

        else -> {
            //nothing
        }
    }
}
