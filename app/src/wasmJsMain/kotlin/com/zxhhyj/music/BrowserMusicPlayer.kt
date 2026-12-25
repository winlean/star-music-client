@file:OptIn(ExperimentalWasmJsInterop::class, kotlin.time.ExperimentalTime::class)

package com.zxhhyj.music

import com.zxhhyj.sae.domain.model.media.PlaybackSource
import com.zxhhyj.sae.domain.model.playback.PlaybackError
import com.zxhhyj.sae.domain.playback.PlaybackErrorClassifier
import com.zxhhyj.sae.platform.MusicPlayer
import com.zxhhyj.sae.platform.PlaybackHooks
import com.zxhhyj.sae.platform.audio.AudioCapabilities
import com.zxhhyj.sae.platform.audio.AudioDecoderInfo
import com.zxhhyj.sae.platform.audio.AudioOutputInfo
import com.zxhhyj.sae.platform.audio.AudioPipelineInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.js.ExperimentalWasmJsInterop

/**
 * 基于 HTML5 `<audio>` 的播放器。
 *
 * 浏览器不允许直接拿到解码后的 PCM，所以这里不走 SAE 的 PCM 管线，而是把远端 URL
 * 交给 `<audio>` 元素自行解码播放；能力声明里所有 PCM 相关特性（EQ、限幅、变速）
 * 都是 false。
 *
 * 状态回传用轮询而非事件回调：从 Kotlin/Wasm 往 JS 注册回调在互操作上限制较多，
 * 而播放进度本来也就 250ms 量级的精度，轮询足够且实现更简单。
 */
internal class BrowserMusicPlayer(
    private val hooks: PlaybackHooks = PlaybackHooks(),
) : MusicPlayer {

    override val capabilities: AudioCapabilities = AudioCapabilities(volumeControl = true)

    /** 浏览器自行解码与混音，只能探测 `canPlayType`；输出采样率等参数不可见。 / The browser decodes and mixes; only `canPlayType` is observable. */
    private val decoderInfo: AudioDecoderInfo by lazy {
        AudioDecoderInfo(
            backend = "Browser",
            version = null,
            available = true,
            codecs = BROWSER_CODEC_PROBES.filter { (_, mime) -> jsCanPlayType(mime).isNotEmpty() }.map { it.first },
        )
    }

    override fun audioPipelineInfo(): AudioPipelineInfo = AudioPipelineInfo(
        output = AudioOutputInfo(
            backend = "HTML5 Audio",
            sampleRate = null,
            channels = null,
            encoding = null,
            streamActive = !paused.value,
        ),
        decoder = decoderInfo,
    )

    private val paused = MutableStateFlow(true)
    private val progress = MutableStateFlow(0)
    private val duration = MutableStateFlow(0)

    override val pauseFlow: StateFlow<Boolean> = paused.asStateFlow()
    override val currentProgressFlow: StateFlow<Int> = progress.asStateFlow()
    override val songDurationFlow: StateFlow<Int> = duration.asStateFlow()

    override var completionListener: (() -> Unit)? = null
    override var errorListener: ((PlaybackError) -> Unit)? = null

    private val scope = CoroutineScope(Dispatchers.Default)
    private var ticker: Job? = null
    private var completed = false
    private var expiresAtEpochMs: Long? = null

    override fun prepare(source: PlaybackSource, playWhenReady: Boolean) {
        completed = false
        expiresAtEpochMs = source.expiresAtEpochMs
        jsPrepare(source.uri)
        jsSetVolume(hooks.tuning.outputGain().coerceIn(0f, 1f).toDouble())
        progress.value = 0
        duration.value = 0
        paused.value = true
        if (playWhenReady) jsPlay()
        startTicker()
    }

    override fun start() {
        completed = false
        paused.value = false
        jsSetVolume(hooks.tuning.outputGain().coerceIn(0f, 1f).toDouble())
        jsPlay()
        startTicker()
    }

    override fun pause() {
        jsPause()
        paused.value = true
    }

    override fun clearSource() = release()

    override fun seekTo(position: Int) {
        jsSeek(position.toDouble())
        progress.value = position
    }

    override fun release() {
        ticker?.cancel()
        ticker = null
        scope.coroutineContext.cancelChildren()
        jsRelease()
        completed = false
        expiresAtEpochMs = null
        paused.value = true
        progress.value = 0
        duration.value = 0
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (true) {
                paused.value = jsPaused()
                jsSetVolume(hooks.tuning.outputGain().coerceIn(0f, 1f).toDouble())
                val playError = jsTakePlayError()
                if (playError.isNotEmpty()) {
                    paused.value = true
                    errorListener?.invoke(
                        PlaybackErrorClassifier.fromBrowserPlayError(
                            detail = playError,
                            expiresAtEpochMs = expiresAtEpochMs,
                            nowMillis = nowMs(),
                        ),
                    )
                    break
                }
                val errorCode = jsErrorCode()
                if (errorCode != 0) {
                    val error = jsError()
                    paused.value = true
                    errorListener?.invoke(
                        PlaybackErrorClassifier.fromBrowserMediaError(
                            mediaErrorCode = errorCode,
                            detail = error,
                            expiresAtEpochMs = expiresAtEpochMs,
                            nowMillis = nowMs(),
                        ),
                    )
                    jsRelease()
                    break
                }
                duration.value = (jsDuration() * 1000).toInt()
                progress.value = (jsCurrentTime() * 1000).toInt()
                if (jsEnded() && !completed) {
                    completed = true
                    completionListener?.invoke()
                    break
                }
                delay(250)
            }
        }
    }
}

// ---- JS 侧：一个全局 <audio> 元素 ----

@JsFun("""(uri) => {
  const old = globalThis.__smAudio;
  if (old) { old.pause(); old.removeAttribute('src'); old.load(); }
  const a = new Audio();
  globalThis.__smAudio = a;
  a.src = uri;
  a.load();
}""")
private external fun jsPrepare(uri: String)

@JsFun("""() => {
  const a = globalThis.__smAudio;
  if (a) {
    a.__smPlayError = '';
    a.play().catch((e) => {
      if (globalThis.__smAudio === a && e.name !== 'AbortError') a.__smPlayError = String(e.message || e);
    });
  }
}""")
private external fun jsPlay()

@JsFun("() => !globalThis.__smAudio || globalThis.__smAudio.paused")
private external fun jsPaused(): Boolean

@JsFun("""() => {
  const a = globalThis.__smAudio;
  if (!a) return '';
  const error = a.__smPlayError || '';
  a.__smPlayError = '';
  return error;
}""")
private external fun jsTakePlayError(): String

@JsFun("() => { const a = globalThis.__smAudio; if (a) a.pause(); }")
private external fun jsPause()

@JsFun("(v) => { const a = globalThis.__smAudio; if (a) a.volume = v; }")
private external fun jsSetVolume(volume: Double)

@JsFun("(ms) => { const a = globalThis.__smAudio; if (a) a.currentTime = ms / 1000; }")
private external fun jsSeek(ms: Double)

@JsFun("() => { const a = globalThis.__smAudio; return a ? a.currentTime : 0; }")
private external fun jsCurrentTime(): Double

@JsFun("() => { const a = globalThis.__smAudio; return a && isFinite(a.duration) ? a.duration : 0; }")
private external fun jsDuration(): Double

@JsFun("() => { const a = globalThis.__smAudio; return a ? a.ended : false; }")
private external fun jsEnded(): Boolean

@JsFun("() => { const a = globalThis.__smAudio; return a && a.error ? String(a.error.message || a.error.code) : ''; }")
private external fun jsError(): String

@JsFun("() => { const a = globalThis.__smAudio; return a && a.error ? a.error.code : 0; }")
private external fun jsErrorCode(): Int

private fun nowMs(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/** 展示名与探测用 MIME。 / Display name to probed MIME type. */
private val BROWSER_CODEC_PROBES: List<Pair<String, String>> = listOf(
    "FLAC" to "audio/flac",
    "ALAC" to "audio/mp4; codecs=\"alac\"",
    "MP3" to "audio/mpeg",
    "AAC" to "audio/mp4; codecs=\"mp4a.40.2\"",
    "Vorbis" to "audio/ogg; codecs=\"vorbis\"",
    "Opus" to "audio/ogg; codecs=\"opus\"",
    "Opus (WebM)" to "audio/webm; codecs=\"opus\"",
    "PCM (WAV)" to "audio/wav",
)

@JsFun("(mime) => { try { return new Audio().canPlayType(mime) || ''; } catch (e) { return ''; } }")
private external fun jsCanPlayType(mime: String): String

@JsFun("""() => {
  const a = globalThis.__smAudio;
  if (a) { a.pause(); a.removeAttribute('src'); a.load(); globalThis.__smAudio = null; }
}""")
private external fun jsRelease()
