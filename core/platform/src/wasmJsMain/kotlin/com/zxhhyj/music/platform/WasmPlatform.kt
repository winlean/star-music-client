@file:OptIn(ExperimentalWasmJsInterop::class)

package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.star_music_ui
import kotlin.js.ExperimentalWasmJsInterop
import org.jetbrains.compose.resources.getFontResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment

/** 浏览器端平台信息；版本号来自构建生成的 BuildInfo.kt。 */
actual object PlatformInfo {
    actual val versionName: String = APP_BUILD_VERSION_NAME
    actual val versionCode: Long = APP_BUILD_VERSION_CODE.toLong()
    actual val sdkInt: Int = 0
    actual val platformName: String = "web"
}

/** 浏览器没有可枚举的外部存储根目录。 */
actual val platformExternalStoragePath: String = ""

/** 浏览器端无本地封面落盘目录，返回空串。 */
actual val coverFilesDirPath: String = ""

actual fun defaultMusicServerUrl(): String =
    if (WEB_UI_TEST) "http://127.0.0.1:18081" else "https://music.zxhhyj.com"

actual val usesMacShortcutSymbols: Boolean
    get() = jsIsMacPlatform()

/** 启动前预加载的 Web 字体；预加载完成前为 null。 / Web font preloaded before composition; null until ready. */
private var preloadedAppFontFamily: FontFamily? = null

@Composable
actual fun appFontFamily(): FontFamily? = preloadedAppFontFamily

/**
 * 在创建 Compose 画布之前把中文字体读进内存，避免 Skiko 默认字体（不含 CJK）先画出一帧豆腐。
 * 只用于 wasm；Android / OHOS 继续用系统字体。
 * Loads the CJK font before the Compose canvas exists so Skiko's default non-CJK font never paints a
 * tofu frame. Web-only; Android and OHOS keep using system fonts.
 */
@OptIn(ExperimentalTextApi::class)
suspend fun preloadAppFontFamily() {
    if (preloadedAppFontFamily != null) return
    val bytes = getFontResourceBytes(getSystemResourceEnvironment(), Res.font.star_music_ui)
    // 文泉驿微米黑只有 Regular，但 Compose 会按 TextStyle 的 fontWeight 匹配字体。
    // 只注册一个 400 时，Bold/SemiBold 文本可能拿不到 CJK 字形而显示空白；这里用同一份
    // 字形注册常用字重，粗体由 Skia 合成，至少保证文字可见。
    // WQY ships only Regular, but Compose matches fonts by the requested fontWeight. Registering
    // just 400 can leave Bold/SemiBold text without CJK glyphs; register the same glyphs for the
    // common weights so Skia synthesizes bold instead of rendering blank text.
    preloadedAppFontFamily = FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
            Font(
                identity = "star-music-wqy-microhei-${weight.weight}",
                data = bytes,
                weight = weight,
                style = FontStyle.Normal,
            )
        },
    )
}

actual fun openUrl(url: String) {
    jsOpenWindow(url)
}

actual fun openMail(mail: String) {
    jsOpenWindow("mailto:$mail")
}

actual fun copyTextToClipboard(text: String) {
    jsCopyText(text)
}

actual object PlatformLog {
    actual fun d(tag: String, message: String) {
        jsLog("debug", tag, message)
    }

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        jsLog("error", tag, if (throwable == null) message else "$message → $throwable")
    }
}

actual fun currentDateParts(): DateParts {
    val parts = jsToday()
    return DateParts(year = jsPart(parts, 0), month = jsPart(parts, 1), day = jsPart(parts, 2))
}

// ---- JS 侧 ----

@JsFun("(url) => { window.open(url, '_blank'); }")
private external fun jsOpenWindow(url: String)

@JsFun("(text) => { navigator.clipboard && navigator.clipboard.writeText(text); }")
private external fun jsCopyText(text: String)

@JsFun("(level, tag, message) => { (console[level] || console.log)(`[${'$'}{tag}] ${'$'}{message}`); }")
private external fun jsLog(level: String, tag: String, message: String)

@JsFun("() => { const d = new Date(); return [d.getFullYear(), d.getMonth() + 1, d.getDate()]; }")
private external fun jsToday(): kotlin.js.JsAny

@JsFun("(arr, i) => arr[i]")
private external fun jsPart(arr: kotlin.js.JsAny, i: Int): Int

@JsFun("() => { const p = (navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || ''; return /mac/i.test(p) && !/iphone|ipad|ipod/i.test(navigator.userAgent || ''); }")
private external fun jsIsMacPlatform(): Boolean
