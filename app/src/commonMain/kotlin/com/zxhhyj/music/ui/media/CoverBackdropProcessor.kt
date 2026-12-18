package com.zxhhyj.music.ui.media

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt

/**
 * 参考 Android 版封面后处理：512 上限、RGB565、3×3 亮度遮罩、150×150、mesh 变形、模糊。
 * Android-referenced cover pipeline: 512 cap, RGB565, 3×3 brightness mask, 150×150, mesh warp,
 * and Gaussian blur matching RenderScript Toolkit.blur(radius = 25).
 */
internal object CoverBackdropProcessor {

    private const val MAX_SOURCE = 512
    private const val TARGET = 150
    private const val BLUR_RADIUS = 25
    private const val BLUR_SIGMA = 0.4f * BLUR_RADIUS + 0.6f

    fun process(source: ImageBitmap, white: Color, black: Color): ImageBitmap {
        val sourceWidth = source.width
        val sourceHeight = source.height
        if (sourceWidth <= 0 || sourceHeight <= 0) return source
        var pixels = IntArray(sourceWidth * sourceHeight)
        source.readPixels(pixels)

        // 与参考 compressBitmap 相同的整数缩放判定：两边都不超过 512 时不缩放。
        // Same integer scale decision as compressBitmap: no scaling when both sides are within 512.
        val scaleFactor = maxOf(sourceWidth / MAX_SOURCE, sourceHeight / MAX_SOURCE)
        var width = sourceWidth
        var height = sourceHeight
        if (scaleFactor > 1) {
            width = (sourceWidth / scaleFactor).coerceAtLeast(1)
            height = (sourceHeight / scaleFactor).coerceAtLeast(1)
        }
        pixels = scaleBilinear(pixels, sourceWidth, sourceHeight, width, height)

        for (index in pixels.indices) {
            val pixel = pixels[index]
            val alpha = pixel ushr 24 and 0xFF
            val red = (pixel ushr 16 and 0xFF) and 0xF8
            val green = (pixel ushr 8 and 0xFF) and 0xFC
            val blue = (pixel and 0xFF) and 0xF8
            pixels[index] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
        }

        val brightness = scaleBilinear(pixels, width, height, 3, 3).map { pixel ->
            val red = pixel ushr 16 and 0xFF
            val green = pixel ushr 8 and 0xFF
            val blue = pixel and 0xFF
            0.299 * red + 0.587 * green + 0.114 * blue
        }
        val average = brightness.average()
        val sorted = brightness.sorted()
        val median = if (sorted.size % 2 == 0) {
            (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
        } else {
            sorted[sorted.size / 2]
        }
        pixels = overlay(pixels, if (average < 50 && median < 50) white else black)

        pixels = scaleBilinear(pixels, width, height, TARGET, TARGET)
        width = TARGET
        height = TARGET
        pixels = gaussianBlur(pixels, width, height)
        return imageBitmapFromArgb(width, height, pixels) ?: source
    }


    private const val MESH_CELLS = 5
    private val MESH_VERTICES = floatArrayOf(
        -0.2351f, -0.0967f, 0.2135f, -0.1414f, 0.9221f, -0.0908f, 0.9221f, -0.0685f, 1.3027f, 0.0253f, 1.2351f, 0.1786f, -0.3768f, 0.1851f, 0.2f, 0.2f, 0.6615f, 0.3146f, 0.9543f, 0.0f, 0.6969f, 0.1911f, 1.0f, 0.2f, 0.0f, 0.4f, 0.2f, 0.4f, 0.0776f, 0.2318f, 0.6f, 0.4f, 0.6615f, 0.3851f, 1.0f, 0.4f, 0.0f, 0.6f, 0.1291f, 0.6f, 0.4f, 0.6f, 0.4f, 0.4304f, 0.4264f, 0.5792f, 1.2029f, 0.8188f, -0.1192f, 1.0f, 0.6f, 0.8f, 0.4264f, 0.8104f, 0.6f, 0.8f, 0.8f, 0.8f, 1.0f, 0.8f, 0.0f, 1.0f, 0.0776f, 1.0283f, 0.4f, 1.0f, 0.6f, 1.0f, 0.8f, 1.0f, 1.1868f, 1.0283f
    )

    private fun meshWarp(source: IntArray, width: Int, height: Int): IntArray {
        // 与参考的 Bitmap.createBitmap(old) 一致：未被 mesh 覆盖的区域保留原图，而不是透明。
        // Match the reference's copied bitmap: areas outside the mesh keep the original pixels.
        val destination = source.copyOf()
        val gridX = FloatArray(MESH_CELLS + 1) { it.toFloat() / MESH_CELLS * width }
        val gridY = FloatArray(MESH_CELLS + 1) { it.toFloat() / MESH_CELLS * height }
        val destX = Array(MESH_CELLS + 1) { x ->
            FloatArray(MESH_CELLS + 1) { y -> MESH_VERTICES[(y * (MESH_CELLS + 1) + x) * 2] * width }
        }
        val destY = Array(MESH_CELLS + 1) { x ->
            FloatArray(MESH_CELLS + 1) { y -> MESH_VERTICES[(y * (MESH_CELLS + 1) + x) * 2 + 1] * height }
        }
        for (cellY in 0 until MESH_CELLS) {
            for (cellX in 0 until MESH_CELLS) {
                val x0 = gridX[cellX]; val x1 = gridX[cellX + 1]
                val y0 = gridY[cellY]; val y1 = gridY[cellY + 1]
                rasterizeTriangle(
                    source, destination, width, height,
                    destX[cellX][cellY], destY[cellX][cellY],
                    destX[cellX + 1][cellY], destY[cellX + 1][cellY],
                    destX[cellX][cellY + 1], destY[cellX][cellY + 1],
                    x0, y0, x1, y0, x0, y1,
                )
                rasterizeTriangle(
                    source, destination, width, height,
                    destX[cellX + 1][cellY], destY[cellX + 1][cellY],
                    destX[cellX + 1][cellY + 1], destY[cellX + 1][cellY + 1],
                    destX[cellX][cellY + 1], destY[cellX][cellY + 1],
                    x1, y0, x1, y1, x0, y1,
                )
            }
        }
        return destination
    }

    private fun rasterizeTriangle(
        source: IntArray, destination: IntArray, width: Int, height: Int,
        ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float,
        asx: Float, asy: Float, bsx: Float, bsy: Float, csx: Float, csy: Float,
    ) {
        val denominator = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
        if (denominator == 0f) return
        val minX = minOf(ax, bx, cx).toInt().coerceAtLeast(0)
        val maxX = maxOf(ax, bx, cx).toInt().coerceAtMost(width - 1)
        val minY = minOf(ay, by, cy).toInt().coerceAtLeast(0)
        val maxY = maxOf(ay, by, cy).toInt().coerceAtMost(height - 1)
        for (py in minY..maxY) {
            for (px in minX..maxX) {
                val sampleX = px + 0.5f
                val sampleY = py + 0.5f
                val wa = ((by - cy) * (sampleX - cx) + (cx - bx) * (sampleY - cy)) / denominator
                val wb = ((cy - ay) * (sampleX - cx) + (ax - cx) * (sampleY - cy)) / denominator
                val wc = 1f - wa - wb
                if (wa < -0.0001f || wb < -0.0001f || wc < -0.0001f) continue
                val sx = wa * asx + wb * bsx + wc * csx
                val sy = wa * asy + wb * bsy + wc * csy
                destination[py * width + px] = sampleBilinear(source, width, height, sx, sy)
            }
        }
    }

    private fun sampleBilinear(source: IntArray, width: Int, height: Int, x: Float, y: Float): Int {
        val clampedX = x.coerceIn(0f, (width - 1).toFloat())
        val clampedY = y.coerceIn(0f, (height - 1).toFloat())
        val x0 = clampedX.toInt().coerceIn(0, width - 1)
        val y0 = clampedY.toInt().coerceIn(0, height - 1)
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val fx = clampedX - x0
        val fy = clampedY - y0
        val top = lerp(source[y0 * width + x0], source[y0 * width + x1], fx)
        val bottom = lerp(source[y1 * width + x0], source[y1 * width + x1], fx)
        return lerp(top, bottom, fy)
    }

    private fun overlay(pixels: IntArray, color: Color): IntArray {
        val src = color.toArgb()
        val srcAlpha = (src ushr 24 and 0xFF) / 255f
        if (srcAlpha <= 0f) return pixels
        val srcRed = src ushr 16 and 0xFF
        val srcGreen = src ushr 8 and 0xFF
        val srcBlue = src and 0xFF
        val inverse = 1f - srcAlpha
        return IntArray(pixels.size) { index ->
            val pixel = pixels[index]
            val alpha = pixel ushr 24 and 0xFF
            val red = ((pixel ushr 16 and 0xFF) * inverse + srcRed * srcAlpha).roundToInt().coerceIn(0, 255)
            val green = ((pixel ushr 8 and 0xFF) * inverse + srcGreen * srcAlpha).roundToInt().coerceIn(0, 255)
            val blue = ((pixel and 0xFF) * inverse + srcBlue * srcAlpha).roundToInt().coerceIn(0, 255)
            (alpha shl 24) or (red shl 16) or (green shl 8) or blue
        }
    }

    /**
     * RenderScript Toolkit.blur(radius=25) 的 Gaussian 参数：sigma = radius * 0.4 + 0.6，
     * 核半径 25（51 个采样点），边界像素重复使用边缘值。
     */
    private fun gaussianBlur(source: IntArray, width: Int, height: Int): IntArray {
        val radius = BLUR_RADIUS
        val sigma = BLUR_SIGMA.toDouble()
        val weights = DoubleArray(radius * 2 + 1) { index ->
            val offset = index - radius
            kotlin.math.exp(-(offset * offset) / (2.0 * sigma * sigma))
        }
        val weightSum = weights.sum()
        for (index in weights.indices) weights[index] /= weightSum

        val horizontal = IntArray(source.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var alpha = 0.0
                var red = 0.0
                var green = 0.0
                var blue = 0.0
                for (index in weights.indices) {
                    val sampleX = (x + index - radius).coerceIn(0, width - 1)
                    val pixel = source[y * width + sampleX]
                    val weight = weights[index]
                    alpha += (pixel ushr 24 and 0xFF) * weight
                    red += (pixel ushr 16 and 0xFF) * weight
                    green += (pixel ushr 8 and 0xFF) * weight
                    blue += (pixel and 0xFF) * weight
                }
                horizontal[y * width + x] =
                    (alpha.roundToInt().coerceIn(0, 255) shl 24) or
                        (red.roundToInt().coerceIn(0, 255) shl 16) or
                        (green.roundToInt().coerceIn(0, 255) shl 8) or
                        blue.roundToInt().coerceIn(0, 255)
            }
        }

        val result = IntArray(source.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var alpha = 0.0
                var red = 0.0
                var green = 0.0
                var blue = 0.0
                for (index in weights.indices) {
                    val sampleY = (y + index - radius).coerceIn(0, height - 1)
                    val pixel = horizontal[sampleY * width + x]
                    val weight = weights[index]
                    alpha += (pixel ushr 24 and 0xFF) * weight
                    red += (pixel ushr 16 and 0xFF) * weight
                    green += (pixel ushr 8 and 0xFF) * weight
                    blue += (pixel and 0xFF) * weight
                }
                result[y * width + x] =
                    (alpha.roundToInt().coerceIn(0, 255) shl 24) or
                        (red.roundToInt().coerceIn(0, 255) shl 16) or
                        (green.roundToInt().coerceIn(0, 255) shl 8) or
                        blue.roundToInt().coerceIn(0, 255)
            }
        }
        return result
    }

    private fun scaleBilinear(source: IntArray, sourceWidth: Int, sourceHeight: Int, targetWidth: Int, targetHeight: Int): IntArray {
        val result = IntArray(targetWidth * targetHeight)
        for (y in 0 until targetHeight) {
            val sourceY = (y + 0.5f) * sourceHeight / targetHeight - 0.5f
            val y0 = sourceY.toInt().coerceIn(0, sourceHeight - 1)
            val y1 = (y0 + 1).coerceAtMost(sourceHeight - 1)
            val fy = (sourceY - y0).coerceIn(0f, 1f)
            for (x in 0 until targetWidth) {
                val sourceX = (x + 0.5f) * sourceWidth / targetWidth - 0.5f
                val x0 = sourceX.toInt().coerceIn(0, sourceWidth - 1)
                val x1 = (x0 + 1).coerceAtMost(sourceWidth - 1)
                val fx = (sourceX - x0).coerceIn(0f, 1f)
                val top = lerp(source[y0 * sourceWidth + x0], source[y0 * sourceWidth + x1], fx)
                val bottom = lerp(source[y1 * sourceWidth + x0], source[y1 * sourceWidth + x1], fx)
                result[y * targetWidth + x] = lerp(top, bottom, fy)
            }
        }
        return result
    }

    private fun lerp(first: Int, second: Int, fraction: Float): Int {
        val a = (first ushr 24 and 0xFF) + (((second ushr 24 and 0xFF) - (first ushr 24 and 0xFF)) * fraction).roundToInt()
        val r = (first ushr 16 and 0xFF) + (((second ushr 16 and 0xFF) - (first ushr 16 and 0xFF)) * fraction).roundToInt()
        val g = (first ushr 8 and 0xFF) + (((second ushr 8 and 0xFF) - (first ushr 8 and 0xFF)) * fraction).roundToInt()
        val b = (first and 0xFF) + (((second and 0xFF) - (first and 0xFF)) * fraction).roundToInt()
        return (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or
            (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    }
}
