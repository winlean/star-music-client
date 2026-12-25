package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

/**
 * 平台信息（替代 PackageManager / Build 等 Android API）。
 */
expect object PlatformInfo {
    val versionName: String
    val versionCode: Long

    /** Android SDK_INT；非 Android 平台返回 0。 */
    val sdkInt: Int

    /** "android" / "ohos" / "web" */
    val platformName: String
}

/**
 * 外部存储根目录（Android: /storage/emulated/0；HarmonyOS: 空串，路径由授权 URI 提供）。
 * 用于把文件绝对路径裁剪成用户可读的相对路径。
 */
expect val platformExternalStoragePath: String

/**
 * 封面缓存目录（Android / HarmonyOS: 应用目录下 cover-v1；Web: 空串，表示不落盘）。
 */
expect val coverFilesDirPath: String

/** 默认 Star Music API 地址（HTTPS），可在账号页覆盖。 */
expect fun defaultMusicServerUrl(): String

/** 快捷键说明是否使用 macOS 键符（⌘ / ⌥）；其余平台使用 Ctrl / Alt。 */
expect val usesMacShortcutSymbols: Boolean

/** 当前平台 UI 字体；HarmonyOS 使用预置的 HarmonyOS Sans SC。 */
@Composable
expect fun appFontFamily(): FontFamily?


/**
 * 在系统浏览器中打开链接。
 */
expect fun openUrl(url: String)

/**
 * 打开系统邮件客户端。
 */
expect fun openMail(mail: String)

/**
 * 复制文本到剪贴板。
 */
expect fun copyTextToClipboard(text: String)

/**
 * 平台日志。
 */
expect object PlatformLog {
    fun d(tag: String, message: String)
    fun e(tag: String, message: String, throwable: Throwable? = null)
}

/**
 * 当前本地日期（用于“今天是不是某人的生日”这类判断）。
 * 各平台 actual 使用本地时区；避免把 kotlinx-datetime 的版本差异带进 commonMain。
 */
data class DateParts(val year: Int, val month: Int, val day: Int)

expect fun currentDateParts(): DateParts
