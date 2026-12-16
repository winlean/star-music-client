package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.Color
import coil3.transform.Transformation

/** 浏览器端不支持该封面模糊变换，返回 null 让调用方走默认渲染。 */
internal actual fun createCoverBackdropTransformation(
    white: Color,
    black: Color,
): Transformation? = null
