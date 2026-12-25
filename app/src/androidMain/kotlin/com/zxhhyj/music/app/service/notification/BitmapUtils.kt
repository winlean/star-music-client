package com.zxhhyj.music.app.service.notification

import android.graphics.Bitmap

object BitmapUtils {
    fun compressBitmap(bitmap: Bitmap): Bitmap {
        val maxPx = 512
        val originalWidth = bitmap.width
        val originalHeight = bitmap.height
        var compressedBitmap = bitmap
        if (originalWidth > maxPx || originalHeight > maxPx) {
            val scale = maxPx.toFloat() / maxOf(originalWidth, originalHeight).toFloat()
            val scaledWidth = (originalWidth * scale).toInt().coerceAtLeast(1)
            val scaledHeight = (originalHeight * scale).toInt().coerceAtLeast(1)
            compressedBitmap = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
        }
        return compressedBitmap.copy(Bitmap.Config.RGB_565, false)
    }
}
