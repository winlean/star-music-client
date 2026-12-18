package com.zxhhyj.music.ui.media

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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.component.toImageModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 专辑封面动态模糊背景，与 Gitee star-music 的 AlbumMotionBlur 对齐。
 *
 * 封面加载后依次执行：512 上限压缩、RGB565、3x3 亮度取样、白/黑遮罩、150x150、
 * 固定 drawBitmapMesh 网格、RenderScript Toolkit.blur(radius = 25) 等价的 Gaussian blur。
 * [KenBurnsCrop] 复刻 KenBurnsView 1.0.7 的随机裁切过渡（3000ms、LinearInterpolator）。
 */
@Composable
fun AlbumMotionBlur(
    modifier: Modifier,
    whiteObscuration: Color = Color(0x20FFFFFF),
    blackObscuration: Color = Color(0x3C000000),
    albumUrl: String?,
    paused: Boolean,
) {
    val cacheKey = albumUrl?.let { "$it|${whiteObscuration.value}|${blackObscuration.value}" }
    val context = LocalPlatformContext.current
    var coverBitmap by remember { mutableStateOf(cacheKey?.let(CoverBackdropCache::get)) }

    LaunchedEffect(cacheKey, context) {
        if (cacheKey == null || albumUrl == null) return@LaunchedEffect
        if (CoverBackdropCache.get(cacheKey) != null) {
            coverBitmap = CoverBackdropCache.get(cacheKey)
            return@LaunchedEffect
        }
        val processed = withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(albumUrl.toImageModel())
                    .size(Size.ORIGINAL)
                    .build()
                val result = SingletonImageLoader.get(context).execute(request)
                val image = (result as? SuccessResult)?.image ?: return@runCatching null
                val source = coilImageToImageBitmap(image) ?: return@runCatching null
                CoverBackdropProcessor.process(source, whiteObscuration, blackObscuration)
            }.getOrNull()
        }
        if (processed != null) {
            CoverBackdropCache.put(cacheKey, processed)
            coverBitmap = processed
        }
    }

    Box(modifier = modifier) {
        val bitmap = coverBitmap
        if (bitmap != null) {
            KenBurnsCrop(
                bitmap = bitmap,
                modifier = Modifier.fillMaxSize(),
                paused = paused,
            )
        } else if (albumUrl != null && !isLocalCover(albumUrl)) {
            // 图片尚未完成加载或平台不支持像素处理时，保留现有的轻量降级背景。
            AppAsyncImage(
                modifier = Modifier.fillMaxSize().blur(25.dp, BlurredEdgeTreatment.Unbounded),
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

/** 已处理封面背景的小型主线程缓存；播放层展开、迷你条和页面重建共享。 */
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
