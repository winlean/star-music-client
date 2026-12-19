package com.zxhhyj.music.platform

import com.zxhhyj.sae.data.media.MediaDataSource
import com.zxhhyj.sae.data.media.cache.createOhosMediaDataSource
import com.zxhhyj.sae.data.media.http.MediaHttpRequest
import com.zxhhyj.sae.data.media.http.MediaHttpResponse
import com.zxhhyj.sae.data.media.http.MediaHttpResponseInfo
import com.zxhhyj.sae.data.media.http.MediaHttpTransport
import com.zxhhyj.sae.data.media.http.OhosMediaHttpTransport
import com.zxhhyj.sae.data.media.metadata.TagLibMetadataAdapter
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.platform.LocalMediaLibrary
import com.zxhhyj.sae.platform.LocalStoreProfiles
import com.zxhhyj.sae.platform.MediaLibrary
import kotlinx.io.Sink

/** 本地库已选的根（文件或文件夹 URI），一行一个；只存引用，不存媒体本身。
*/
internal const val localRootsPath: String = "/data/storage/el2/base/files/local_roots.txt"

actual fun createMediaLibrary(): MediaLibrary = LocalMediaLibrary(
    metadataReader = TagLibMetadataAdapter,
    access = OhosLocalMedia,
    rootsFile = localRootsPath,
)

actual val platformLocalStoreCapabilities: Set<LocalStoreCapability> get() = LocalStoreProfiles.harmony

/**
 * 带请求体的控制面 JSON 走 ArkTS 的 Network Kit；媒体字节流仍走 C API 的流式传输。
 */
actual fun createMediaHttpTransport(): MediaHttpTransport = OhosCloudHttpTransport

private object OhosCloudHttpTransport : MediaHttpTransport {
    override suspend fun execute(
        request: MediaHttpRequest,
        responseSink: Sink,
        onProgress: (Float?) -> Unit,
    ): MediaHttpResponseInfo {
        val body = request.body
        if (body != null) {
            val response = OhosJsonHttp.request(request.method, request.url, request.headers, body)
            val bytes = response.body.encodeToByteArray()
            responseSink.write(bytes)
            onProgress(1f)
            return MediaHttpResponseInfo(response.status, bytes.size.toLong(), bytes.size.toLong())
        }
        return OhosMediaHttpTransport.execute(request, responseSink, onProgress)
    }

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): MediaHttpResponse = if (body != null) {
        OhosJsonHttp.request(method, url, headers, body)
    } else {
        OhosMediaHttpTransport.request(method, url, headers, body)
    }
}

actual fun createMediaDataSource(http: MediaHttpTransport): MediaDataSource =
    createOhosMediaDataSource(
        "/data/storage/el2/base/files/$PLAYBACK_CACHE_DIR_NAME",
        http,
        reopenLocal = { uri -> mediaLibrary.resolvePlaybackUri(uri) },
    )
