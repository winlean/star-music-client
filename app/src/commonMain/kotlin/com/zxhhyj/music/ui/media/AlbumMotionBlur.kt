package com.zxhhyj.music.ui.media

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import com.zxhhyj.music.platform.decodeImageBitmap
import com.zxhhyj.music.platform.platformReadFileBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.component.toImageModel
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations

/**
 * 专辑封面动态模糊背景。
 *
 * 原实现依赖 Android-only 的 `kenburnsview`（KenBurnsView 平移/缩放）+
 * renderscript `Toolkit.blur` + `Canvas.drawBitmapMesh` 水波纹扭曲。
 * 跨平台版本用 Compose 等价能力重写：
 *  - 封面解码：`platformReadFileBytes` + `decodeImageBitmap`（Coil 已移除）
 *  - 慢速缩放：`rememberInfiniteTransition` 模拟 KenBurns 的呼吸感（[paused] 时停止）
 *  - 模糊：`Modifier.blur`（Android 12+ 为 RenderEffect，其它平台走 Skia）
 *  - 暗/亮遮罩：仍按封面采样亮度决定（与原来 3x3 采样 + 平均值/中位数判断一致）
 *
 * PLATFORM: motion blur simplified — 没有 mesh 扭曲，改为缩放 + 高斯模糊；遮罩逻辑保留。
 */
@Composable
fun AlbumMotionBlur(
    modifier: Modifier,
    whiteObscuration: Color = Color(0x20FFFFFF),
    blackObscuration: Color = Color(0x3C000000),
    albumUrl: String?,
    paused: Boolean
) {
    val cacheKey = albumUrl?.let {
        "$it|${whiteObscuration.value}|${blackObscuration.value}"
    }

    // 播放层每次展开都会重新进入组合；从共享缓存取已处理好的封面，避免重新解码 + 模糊。
    // The player layer re-enters composition on every expansion; reuse the processed cover from the
    // shared cache instead of decoding and blurring it again.
    val coilTransformation = remember(whiteObscuration, blackObscuration) {
        createCoverBackdropTransformation(whiteObscuration, blackObscuration)
    }
    if (coilTransformation != null) {
        // 平台提供 Coil Transformation 时优先使用：模糊结果由 Coil 缓存，显示也由 AsyncImage 负责。
        // Prefer the platform Coil transformation: its result is cached and AsyncImage owns display.
        CoilAlbumMotionBlur(
            modifier = modifier,
            albumUrl = albumUrl,
            transformation = coilTransformation,
            paused = paused,
        )
        return
    }

    var coverBitmap by remember(cacheKey) {
        mutableStateOf(cacheKey?.let(CoverBackdropCache::get))
    }

    LaunchedEffect(cacheKey) {
        if (cacheKey == null || coverBitmap != null) return@LaunchedEffect
        val processed = withContext(Dispatchers.Default) {
            albumUrl?.let { path ->
                runCatching {
                    platformReadFileBytes(path)?.let { bytes ->
                        decodeImageBitmap(bytes)?.let { bitmap ->
                            CoverBackdropProcessor.process(bitmap, whiteObscuration, blackObscuration)
                        }
                    }
                }.getOrNull()
            }
        }
        if (processed != null) {
            CoverBackdropCache.put(cacheKey, processed)
            coverBitmap = processed
        }
    }

    Box(modifier = modifier) {
        Crossfade(
            targetState = coverBitmap,
            animationSpec = tween(durationMillis = 500),
            label = "album_cover"
        ) { bitmap ->
            val coverModifier = Modifier.fillMaxSize()
            if (bitmap != null) {
                KenBurnsCrop(
                    bitmap = bitmap,
                    modifier = coverModifier,
                    paused = paused,
                )
            } else if (albumUrl != null && !isLocalCover(albumUrl)) {
                // 远程封面没有本地字节可处理时，仍然模糊后再显示，避免闪出原图。
                // Remote covers without local bytes are blurred before display so raw artwork never flashes.
                AppAsyncImage(
                    modifier = coverModifier.blur(25.dp, BlurredEdgeTreatment.Unbounded),
                    data = albumUrl,
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(blackObscuration)
                )
            }
        }
    }
}

@Composable
private fun CoilAlbumMotionBlur(
    modifier: Modifier,
    albumUrl: String?,
    transformation: coil3.transform.Transformation,
    paused: Boolean,
) {
    val context = LocalPlatformContext.current
    val request = remember(albumUrl, transformation, context) {
        ImageRequest.Builder(context)
            .data(albumUrl?.toImageModel())
            .size(512, 512)
            .transformations(transformation)
            .crossfade(500)
            .build()
    }
    val motion = rememberInfiniteTransition(label = "coil_cover_motion")
    val scale by motion.animateFloat(
        initialValue = 1f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "coil_cover_scale",
    )
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.graphicsLayer {
            val appliedScale = if (paused) 1f else scale
            scaleX = appliedScale
            scaleY = appliedScale
        },
    )
}

/** 已处理封面背景的小型主线程缓存；播放层展开、迷你条和页面重建共享。 / Small main-thread cache for processed backdrops shared by the player layer, mini bar and recompositions. */
private object CoverBackdropCache {
    private const val MAX_ENTRIES = 4
    private val entries = mutableMapOf<String, ImageBitmap>()
    private val order = ArrayDeque<String>()

    fun get(key: String): ImageBitmap? = entries[key]

    fun put(key: String, bitmap: ImageBitmap) {
        if (entries.put(key, bitmap) == null) {
            order.addLast(key)
            while (order.size > MAX_ENTRIES) {
                entries.remove(order.removeFirst())
            }
        }
    }
}

private fun isLocalCover(value: String): Boolean =
    !value.startsWith("http://", ignoreCase = true) &&
        !value.startsWith("https://", ignoreCase = true) &&
        !value.startsWith("data:", ignoreCase = true) &&
        !value.startsWith("content:", ignoreCase = true)
