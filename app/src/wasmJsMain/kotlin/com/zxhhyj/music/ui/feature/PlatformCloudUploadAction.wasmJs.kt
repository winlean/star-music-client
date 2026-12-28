@file:OptIn(ExperimentalWasmJsInterop::class)

package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.zxhhyj.music.data.auth.MusicHttpResponse
import com.zxhhyj.music.data.auth.StarMusicAuthRepository
import com.zxhhyj.music.data.media.StarMusicCloudApi
import com.zxhhyj.music.protocol.StarMusicApiPaths
import com.zxhhyj.music.protocol.StarMusicMediaUrls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny

@Composable
internal actual fun PlatformCloudUploadAction(
    onQuotaExceeded: suspend () -> Unit,
    onUploaded: suspend () -> Unit,
) {
    val owner = StarMusicAuthRepository.user?.sub ?: return
    val server = StarMusicAuthRepository.sessionServerUrl ?: return
    val generation = StarMusicAuthRepository.sessionGeneration
    key(owner, server, generation) {
        val scope = rememberCoroutineScope()
        val refresh by rememberUpdatedState(onUploaded)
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

        fun chooseFile() {
            if (cloudUploadInProgress || !sameAccount()) return
            // The file input must open synchronously in the browser's user-activation event.
            val picker = jsOpenMp3Picker()
            phase = CloudUploadPhase.Choosing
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
                            phase = CloudUploadPhase.Cancelled
                            return@launch
                        }
                        1 -> Unit
                        else -> error("File picker unavailable")
                    }
                    fileName = jsFileName(picker)
                    val sizeBytes = jsFileSize(picker).toLong()
                    val declaredType = audioContentTypeOf(fileName)
                    if (declaredType == null || sizeBytes <= 0L) {
                        phase = CloudUploadPhase.InvalidFile
                        return@launch
                    }
                    currentCoroutineContext().ensureActive()
                    phase = CloudUploadPhase.Preparing
                    StarMusicCloudApi.upload(server, generation, sizeBytes) { url, authorization ->
                        requireAccount()
                        currentCoroutineContext().ensureActive()
                        val legacy = url == server + StarMusicApiPaths.UPLOADS
                        require(legacy || StarMusicMediaUrls.isUploadUrl(server, url))
                        phase = CloudUploadPhase.Uploading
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
                    jsDisposePicker(picker)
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
            onStart = ::chooseFile,
            onCancel = {
                phase = CloudUploadPhase.Cancelling
                job?.cancel()
            },
        )
    }
}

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

// 浏览器大文件上传直接传 File.slice 给 fetch，避免把整首音频拷贝进 Wasm 线性内存；其余请求均走 Ktor。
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
