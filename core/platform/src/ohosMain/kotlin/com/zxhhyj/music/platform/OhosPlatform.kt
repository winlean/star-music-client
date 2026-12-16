@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")

package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * 鸿蒙（HarmonyOS / OpenHarmony, ohosArm64）平台实现。
 *
 * 本文件提供**零平台 API 依赖**的 actual 实现，保证 ohosArm64 目标可以编译通过。
 * 需要真实平台能力（preferences 键值、fileIo、Want 跳转、剪贴板等）的能力
 * 标记为 `// PLATFORM(ohos): TODO`，在装有 DevEco Studio + HarmonyOS SDK 的机器上
 * 通过 `platform.ohos.*` 平台库补齐即可，无需改动 commonMain。
 */

actual object PlatformInfo {
    actual val versionName: String = APP_BUILD_VERSION_NAME
    actual val versionCode: Long = APP_BUILD_VERSION_CODE.toLong()
    actual val sdkInt: Int = 0
    actual val platformName: String = "ohos"
}

actual val platformExternalStoragePath: String = ""
actual val coverFilesDirPath: String = ""

@Composable
actual fun appFontFamily(): FontFamily? = null

actual fun defaultMusicServerUrl(): String = "https://music.zxhhyj.com"

actual fun openUrl(url: String) {
    // PLATFORM(ohos): TODO 通过 want 打开浏览器：
    //   val context = ...; context.startAbility(want) ; 或使用 @ohos.app.ability.common
}

actual fun openMail(mail: String) {
    // PLATFORM(ohos): TODO 通过 want + mailto scheme 打开邮件
}

actual fun copyTextToClipboard(text: String) {
    // PLATFORM(ohos): TODO 使用 @ohos.pasteboard 写入剪贴板
}

actual object PlatformLog {
    actual fun d(tag: String, message: String) = println("[$tag] $message")

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        println("[$tag] ERROR $message")
        throwable?.printStackTrace()
    }
}

@OptIn(ExperimentalTime::class)
actual fun currentDateParts(): DateParts {
    // ohosArm64 上没有 kotlinx-datetime 依赖，用标准库 epoch 毫秒 + 纯 Kotlin 公历换算（UTC）
    val millis = Clock.System.now().toEpochMilliseconds()
    val totalSeconds = millis / 1000
    var days = totalSeconds / 86_400
    val secondsOfDay = totalSeconds - days * 86_400
    // Howard Hinnant civil_from_days（与 commonMain UnitUtils.timestampToString 同一算法）
    var z = days + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val year = if (m <= 2) y + 1 else y
    // secondsOfDay 仅用于保持算法完整性（当前只返回日期）
    val _unused = secondsOfDay
    return DateParts(year = year.toInt(), month = m.toInt(), day = d.toInt())
}

// ---------------- 图片 ----------------

actual fun platformReadFileBytes(path: String): ByteArray? = null

actual fun decodeImageBitmap(bytes: ByteArray): ImageBitmap? = null

actual fun encodeImageBitmapToJpeg(image: ImageBitmap, quality: Int): ByteArray? = null

// ---------------- UI 平台能力 ----------------

@Composable
@OptIn(ExperimentalComposeUiApi::class)
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // 与 ArkUI controller 的 onBackPress 共用 Compose Multiplatform 的返回调度器。
    // Share Compose Multiplatform's back dispatcher with ArkUI's onBackPress.
    androidx.compose.ui.backhandler.BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun KeepScreenOn(enable: Boolean) {
    // PLATFORM(ohos): TODO 使用 @ohos.window 的 setWindowKeepScreenOn
}

@Composable
actual fun PlatformEdgeToEdge(light: Boolean) {
    // PLATFORM(ohos): 鸿蒙默认全屏窗口，无需 edge-to-edge
}

@Composable
actual fun screenCornerRadius(): Dp = 0.dp

private object GrantedPermissionState : PermissionState {
    override val granted: Boolean = true
    override fun request() = Unit
}

@Composable
actual fun rememberMediaPermissionState(): PermissionState = GrantedPermissionState

@Composable
actual fun rememberNotificationPermissionState(): PermissionState = GrantedPermissionState

@Composable
actual fun rememberAllFilesPermissionState(): PermissionState = GrantedPermissionState

actual fun exitApplication() {
    // PLATFORM(ohos): TODO 通过 @ohos.app.ability.common 的 AbilityContext.terminateSelf()
}
