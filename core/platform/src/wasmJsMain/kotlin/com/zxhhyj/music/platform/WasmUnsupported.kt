package com.zxhhyj.music.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.MediaReadSession
import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.sae.platform.MediaLibrary
import io.ktor.client.HttpClient
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/**
 * wasm 端不提供的能力。
 *
 * 浏览器未接入原生本地媒体库、文件导入与磁盘缓存，按实际能力返回不支持的实现。
 */
actual fun platformReadFileBytes(path: String): ByteArray? = null

actual fun decodeImageBitmap(bytes: ByteArray): ImageBitmap? = runCatching {
    if (bytes.isEmpty()) return@runCatching null
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()

actual fun encodeImageBitmapToJpeg(image: ImageBitmap, quality: Int): ByteArray? = runCatching {
    Image.makeFromBitmap(image.asSkiaBitmap())
        .encodeToData(EncodedImageFormat.JPEG, quality.coerceIn(0, 100))
        ?.bytes
}.getOrNull()

actual fun createMediaFilePicker(): MediaFilePicker = UnsupportedMediaFilePicker

/**
 * 浏览器没有本地媒体库；返回一个"空但合法"的实现。
 *
 * 这里不能抛异常：启动管线的 media-index 步骤会无条件调用它，抛错会让整个启动失败。
 * 返回空集合 + 空扫描结果，语义上也正确——wasm 端压根没有本地源。
 */
actual fun createMediaLibrary(): MediaLibrary = object : MediaLibrary {
    override val localStoreCapabilities: Set<LocalStoreCapability> = emptySet()
    override suspend fun scanSongs(): List<SongBean> = emptyList()
    override suspend fun readSong(path: String, id: Long?): SongBean? = null
    override fun readTextFile(path: String): String? = null
    override fun writeFile(path: String, bytes: ByteArray): Boolean = false
    override fun deleteFile(path: String): Boolean = false
    override fun exists(path: String): Boolean = false
    override fun fileSize(path: String): Long = 0L
    override fun lastModified(path: String): Long = 0L
    override fun parentPath(path: String): String? = null
    override fun fileNameWithoutExtension(path: String): String = path.substringAfterLast('/')
}

actual val platformLocalStoreCapabilities: Set<LocalStoreCapability> = emptySet()

actual fun createPlatformHttpClient(): HttpClient = createWasmKtorHttpClient()

actual fun createMediaHttpTransport(): MediaHttpTransport =
    createWasmMediaHttpTransport(platformHttpClient)

actual fun createMediaDataSource(http: MediaHttpTransport): MediaDataSource = object : MediaDataSource {
    override suspend fun open(source: PlaybackSource, offset: Long): MediaReadSession =
        throw UnsupportedOperationException("Local media access is not supported in the browser")

    override suspend fun localize(source: PlaybackSource, onProgress: (Float?) -> Unit): String =
        throw UnsupportedOperationException("Local media caching is not supported in the browser")

    override fun listCachedFiles(): Map<String, String> = emptyMap()
}
