package com.zxhhyj.music.ui.component


import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.img_nothing_cover
import com.zxhhyj.ui.basic.StarImageSurface
import org.jetbrains.compose.resources.painterResource
import okio.Path.Companion.toPath

/**
 * 封面图组件：commonMain 直接使用 Coil，由各平台的 Gradle 构建解析对应平台的 Coil 产物。 * Cover image backed directly by Coil in commonMain; each Gradle build resolves its own Coil variant.
 */
@Composable
fun AppAsyncImage(
    modifier: Modifier = Modifier,
    data: Any?,
    onClick: (() -> Unit)? = null,
    placeholder: Painter = painterResource(Res.drawable.img_nothing_cover),
) {
    val clickableModifier = onClick?.let { callback -> Modifier.clickable(onClick = callback) } ?: Modifier
    StarImageSurface(modifier = modifier) {
        val imageModifier = Modifier.fillMaxSize().then(clickableModifier)
        if (data == null || (data is String && data.isBlank())) {
            Image(placeholder, contentDescription = null, modifier = imageModifier, contentScale = ContentScale.Crop)
            return@StarImageSurface
        }
        val context = LocalPlatformContext.current
        val request = remember(data, context) {
            ImageRequest.Builder(context)
                .data(data.toImageModel())
                .crossfade(300)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier = imageModifier,
            placeholder = placeholder,
            error = placeholder,
            fallback = placeholder,
            contentScale = ContentScale.Crop,
        )
    }
}

/** 本地路径使用结构化 Path，避免标题里的 #/% 被当成 URI 语法；网络封面保持原模型。/ Use structured local paths so #/% in titles are not URI syntax; remote artwork keeps its model. */
fun Any?.toImageModel(): Any? {
    val value = this as? String ?: return this
    if (
        value.startsWith("data:", ignoreCase = true) ||
        value.startsWith("blob:", ignoreCase = true) ||
        value.startsWith("http://", ignoreCase = true) ||
        value.startsWith("https://", ignoreCase = true) ||
        value.startsWith("file:", ignoreCase = true) ||
        value.startsWith("content:", ignoreCase = true)
    ) {
        return value
    }
    val normalized = value.replace('\\', '/')
    return normalized.toPath()
}
