package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.Bitmap
import coil3.size.Size
import coil3.transform.Transformation

internal actual fun createCoverBackdropTransformation(
    white: Color,
    black: Color,
): Transformation? = AndroidCoverBackdropTransformation(white, black)

private class AndroidCoverBackdropTransformation(
    private val white: Color,
    private val black: Color,
) : Transformation() {

    override val cacheKey: String =
        "cover-backdrop:v1:${white.value}:${black.value}"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val processed = CoverBackdropProcessor.process(input.asImageBitmap(), white, black)
        return processed.asAndroidBitmap()
    }
}
