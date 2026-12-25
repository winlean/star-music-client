package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.zxhhyj.music.platform.AndroidPlatform

/**
 * [PlatformInfo] 的 Android 实现：版本信息来自构建时常量，SDK 来自 Build。
 */

actual object PlatformInfo {

    actual val versionName: String = APP_BUILD_VERSION_NAME

    actual val versionCode: Long = APP_BUILD_VERSION_CODE.toLong()

    actual val sdkInt: Int = Build.VERSION.SDK_INT

    actual val platformName: String = "android"
}

/**
 * 在系统浏览器中打开链接。
 *
 * 说明：这里始终使用 Application context 启动，因此必须带 [Intent.FLAG_ACTIVITY_NEW_TASK]
 * （从 Activity 启动时该 flag 也完全合法，行为等价）。
 */
actual fun defaultMusicServerUrl(): String = "https://music.zxhhyj.com"

actual val usesMacShortcutSymbols: Boolean = false

actual fun openUrl(url: String) {
    runCatching {
        val context = AndroidPlatform.application
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

/**
 * 打开系统邮件客户端。
 */
actual fun openMail(mail: String) {
    runCatching {
        val context = AndroidPlatform.application
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$mail"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

/**
 * 复制文本到剪贴板（替代原 `CopyUtils.copyText`）。
 */
actual fun copyTextToClipboard(text: String) {
    runCatching {
        val context = AndroidPlatform.application
        val clipboardManager =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardManager.setPrimaryClip(ClipData.newPlainText("Label", text))
    }
}

/**
 * [PlatformLog] 的 Android 实现：走 android.util.Log。
 */
actual object PlatformLog {

    actual fun d(tag: String, message: String) {
        runCatching { Log.d(tag, message) }
    }

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        runCatching { Log.e(tag, message, throwable) }
    }
}

actual fun currentDateParts(): DateParts {
    val calendar = java.util.Calendar.getInstance()
    return DateParts(
        year = calendar.get(java.util.Calendar.YEAR),
        month = calendar.get(java.util.Calendar.MONTH) + 1,
        day = calendar.get(java.util.Calendar.DAY_OF_MONTH)
    )
}
