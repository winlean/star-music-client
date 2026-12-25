package com.zxhhyj.music.ui.media

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.toSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.round
import kotlin.random.Random

/**
 * KenBurnsView 的平滑实现：按随机裁切矩形线性插值，每帧只更新 graphicsLayer 的缩放与位移。
 * 窗口尺寸变化时保持当前焦点与缩放比例连续重投影，不重启帧循环也不重新随机跳转，
 * 并在绘制层按覆盖比例（cover）钳制边界，避免缩放窗口时背景闪烁、跳切或露边。
 */
@Composable
internal fun KenBurnsCrop(
    bitmap: ImageBitmap,
    modifier: Modifier = Modifier,
    paused: Boolean,
) {
    val motion = remember(bitmap) { KenBurnsMotion(bitmap.width, bitmap.height) }
    var viewport by remember { mutableStateOf(Size.Zero) }
    var crop by remember(bitmap) { mutableStateOf(motion.initialCrop()) }

    LaunchedEffect(paused, bitmap) {
        if (paused) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val elapsed = (now - lastNanos) / 1_000_000L
                lastNanos = now
                if (motion.hasViewport) {
                    motion.advance(elapsed)
                    crop = motion.currentCrop()
                }
            }
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { intSize ->
                val nextSize = intSize.toSize()
                viewport = nextSize
                motion.updateViewport(nextSize)
                crop = motion.currentCrop()
            }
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
                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                .size(bitmapWidth, bitmapHeight)
                .graphicsLayer {
                    val current = crop
                    val viewWidth = viewport.width
                    val viewHeight = viewport.height
                    if (current.width <= 0f || current.height <= 0f || viewWidth <= 0f || viewHeight <= 0f) {
                        return@graphicsLayer
                    }
                    // 使用外层 Box 的 viewport 尺寸（而非 Image 自身 requiredSize）计算 cover 缩放并钳制边界，任意帧都不露边。
                    val minCoverScale = maxOf(viewWidth / bitmap.width, viewHeight / bitmap.height)
                    val cropScale = maxOf(viewWidth / current.width, viewHeight / current.height)
                    val finalScale = maxOf(cropScale, minCoverScale)
                    val drawnWidth = bitmap.width * finalScale
                    val drawnHeight = bitmap.height * finalScale
                    scaleX = finalScale
                    scaleY = finalScale
                    transformOrigin = TransformOrigin(0f, 0f)
                    translationX = (viewWidth / 2f - current.centerX * finalScale)
                        .coerceIn(viewWidth - drawnWidth, 0f)
                    translationY = (viewHeight / 2f - current.centerY * finalScale)
                        .coerceIn(viewHeight - drawnHeight, 0f)
                },
        )
    }
}

internal data class Crop(val left: Float, val top: Float, val width: Float, val height: Float) {
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
}

internal class KenBurnsMotion(
    private val drawableWidth: Int,
    private val drawableHeight: Int,
    private val random: Random = Random.Default,
) {
    private var viewport = Size.Zero
    private var source = Crop(0f, 0f, drawableWidth.toFloat(), drawableHeight.toFloat())
    private var target = source
    private var elapsedMs = 0L
    private var initialized = false

    val hasViewport: Boolean get() = initialized && viewport.width > 0f && viewport.height > 0f

    fun initialCrop(): Crop = Crop(0f, 0f, drawableWidth.toFloat(), drawableHeight.toFloat())

    /**
     * 更新视口尺寸而不打断动画：保留当前 source / target 的中心点与缩放系数，
     * 仅按新宽高比重新适配裁切框并钳制在图片边界内，消除拖拽改窗时的随机跳切。
     */
    fun updateViewport(nextViewport: Size) {
        if (nextViewport.width <= 0f || nextViewport.height <= 0f) return
        if (!initialized) {
            viewport = nextViewport
            elapsedMs = 0L
            source = randomCrop()
            target = randomCrop()
            initialized = true
            return
        }
        if (viewport == nextViewport) return
        val previousMax = maxCropSize(viewport)
        viewport = nextViewport
        val nextMax = maxCropSize(viewport)
        source = refitCrop(source, previousMax, nextMax)
        target = refitCrop(target, previousMax, nextMax)
    }

    fun advance(deltaMs: Long) {
        if (!initialized || deltaMs <= 0L) return
        elapsedMs += deltaMs
        if (elapsedMs >= TRANSITION_MS) {
            elapsedMs = 0L
            source = target
            target = randomCrop()
        }
    }

    fun currentCrop(): Crop {
        if (!initialized) return initialCrop()
        val linear = (elapsedMs.toFloat() / TRANSITION_MS).coerceIn(0f, 1f)
        // 余弦 S 曲线缓动：起止速度为 0，模拟真实镜头缓缓推进、柔和换向，消除匀速折返的机械感。
        val interpolation = (0.5 - 0.5 * cos(PI * linear)).toFloat()
        val width = source.width + (target.width - source.width) * interpolation
        val height = source.height + (target.height - source.height) * interpolation
        val centerX = source.centerX + (target.centerX - source.centerX) * interpolation
        val centerY = source.centerY + (target.centerY - source.centerY) * interpolation
        return clampedCrop(centerX, centerY, width, height)
    }

    private fun refitCrop(crop: Crop, previousMax: Pair<Float, Float>, nextMax: Pair<Float, Float>): Crop {
        val factor = maxOf(
            if (previousMax.first > 0f) crop.width / previousMax.first else 1f,
            if (previousMax.second > 0f) crop.height / previousMax.second else 1f,
        ).coerceIn(MIN_RECT_FACTOR, 1f)
        return clampedCrop(
            centerX = crop.centerX,
            centerY = crop.centerY,
            width = factor * nextMax.first,
            height = factor * nextMax.second,
        )
    }

    private fun clampedCrop(centerX: Float, centerY: Float, width: Float, height: Float): Crop {
        val safeWidth = width.coerceIn(1f, drawableWidth.toFloat())
        val safeHeight = height.coerceIn(1f, drawableHeight.toFloat())
        val maxLeft = (drawableWidth - safeWidth).coerceAtLeast(0f)
        val maxTop = (drawableHeight - safeHeight).coerceAtLeast(0f)
        val left = (centerX - safeWidth / 2f).coerceIn(0f, maxLeft)
        val top = (centerY - safeHeight / 2f).coerceIn(0f, maxTop)
        return Crop(left, top, safeWidth, safeHeight)
    }

    private fun maxCropSize(size: Size): Pair<Float, Float> {
        val drawableRatio = drawableWidth.toFloat() / drawableHeight
        val viewportRatio = if (size.height > 0f) size.width / size.height else 1f
        return if (drawableRatio > viewportRatio) {
            ((drawableHeight / size.height) * size.width) to drawableHeight.toFloat()
        } else {
            drawableWidth.toFloat() to ((drawableWidth / size.width) * size.height)
        }
    }

    private fun randomCrop(): Crop {
        val (maxCropWidth, maxCropHeight) = maxCropSize(viewport)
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

    private companion object {
        const val TRANSITION_MS = 6500L
        const val MIN_RECT_FACTOR = 0.75f
    }
}
