@file:OptIn(ExperimentalWasmJsInterop::class)

package com.zxhhyj.music.ui.feature

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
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
import com.zxhhyj.music.protocol.StarMusicApiPaths
import com.zxhhyj.music.protocol.StarMusicMediaUrls
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.cloud_upload_cancel
import com.zxhhyj.music.resources.cloud_upload_cancelled
import com.zxhhyj.music.resources.cloud_upload_cancelling
import com.zxhhyj.music.resources.cloud_upload_completing
import com.zxhhyj.music.resources.cloud_upload_failed
import com.zxhhyj.music.resources.cloud_upload_invalid_file
import com.zxhhyj.music.resources.cloud_upload_pick_mp3
import com.zxhhyj.music.resources.cloud_upload_preparing
import com.zxhhyj.music.resources.cloud_upload_refresh_failed
import com.zxhhyj.music.resources.cloud_upload_success
import com.zxhhyj.music.resources.cloud_upload_uploading
import com.zxhhyj.ui.basic.Button
import com.zxhhyj.ui.basic.LinearProgressIndicator
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.TextButton
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny

private enum class UploadPhase {
    Idle, Choosing, Preparing, Uploading, Completing, Cancelling, Success, Cancelled,
    InvalidFile, Failed, RefreshFailed,
}

@Composable
internal actual fun PlatformCloudUploadAction(onUploaded: suspend () -> Unit) {
    val owner = StarMusicAuthRepository.user?.sub ?: return
    val server = StarMusicAuthRepository.sessionServerUrl ?: return
    val generation = StarMusicAuthRepository.sessionGeneration
    key(owner, server, generation) {
        val scope = rememberCoroutineScope()
        val refresh by rememberUpdatedState(onUploaded)
        var phase by remember { mutableStateOf(UploadPhase.Idle) }
        var busy by remember { mutableStateOf(false) }
        var job by remember { mutableStateOf<Job?>(null) }
        var fileName by remember { mutableStateOf("") }

        fun sameAccount(): Boolean = StarMusicAuthRepository.user?.sub == owner &&
            StarMusicAuthRepository.sessionServerUrl == server &&
            StarMusicAuthRepository.sessionGeneration == generation

        fun requireAccount() {
            if (!sameAccount()) throw CancellationException("Account changed")
        }

        fun chooseFile() {
            if (cloudUploadInProgress || !sameAccount()) return
            // The file input must open synchronously in the browser's user-activation event.
            val picker = jsOpenMp3Picker()
            phase = UploadPhase.Choosing
            busy = true
            cloudUploadInProgress = true
            fileName = ""
            job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                var completed = false
                try {
                    while (jsPickerState(picker) == 0) {
                        requireAccount()
                        delay(50)
                    }
                    requireAccount()
                    when (jsPickerState(picker)) {
                        2 -> {
                            phase = UploadPhase.Cancelled
                            return@launch
                        }
                        1 -> Unit
                        else -> error("File picker unavailable")
                    }
                    fileName = jsFileName(picker)
                    val sizeBytes = jsFileSize(picker).toLong()
                    val declaredType = audioContentTypeOf(fileName)
                    if (declaredType == null || sizeBytes <= 0L) {
                        phase = UploadPhase.InvalidFile
                        return@launch
                    }
                    currentCoroutineContext().ensureActive()
                    phase = UploadPhase.Preparing
                    StarMusicCloudApi.upload(server, generation, sizeBytes) { url, authorization ->
                        requireAccount()
                        currentCoroutineContext().ensureActive()
                        val legacy = url == server + StarMusicApiPaths.UPLOADS
                        require(legacy || StarMusicMediaUrls.isUploadUrl(server, url))
                        phase = UploadPhase.Uploading
                        val upload = jsStartRawPost(picker, url, server, authorization, legacy, declaredType)
                        try {
                            while (jsUploadState(upload) == 0) {
                                requireAccount()
                                delay(50)
                            }
                            requireAccount()
                            check(jsUploadState(upload) == 1)
                            MusicHttpResponse(jsUploadStatus(upload), jsUploadBody(upload))
                        } finally {
                            jsAbortUpload(upload)
                        }
                    }
                    completed = true
                    currentCoroutineContext().ensureActive()
                    requireAccount()
                    phase = UploadPhase.Completing
                    refresh()
                    requireAccount()
                    phase = UploadPhase.Success
                } catch (e: CancellationException) {
                    phase = if (completed) UploadPhase.RefreshFailed else UploadPhase.Cancelling
                    throw e
                } catch (_: Exception) {
                    phase = if (completed) UploadPhase.RefreshFailed else UploadPhase.Failed
                } finally {
                    jsDisposePicker(picker)
                    if (phase == UploadPhase.Cancelling) phase = UploadPhase.Cancelled
                    busy = false
                    cloudUploadInProgress = false
                    job = null
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = !cloudUploadInProgress,
                onClick = ::chooseFile,
            ) {
                Text(stringResource(Res.string.cloud_upload_pick_mp3))
            }
            if (busy && phase != UploadPhase.Choosing) {
                LinearProgressIndicator()
            }
            if (busy && phase in cancellablePhases) {
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        phase = UploadPhase.Cancelling
                        job?.cancel()
                    },
                ) {
                    Text(stringResource(Res.string.cloud_upload_cancel))
                }
            }
            val message = when (phase) {
                UploadPhase.Idle, UploadPhase.Choosing -> null
                UploadPhase.Preparing -> stringResource(Res.string.cloud_upload_preparing)
                UploadPhase.Uploading -> stringResource(Res.string.cloud_upload_uploading, fileName)
                UploadPhase.Completing -> stringResource(Res.string.cloud_upload_completing)
                UploadPhase.Cancelling -> stringResource(Res.string.cloud_upload_cancelling)
                UploadPhase.Success -> stringResource(Res.string.cloud_upload_success)
                UploadPhase.Cancelled -> stringResource(Res.string.cloud_upload_cancelled)
                UploadPhase.InvalidFile -> stringResource(Res.string.cloud_upload_invalid_file)
                UploadPhase.Failed -> stringResource(Res.string.cloud_upload_failed)
                UploadPhase.RefreshFailed -> stringResource(Res.string.cloud_upload_refresh_failed)
            }
            if (message != null) {
                Text(
                    text = message,
                    color = if (phase in errorPhases) StarTheme.colors.error else StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.caption,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 扩展名到声明类型；不认识就返回 null，由界面提示不支持。 */
internal fun audioContentTypeOf(fileName: String): String? = when {
    fileName.endsWith(".mp3", ignoreCase = true) -> "audio/mpeg"
    fileName.endsWith(".flac", ignoreCase = true) -> "audio/flac"
    fileName.endsWith(".m4a", ignoreCase = true) -> "audio/mp4"
    fileName.endsWith(".mp4", ignoreCase = true) -> "video/mp4"
    fileName.endsWith(".wav", ignoreCase = true) || fileName.endsWith(".wave", ignoreCase = true) -> "audio/wav"
    else -> null
}

private val cancellablePhases = setOf(UploadPhase.Choosing, UploadPhase.Preparing, UploadPhase.Uploading)
private val errorPhases = setOf(UploadPhase.InvalidFile, UploadPhase.Failed, UploadPhase.RefreshFailed)

@JsFun("""() => {
  const input = document.createElement('input');
  const h = { input, file: null, pickerState: 0 };
  input.type = 'file';
  input.accept = '.mp3,.flac,.m4a,.wav,.mp4,audio/*,video/mp4';
  input.multiple = false;
  input.style.display = 'none';
  const finish = (state, file = null) => {
    if (h.pickerState !== 0) return;
    h.file = file;
    h.pickerState = state;
    input.remove();
    h.input = null;
  };
  input.addEventListener('change', () => {
    const file = input.files && input.files[0];
    finish(file ? 1 : 2, file || null);
  }, { once: true });
  input.addEventListener('cancel', () => finish(2), { once: true });
  try {
    document.body.appendChild(input);
    input.click();
  } catch (_) {
    finish(3);
  }
  return h;
}""")
private external fun jsOpenMp3Picker(): JsAny

@JsFun("(h) => h.pickerState")
private external fun jsPickerState(h: JsAny): Int

@JsFun("(h) => h.file.name")
private external fun jsFileName(h: JsAny): String

@JsFun("(h) => h.file.size")
private external fun jsFileSize(h: JsAny): Double

@JsFun("""(picker, url, server, authorization, legacy, contentType) => {
  const h = { state: 0, status: 0, body: '', controller: new AbortController() };
  try {
    const destination = new URL(url);
    const sameOrigin = destination.origin === new URL(server).origin;
    if (destination.href !== url || destination.username || destination.password || destination.search || destination.hash ||
        (legacy ? !sameOrigin : (!sameOrigin && destination.protocol !== 'https:'))) throw new Error();
    fetch(destination.href, {
      method: 'POST',
      mode: 'cors',
      credentials: 'omit',
      redirect: 'error',
      referrerPolicy: 'no-referrer',
      headers: {
        'Authorization': authorization,
        'Content-Type': contentType,
        'X-Star-Filename': encodeURIComponent(picker.file.name)
      },
      body: picker.file.slice(0, picker.file.size, contentType),
      signal: h.controller.signal
    }).then(async response => {
      h.status = response.status;
      if (response.ok) h.body = await response.text();
      h.state = 1;
    }).catch(() => { h.state = 2; });
  } catch (_) {
    h.state = 2;
  }
  return h;
}""")
private external fun jsStartRawPost(
    picker: JsAny,
    url: String,
    server: String,
    authorization: String,
    legacy: Boolean,
    contentType: String,
): JsAny

@JsFun("(h) => h.state")
private external fun jsUploadState(h: JsAny): Int

@JsFun("(h) => h.status")
private external fun jsUploadStatus(h: JsAny): Int

@JsFun("(h) => h.body")
private external fun jsUploadBody(h: JsAny): String

@JsFun("(h) => h.controller.abort()")
private external fun jsAbortUpload(h: JsAny)

@JsFun("""(h) => {
  h.pickerState = 2;
  if (h.input) h.input.remove();
  h.input = null;
  h.file = null;
}""")
private external fun jsDisposePicker(h: JsAny)
