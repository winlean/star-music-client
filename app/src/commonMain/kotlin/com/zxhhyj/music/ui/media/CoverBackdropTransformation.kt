package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.Color
import coil3.transform.Transformation

/**
 * 平台提供“封面背景模糊 + 遮罩”的 Coil Transformation；不支持时返回 null，由旧的手动管线降级。
 * Platform-provided Coil transformation for the blurred cover backdrop; null means fall back to the
 * legacy manual pipeline.
 */
internal expect fun createCoverBackdropTransformation(
    white: Color,
    black: Color,
): Transformation?
