package com.zxhhyj.music.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.data.auth.MusicHttpResponse
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.platform.platformHttpClient
import com.zxhhyj.music.protocol.StarMusicApiPaths
import com.zxhhyj.music.protocol.StarMusicMediaUrls
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cloud_upload_cancel
import com.zxhhyj.music.resources.cloud_upload_cancelled
import com.zxhhyj.music.resources.cloud_upload_cancelling
import com.zxhhyj.music.resources.cloud_upload_completing
import com.zxhhyj.music.resources.cloud_upload_failed
import com.zxhhyj.music.resources.cloud_upload_busy
import com.zxhhyj.music.resources.cloud_upload_invalid_file
import com.zxhhyj.music.resources.cloud_upload_pick_mp3
import com.zxhhyj.music.resources.cloud_upload_preparing
import com.zxhhyj.music.resources.cloud_upload_quota_exceeded
import com.zxhhyj.music.resources.cloud_upload_refresh_failed
import com.zxhhyj.music.resources.cloud_upload_storage_full
import com.zxhhyj.music.resources.cloud_upload_success
import com.zxhhyj.music.resources.cloud_upload_uploading
import com.zxhhyj.sae.data.media.http.DEFAULT_MEDIA_HTTP_CONNECT_TIMEOUT_MS
import com.zxhhyj.sae.data.media.http.DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS
import com.zxhhyj.starmusic.cloud.CloudHttpException
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.LinearProgressIndicator
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.theme.StarTheme
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.content.OutgoingContent
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal val CLOUD_UPLOAD_SUFFIXES: List<String> = listOf("mp3", "flac", "m4a", "mp4", "wav", "wave")

internal enum class CloudUploadPhase {
    Idle, Choosing, Preparing, Uploading, Completing, Cancelling, Success, Cancelled,
    InvalidFile, Failed, RefreshFailed, QuotaExceeded, StorageFull, Busy,
}

internal fun uploadFailurePhase(completed: Boolean, error: Exception): CloudUploadPhase {
    if (completed) return CloudUploadPhase.RefreshFailed
    return when ((error as? CloudHttpException)?.status) {
        402 -> CloudUploadPhase.QuotaExceeded
        507 -> CloudUploadPhase.StorageFull
        429, 503 -> CloudUploadPhase.Busy
        else -> CloudUploadPhase.Failed
    }
}

private val cancellableCloudUploadPhases = setOf(
    CloudUploadPhase.Choosing,
    CloudUploadPhase.Preparing,
    CloudUploadPhase.Uploading,
)
private val errorCloudUploadPhases = setOf(
    CloudUploadPhase.InvalidFile,
    CloudUploadPhase.Failed,
    CloudUploadPhase.QuotaExceeded,
    CloudUploadPhase.StorageFull,
    CloudUploadPhase.Busy,
    CloudUploadPhase.RefreshFailed,
)

/** 扩展名到声明类型；不认识就返回 null，由界面提示不支持。 */
internal fun audioContentTypeOf(fileName: String): String? = when {
    fileName.endsWith(".mp3", ignoreCase = true) -> "audio/mpeg"
    fileName.endsWith(".flac", ignoreCase = true) -> "audio/flac"
    fileName.endsWith(".m4a", ignoreCase = true) -> "audio/mp4"
    fileName.endsWith(".mp4", ignoreCase = true) -> "video/mp4"
    fileName.endsWith(".wav", ignoreCase = true) || fileName.endsWith(".wave", ignoreCase = true) -> "audio/wav"
    else -> null
}

/** 与浏览器 `encodeURIComponent` 一致的 UTF-8 编码，用于 `X-Star-Filename` 请求头。 */
internal fun encodeCloudUploadFileName(fileName: String): String = buildString {
    val hex = "0123456789ABCDEF"
    for (byte in fileName.encodeToByteArray()) {
        val code = byte.toInt() and 0xFF
        val ch = code.toChar()
        if (code < 0x80 && (
                ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' ||
                    ch == '-' || ch == '_' || ch == '.' || ch == '!' || ch == '~' ||
                    ch == '*' || ch == '\'' || ch == '(' || ch == ')'
                )
        ) {
            append(ch)
        } else {
            append('%')
            append(hex[code shr 4])
            append(hex[code and 0x0F])
        }
    }
}

/**
 * 校验上传目标 URL（与 Web 端 `fetch` 上传一致）：
 * 拒绝 userinfo/query/fragment；旧端点必须同源，预签名直传端点须同源或 HTTPS。
 */
internal fun isSafeCloudUploadDestination(server: String, url: String, legacy: Boolean): Boolean {
    val serverUrl = runCatching { Url(server) }.getOrNull() ?: return false
    val destination = runCatching { Url(url) }.getOrNull() ?: return false
    if (destination.user != null || destination.password != null) return false
    if (destination.encodedQuery.isNotEmpty() || url.contains('?') || url.contains('#')) return false
    val normalized = URLBuilder(destination).buildString()
    if (normalized != url) return false
    val sameOrigin = destination.protocol == serverUrl.protocol &&
        destination.host.equals(serverUrl.host, ignoreCase = true) &&
        destination.port == serverUrl.port
    return if (legacy) sameOrigin else (sameOrigin || destination.protocol.name.equals("https", ignoreCase = true))
}

internal interface NativeUploadSource : AutoCloseable {
    val fileName: String
    val sizeBytes: Long
    /** 读取最多 [buffer.size] 字节写入 [buffer] 起点；返回实际字节数，EOF 返回 <= 0。 */
    suspend fun read(buffer: ByteArray): Int
    override fun close()
}

internal sealed interface NativeUploadPickResult {
    data class Selected(val source: NativeUploadSource) : NativeUploadPickResult
    data object Cancelled : NativeUploadPickResult
    data class Failure(val message: String? = null) : NativeUploadPickResult
}

/** 复用共享引擎但禁止跟随 3xx 重定向，避免把 Authorization 头带到重定向目标。 */
private val cloudUploadHttpClient: HttpClient by lazy {
    platformHttpClient.config {
        followRedirects = false
    }
}

internal suspend fun executeNativeCloudUpload(
    source: NativeUploadSource,
    url: String,
    server: String,
    authorization: String,
    declaredContentType: String,
): MusicHttpResponse {
    val legacy = url == server + StarMusicApiPaths.UPLOADS
    require(legacy || StarMusicMediaUrls.isUploadUrl(server, url)) { "Unsupported upload URL" }
    require(isSafeCloudUploadDestination(server, url, legacy)) { "Unsafe upload URL" }
    val contentType = ContentType.parse(declaredContentType)
    val encodedName = encodeCloudUploadFileName(source.fileName)
    val response = cloudUploadHttpClient.request {
        method = HttpMethod.Post
        url(url)
        header(HttpHeaders.Authorization, authorization)
        header("X-Star-Filename", encodedName)
        timeout {
            connectTimeoutMillis = DEFAULT_MEDIA_HTTP_CONNECT_TIMEOUT_MS
            socketTimeoutMillis = DEFAULT_MEDIA_HTTP_READ_TIMEOUT_MS
            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
        }
        setBody(
            object : OutgoingContent.WriteChannelContent() {
                override val contentType: ContentType = contentType
                override val contentLength: Long = source.sizeBytes
                override suspend fun writeTo(channel: ByteWriteChannel) {
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = source.read(buffer)
                        if (read <= 0) break
                        channel.writeFully(buffer, 0, read)
                    }
                    channel.flush()
                }
            },
        )
    }
    val status = response.status.value
    if (status in 300..399) {
        error("Unexpected upload redirect: HTTP $status")
    }
    val body = if (status in 200..299) response.bodyAsText() else ""
    return MusicHttpResponse(status = status, body = body)
}

@Composable
internal fun CloudUploadActionUi(
    phase: CloudUploadPhase,
    busy: Boolean,
    fileName: String,
    onQuotaExceeded: suspend () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    // Another device can consume or reserve space while this account page is open.
    if (phase == CloudUploadPhase.QuotaExceeded) {
        LaunchedEffect(Unit) { onQuotaExceeded() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = !cloudUploadInProgress,
            onClick = onStart,
        ) {
            Text(stringResource(Res.string.cloud_upload_pick_mp3))
        }
        if (busy && phase != CloudUploadPhase.Choosing) {
            LinearProgressIndicator()
        }
        if (busy && phase in cancellableCloudUploadPhases) {
            TextButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = onCancel,
            ) {
                Text(stringResource(Res.string.cloud_upload_cancel))
            }
        }
        val message = when (phase) {
            CloudUploadPhase.Idle, CloudUploadPhase.Choosing -> null
            CloudUploadPhase.Preparing -> stringResource(Res.string.cloud_upload_preparing)
            CloudUploadPhase.Uploading -> stringResource(Res.string.cloud_upload_uploading, fileName)
            CloudUploadPhase.Completing -> stringResource(Res.string.cloud_upload_completing)
            CloudUploadPhase.Cancelling -> stringResource(Res.string.cloud_upload_cancelling)
            CloudUploadPhase.Success -> stringResource(Res.string.cloud_upload_success)
            CloudUploadPhase.Cancelled -> stringResource(Res.string.cloud_upload_cancelled)
            CloudUploadPhase.InvalidFile -> stringResource(Res.string.cloud_upload_invalid_file)
            CloudUploadPhase.QuotaExceeded -> stringResource(Res.string.cloud_upload_quota_exceeded)
            CloudUploadPhase.Busy -> stringResource(Res.string.cloud_upload_busy)
            CloudUploadPhase.StorageFull -> stringResource(Res.string.cloud_upload_storage_full)
            CloudUploadPhase.Failed -> stringResource(Res.string.cloud_upload_failed)
            CloudUploadPhase.RefreshFailed -> stringResource(Res.string.cloud_upload_refresh_failed)
        }
        if (message != null) {
            Text(
                text = message,
                color = if (phase in errorCloudUploadPhases) StarTheme.colors.error else StarTheme.colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 原生端（Android / HarmonyOS）共享的云盘上传流程。 */
@Composable
internal fun NativeCloudUploadAction(
    pickFile: suspend () -> NativeUploadPickResult,
    onQuotaExceeded: suspend () -> Unit,
    onUploaded: suspend () -> Unit,
) {
    val owner = StarMusicAuthRepository.user?.sub ?: return
    val server = StarMusicAuthRepository.sessionServerUrl ?: return
    val generation = StarMusicAuthRepository.sessionGeneration
    key(owner, server, generation) {
        val scope = rememberCoroutineScope()
        val refresh by rememberUpdatedState(onUploaded)
        val picker by rememberUpdatedState(pickFile)
        var phase by remember { mutableStateOf(CloudUploadPhase.Idle) }
        var busy by remember { mutableStateOf(false) }
        var job by remember { mutableStateOf<Job?>(null) }
        var fileName by remember { mutableStateOf("") }

        fun sameAccount(): Boolean = StarMusicAuthRepository.user?.sub == owner &&
            StarMusicAuthRepository.sessionServerUrl == server &&
            StarMusicAuthRepository.sessionGeneration == generation

        fun requireAccount() {
            if (!sameAccount()) throw CancellationException("Account changed")
        }

        fun start() {
            if (cloudUploadInProgress || !sameAccount()) return
            phase = CloudUploadPhase.Choosing
            busy = true
            cloudUploadInProgress = true
            fileName = ""
            job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                var completed = false
                var uploadSource: NativeUploadSource? = null
                try {
                    val picked = picker()
                    requireAccount()
                    when (picked) {
                        NativeUploadPickResult.Cancelled -> {
                            phase = CloudUploadPhase.Cancelled
                            return@launch
                        }
                        is NativeUploadPickResult.Failure -> {
                            phase = CloudUploadPhase.Failed
                            return@launch
                        }
                        is NativeUploadPickResult.Selected -> {
                            uploadSource = picked.source
                        }
                    }
                    val source = uploadSource
                    fileName = source.fileName
                    val declaredType = audioContentTypeOf(source.fileName)
                    if (declaredType == null || source.sizeBytes <= 0L) {
                        phase = CloudUploadPhase.InvalidFile
                        return@launch
                    }
                    currentCoroutineContext().ensureActive()
                    phase = CloudUploadPhase.Preparing
                    StarMusicCloudApi.upload(server, generation, source.sizeBytes) { url, authorization ->
                        requireAccount()
                        currentCoroutineContext().ensureActive()
                        phase = CloudUploadPhase.Uploading
                        executeNativeCloudUpload(
                            source = source,
                            url = url,
                            server = server,
                            authorization = authorization,
                            declaredContentType = declaredType,
                        )
                    }
                    completed = true
                    currentCoroutineContext().ensureActive()
                    requireAccount()
                    phase = CloudUploadPhase.Completing
                    refresh()
                    requireAccount()
                    phase = CloudUploadPhase.Success
                } catch (e: CancellationException) {
                    phase = if (completed) CloudUploadPhase.RefreshFailed else CloudUploadPhase.Cancelling
                    throw e
                } catch (error: Exception) {
                    phase = uploadFailurePhase(completed, error)
                } finally {
                    runCatching { uploadSource?.close() }
                    if (phase == CloudUploadPhase.Cancelling) phase = CloudUploadPhase.Cancelled
                    busy = false
                    cloudUploadInProgress = false
                    job = null
                }
            }
        }

        CloudUploadActionUi(
            phase = phase,
            busy = busy,
            fileName = fileName,
            onQuotaExceeded = onQuotaExceeded,
            onStart = ::start,
            onCancel = {
                phase = CloudUploadPhase.Cancelling
                job?.cancel()
            },
        )
    }
}
