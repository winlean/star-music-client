@file:Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")

package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.posix.localtime_r
import platform.posix.time
import platform.posix.time_tVar
import platform.posix.tm
import platform.posix.tzset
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
actual val coverFilesDirPath: String = "/data/storage/el2/base/files/$COVER_CACHE_DIR_NAME"

@Composable
actual fun appFontFamily(): FontFamily? = null

actual fun defaultMusicServerUrl(): String = "https://music.zxhhyj.com"

actual val usesMacShortcutSymbols: Boolean = false

actual fun openUrl(url: String) {
    OhosSystemBridge.send(OhosSystemCommand(op = "openUrl", text = url))
}

actual fun openMail(mail: String) {
    OhosSystemBridge.send(OhosSystemCommand(op = "openMail", text = mail))
}

actual fun copyTextToClipboard(text: String) {
    OhosSystemBridge.send(OhosSystemCommand(op = "copyText", text = text))
}

actual object PlatformLog {
    actual fun d(tag: String, message: String) = println("[$tag] $message")

    actual fun e(tag: String, message: String, throwable: Throwable?) {
        println("[$tag] ERROR $message")
        throwable?.printStackTrace()
    }
}

@OptIn(ExperimentalForeignApi::class, ExperimentalTime::class)
actual fun currentDateParts(): DateParts {
    // 优先使用 POSIX localtime_r 读取设备本地时区日期，避免 UTC 凌晨偏移；失败时回退到纯 Kotlin UTC 换算。
    memScoped {
        tzset()
        val now = alloc<time_tVar>()
        now.value = time(null)
        val local = alloc<tm>()
        if (localtime_r(now.ptr, local.ptr) != null) {
            return DateParts(
                year = local.tm_year + 1900,
                month = local.tm_mon + 1,
                day = local.tm_mday,
            )
        }
    }
    val millis = Clock.System.now().toEpochMilliseconds()
    val totalSeconds = millis / 1000
    val days = totalSeconds / 86_400
    // Howard Hinnant civil_from_days（与 commonMain UnitUtils.timestampToString 同一算法）
    val z = days + 719_468
    val era = (if (z >= 0) z else z - 146_096) / 146_097
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val y = yoe + era * 400
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val year = if (m <= 2) y + 1 else y
    return DateParts(year = year.toInt(), month = m.toInt(), day = d.toInt())
}

// ---------------- 图片 ----------------

actual fun platformReadFileBytes(path: String): ByteArray? = runCatching {
    if (path.isBlank()) return@runCatching null
    val file = Path(path)
    if (SystemFileSystem.metadataOrNull(file)?.isRegularFile != true) return@runCatching null
    SystemFileSystem.source(file).buffered().use { it.readByteArray() }
}.getOrNull()

actual fun decodeImageBitmap(bytes: ByteArray): ImageBitmap? = runCatching {
    if (bytes.isEmpty()) return@runCatching null
    Image.makeFromEncoded(bytes).toComposeImageBitmap()
}.getOrNull()

actual fun encodeImageBitmapToJpeg(image: ImageBitmap, quality: Int): ByteArray? = runCatching {
    Image.makeFromBitmap(image.asSkiaBitmap())
        .encodeToData(EncodedImageFormat.JPEG, quality.coerceIn(0, 100))
        ?.bytes
}.getOrNull()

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
    DisposableEffect(enable) {
        OhosSystemBridge.send(OhosSystemCommand(op = "keepScreenOn", enabled = enable))
        onDispose {
            if (enable) {
                OhosSystemBridge.send(OhosSystemCommand(op = "keepScreenOn", enabled = false))
            }
        }
    }
}

@Composable
actual fun PlatformEdgeToEdge(light: Boolean, navigationLight: Boolean) {
    LaunchedEffect(light, navigationLight) {
        OhosSystemBridge.send(OhosSystemCommand(op = "systemBarStyle", enabled = light, navigationLight = navigationLight))
    }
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
    OhosSystemBridge.send(OhosSystemCommand(op = "exitApp"))
}
