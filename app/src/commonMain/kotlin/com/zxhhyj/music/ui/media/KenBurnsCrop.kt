package com.zxhhyj.music.ui.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize
import kotlin.math.abs
import kotlin.math.round
import kotlin.random.Random

/**
 * KenBurnsView 的逐帧等价实现：按参考库的随机裁切矩形算法生成源/目标矩形，线性插值。
 * 每帧只更新 graphicsLayer 的缩放和位移，让 150px 的模糊封面由渲染层变换，而不是在 Canvas 里重采样整屏。
 * Frame-equivalent KenBurnsView; only the graphicsLayer transform changes per frame instead of resampling
 * the full-screen image on a Canvas.
 */
@Composable
internal fun KenBurnsCrop(
    bitmap: ImageBitmap,
    modifier: Modifier = Modifier,
    paused: Boolean,
) {
    var viewport by remember { mutableStateOf(Size.Zero) }
    val motion = remember(bitmap) { KenBurnsMotion(bitmap.width, bitmap.height) }
    var crop by remember(bitmap) { mutableStateOf(motion.initialCrop()) }

    LaunchedEffect(paused, viewport, bitmap) {
        if (paused || viewport.width <= 0f || viewport.height <= 0f) return@LaunchedEffect
        motion.ensure(viewport)
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val elapsed = (now - lastNanos) / 1_000_000L
                lastNanos = now
                motion.advance(elapsed)
                crop = motion.currentCrop()
            }
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { viewport = it.toSize() }
            .clipToBounds(),
    ) {
        val density = LocalDensity.current
        val bitmapWidth = with(density) { bitmap.width.toDp() }
        val bitmapHeight = with(density) { bitmap.height.toDp() }
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .requiredSize(bitmapWidth, bitmapHeight)
                .graphicsLayer {
                    val current = crop
                    if (current.width <= 0f || current.height <= 0f) return@graphicsLayer
                    val scale = minOf(viewport.width / current.width, viewport.height / current.height)
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = -current.left * scale
                    translationY = -current.top * scale
                },
        )
    }
}

private data class Crop(val left: Float, val top: Float, val width: Float, val height: Float) {
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
}

private class KenBurnsMotion(
    private val drawableWidth: Int,
    private val drawableHeight: Int,
) {
    private var viewport = Size.Zero
    private var source = Crop(0f, 0f, drawableWidth.toFloat(), drawableHeight.toFloat())
    private var target = source
    private var elapsedMs = 0L
    private var initialized = false
    private val random = Random.Default

    fun initialCrop(): Crop = Crop(0f, 0f, drawableWidth.toFloat(), drawableHeight.toFloat())

    fun ensure(viewport: Size) {
        if (viewport.width <= 0f || viewport.height <= 0f) return
        if (!initialized) {
            reset(viewport)
            return
        }
        if (this.viewport == viewport) return
        // RandomTransitionGenerator：只有宽高比变化时重新选源矩形，否则从上一段目标矩形继续。
        val previousTarget = target
        this.viewport = viewport
        elapsedMs = 0
        source = if (sameAspectRatio(previousTarget, viewport)) previousTarget else randomCrop()
        target = randomCrop()
    }

    fun reset(viewport: Size) {
        this.viewport = viewport
        elapsedMs = 0
        source = randomCrop()
        target = randomCrop()
        initialized = true
    }

    fun advance(deltaMs: Long) {
        if (!initialized) return
        elapsedMs += deltaMs
        if (elapsedMs >= TRANSITION_MS) {
            elapsedMs = 0
            source = target
            target = randomCrop()
        }
    }

    fun currentCrop(): Crop {
        if (!initialized) return initialCrop()
        val interpolation = (elapsedMs.toFloat() / TRANSITION_MS).coerceIn(0f, 1f)
        val width = source.width + (target.width - source.width) * interpolation
        val height = source.height + (target.height - source.height) * interpolation
        val centerX = source.centerX + (target.centerX - source.centerX) * interpolation
        val centerY = source.centerY + (target.centerY - source.centerY) * interpolation
        return Crop(centerX - width / 2f, centerY - height / 2f, width, height)
    }

    private fun randomCrop(): Crop {
        val drawableRatio = drawableWidth.toFloat() / drawableHeight
        val viewportRatio = if (viewport.height > 0f) viewport.width / viewport.height else 1f
        val maxCropWidth: Float
        val maxCropHeight: Float
        if (drawableRatio > viewportRatio) {
            maxCropWidth = (drawableHeight / viewport.height) * viewport.width
            maxCropHeight = drawableHeight.toFloat()
        } else {
            maxCropWidth = drawableWidth.toFloat()
            maxCropHeight = (drawableWidth / viewport.width) * viewport.height
        }
        val randomValue = round(random.nextFloat() * 100f) / 100f
        val factor = MIN_RECT_FACTOR + (1f - MIN_RECT_FACTOR) * randomValue
        val width = factor * maxCropWidth
        val height = factor * maxCropHeight
        val widthDiff = (drawableWidth - width).toInt()
        val heightDiff = (drawableHeight - height).toInt()
        val left = if (widthDiff > 0) random.nextInt(widthDiff) else 0
        val top = if (heightDiff > 0) random.nextInt(heightDiff) else 0
        return Crop(left.toFloat(), top.toFloat(), width, height)
    }

    private fun sameAspectRatio(rect: Crop, viewport: Size): Boolean {
        val rectRatio = rect.width / rect.height
        val viewportRatio = viewport.width / viewport.height
        return abs(truncate(rectRatio) - truncate(viewportRatio)) <= 0.01f
    }

    private fun truncate(value: Float): Float = round(value * 1000f) / 1000f

    private companion object {
        const val TRANSITION_MS = 3000L
        const val MIN_RECT_FACTOR = 0.75f
    }
}
