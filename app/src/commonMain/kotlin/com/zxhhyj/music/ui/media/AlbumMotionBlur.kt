package com.zxhhyj.music.ui.media

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 专辑封面动态模糊背景，与 Gitee star-music 的 AlbumMotionBlur 对齐。
 *
 * 封面加载后依次执行：512 上限压缩、RGB565、3x3 亮度取样、白/黑遮罩、150x150、
 * 固定 drawBitmapMesh 网格、RenderScript Toolkit.blur(radius = 25) 等价的 Gaussian blur。
 * [KenBurnsCrop] 复刻 KenBurnsView 1.0.7 的随机裁切过渡（3000ms、LinearInterpolator）。
 * 无封面、本地封面缺失或加载失败时，回退到带柔和光晕的深灰蓝渐变背景，避免全黑。
 */
@Composable
fun AlbumMotionBlur(
    modifier: Modifier,
    whiteObscuration: Color = Color(0x20FFFFFF),
    blackObscuration: Color = Color(0x3C000000),
    albumUrl: String?,
    paused: Boolean,
) {
    val normalizedUrl = albumUrl?.takeIf { it.isNotBlank() }
    val cacheKey = normalizedUrl?.let { "$it|${whiteObscuration.value}|${blackObscuration.value}" }
    val context = LocalPlatformContext.current
    // 按 cacheKey 重置单曲加载状态；displayedHistory 跨切歌保留上一张已就绪背景以实现平滑交叉淡入。
    var coverBitmap by remember(cacheKey) { mutableStateOf(cacheKey?.let(CoverBackdropCache::get)) }
    var loadFailed by remember(cacheKey) { mutableStateOf(false) }
    var bitmapUnsupported by remember(cacheKey) { mutableStateOf(false) }
    val displayedHistory = remember { mutableStateOf<BackdropSnapshot?>(null) }

    LaunchedEffect(cacheKey, context) {
        val url = normalizedUrl ?: return@LaunchedEffect
        val key = cacheKey ?: return@LaunchedEffect
        val cached = CoverBackdropCache.get(key)
        if (cached != null) {
            coverBitmap = cached
            return@LaunchedEffect
        }
        val outcome = withContext(Dispatchers.Default) {
            try {
                val request = ImageRequest.Builder(context)
                    .data(url.toImageModel())
                    .size(Size.ORIGINAL)
                    .build()
                val result = SingletonImageLoader.get(context).execute(request)
                val image = (result as? SuccessResult)?.image
                    ?: return@withContext BackdropLoadOutcome.Failed
                val source = coilImageToImageBitmap(image)
                    ?: return@withContext BackdropLoadOutcome.Unsupported
                BackdropLoadOutcome.Ready(
                    CoverBackdropProcessor.process(source, whiteObscuration, blackObscuration)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                BackdropLoadOutcome.Failed
            }
        }
        when (outcome) {
            is BackdropLoadOutcome.Ready -> {
                CoverBackdropCache.put(key, outcome.bitmap)
                coverBitmap = outcome.bitmap
            }
            BackdropLoadOutcome.Failed -> loadFailed = true
            BackdropLoadOutcome.Unsupported -> bitmapUnsupported = true
        }
    }

    val nextState = resolveDisplayedBackdrop(
        previous = displayedHistory.value?.state,
        normalizedUrl = normalizedUrl,
        cacheKey = cacheKey,
        hasBitmap = coverBitmap != null,
        loadFailed = loadFailed,
        bitmapUnsupported = bitmapUnsupported,
    )
    val nextBitmap = when {
        nextState.mode != BackdropMode.Bitmap -> null
        nextState.cacheKey == cacheKey && coverBitmap != null -> coverBitmap
        else -> displayedHistory.value?.bitmap
    }
    val targetSnapshot = BackdropSnapshot(state = nextState, bitmap = nextBitmap)
    SideEffect {
        if (displayedHistory.value != targetSnapshot) {
            displayedHistory.value = targetSnapshot
        }
    }

    Crossfade(
        targetState = targetSnapshot,
        modifier = modifier,
        animationSpec = tween(durationMillis = BACKDROP_CROSSFADE_MS),
        label = "album_motion_blur_crossfade",
    ) { snapshot ->
        val isCurrent = snapshot.state == targetSnapshot.state
        Box(modifier = Modifier.fillMaxSize()) {
            when (snapshot.state.mode) {
                BackdropMode.Bitmap -> snapshot.bitmap?.let { bitmap ->
                    KenBurnsCrop(
                        bitmap = bitmap,
                        modifier = Modifier.fillMaxSize(),
                        paused = paused || !isCurrent,
                    )
                }

                BackdropMode.RemoteBlur -> snapshot.state.url?.let { url ->
                    // 远程封面尚未完成像素处理或平台不支持位图转换时（如 WasmJS），保留轻量模糊背景。
                    PlaybackFallbackBackdrop(modifier = Modifier.fillMaxSize())
                    AppAsyncImage(
                        modifier = Modifier.fillMaxSize().blur(25.dp, BlurredEdgeTreatment.Unbounded),
                        data = url,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(blackObscuration)
                    )
                }

                BackdropMode.Fallback -> PlaybackFallbackBackdrop(modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * 无封面或封面加载失败时的静态深色氛围渐变背景（无位图与逐帧开销）。
 * 采用低饱和烟熏石墨色阶与柔和单侧主光，避免发灰发污或与前景/桌面壁纸撞色。
 */
@Composable
internal fun PlaybackFallbackBackdrop(
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val maxSide = maxOf(size.width, size.height)
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFF28282C),
                    Color(0xFF1A1A1E),
                    Color(0xFF101013),
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
        )
        // 左上柔和主光，自然托起左侧专辑卡片，避免灰雾感。
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF43424A).copy(alpha = 0.45f),
                    Color(0xFF2C2B32).copy(alpha = 0.16f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.24f, size.height * 0.30f),
                radius = maxSide * 0.68f,
            )
        )
        // 右下弱补光，保持歌词区呼吸感与层次。
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF34343C).copy(alpha = 0.32f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.78f, size.height * 0.76f),
                radius = maxSide * 0.72f,
            )
        )
        // 底部轻暗角，收束画面重心。
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFF09090B).copy(alpha = 0.28f),
                ),
                startY = size.height * 0.55f,
                endY = size.height,
            )
        )
    }
}

private const val BACKDROP_CROSSFADE_MS = 650

internal enum class BackdropMode { Bitmap, RemoteBlur, Fallback }

internal data class BackdropTransitionState(
    val cacheKey: String?,
    val mode: BackdropMode,
    val url: String? = null,
)

private data class BackdropSnapshot(
    val state: BackdropTransitionState,
    val bitmap: ImageBitmap? = null,
)

internal fun resolveBackdropMode(
    albumUrl: String?,
    hasBitmap: Boolean,
    loadFailed: Boolean,
): BackdropMode = when {
    hasBitmap -> BackdropMode.Bitmap
    albumUrl.isNullOrBlank() || isLocalCover(albumUrl) || loadFailed -> BackdropMode.Fallback
    else -> BackdropMode.RemoteBlur
}

internal fun resolveDisplayedBackdrop(
    previous: BackdropTransitionState?,
    normalizedUrl: String?,
    cacheKey: String?,
    hasBitmap: Boolean,
    loadFailed: Boolean,
    bitmapUnsupported: Boolean,
): BackdropTransitionState {
    if (hasBitmap && cacheKey != null) {
        return BackdropTransitionState(cacheKey = cacheKey, mode = BackdropMode.Bitmap, url = normalizedUrl)
    }
    if (normalizedUrl == null || loadFailed) {
        return BackdropTransitionState(cacheKey = null, mode = BackdropMode.Fallback, url = null)
    }
    if (bitmapUnsupported) {
        val mode = resolveBackdropMode(normalizedUrl, hasBitmap = false, loadFailed = false)
        return BackdropTransitionState(
            cacheKey = if (mode == BackdropMode.Fallback) null else cacheKey,
            mode = mode,
            url = if (mode == BackdropMode.Fallback) null else normalizedUrl,
        )
    }
    // 下一首歌位图仍在解码时先保留上一张背景，避免切歌瞬间闪回默认渐变。
    return previous ?: BackdropTransitionState(
        cacheKey = cacheKey,
        mode = resolveBackdropMode(normalizedUrl, hasBitmap = false, loadFailed = false),
        url = normalizedUrl,
    ).let { initial ->
        if (initial.mode == BackdropMode.Fallback) initial.copy(cacheKey = null, url = null) else initial
    }
}

private sealed interface BackdropLoadOutcome {
    data class Ready(val bitmap: ImageBitmap) : BackdropLoadOutcome
    data object Failed : BackdropLoadOutcome
    data object Unsupported : BackdropLoadOutcome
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
        !value.startsWith("blob:", ignoreCase = true) &&
        !value.startsWith("file:", ignoreCase = true) &&
        !value.startsWith("content:", ignoreCase = true)
