package com.zxhhyj.sae.data.media.cache

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import kotlinx.io.files.Path

fun createOhosMediaDataSource(cacheDirectory: String, http: MediaHttpTransport): MediaDataSource {
    val files = FileMediaDataSource(
        http = http,
        cacheDirectory = Path(cacheDirectory),
        resolveLocalPath = { it.removePrefix("file://").removePrefix("file:") },
    )
    return object : MediaDataSource by files {
        override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String {
            // 授权的本地文件通过 /proc/self/fd/<fd> 暴露；realpath 会把它解析回应用无权读取的原路径，
            // 因此这类路径原样交给解码器（fd 本身可读）。
            if (source.uri.startsWith("/proc/")) return source.uri
            return files.localize(source).also {
                if (source.uri.startsWith("http://") || source.uri.startsWith("https://")) onProgress(1f)
            }
        }

    }
}
