package com.zxhhyj.music.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zxhhyj.sae.platform.MediaLibrary

/**
 * 跨平台返回键处理（Android 物理返回 / HarmonyOS 返回手势）。
 */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/**
 * 保持屏幕常亮（Android: FLAG_KEEP_SCREEN_ON；HarmonyOS: window.setWindowKeepScreenOn；Web: no-op）。
 */
@Composable
expect fun KeepScreenOn(enable: Boolean)

/**
 * 透明系统栏的图标明暗。底部菜单覆盖播放页时，两端背景可以不同。
 * @param light 状态栏下方为浅色背景，需要深色图标。
 * @param navigationLight 导航栏下方为浅色背景。
 */
@Composable
expect fun PlatformEdgeToEdge(light: Boolean, navigationLight: Boolean = light)

/**
 * 屏幕圆角半径；不支持时返回 0.dp。
 */
@Composable
expect fun screenCornerRadius(): Dp

/**
 * 权限请求状态。
 */
interface PermissionState {
    val granted: Boolean
    fun request()
}

/**
 * 读取媒体（音频）权限；HarmonyOS 端恒为已授权。
 */
@Composable
expect fun rememberMediaPermissionState(): PermissionState

/**
 * 通知权限（Android 13+）；其它平台恒为已授权。
 */
@Composable
expect fun rememberNotificationPermissionState(): PermissionState

/**
 * 所有文件访问权限（Android 11+ 的 MANAGE_EXTERNAL_STORAGE）；其它平台恒为已授权。
 */
@Composable
expect fun rememberAllFilesPermissionState(): PermissionState

/**
 * 退出/关闭应用（Android: finishAffinity + killProcess；HarmonyOS: terminateSelf；Web: no-op）。
 * 用于“未同意隐私政策”等场景下用户点返回退出。
 */
expect fun exitApplication()

/** 全局唯一的媒体库实例（各平台实现见 actual）。 */
val mediaLibrary: MediaLibrary by lazy { createMediaLibrary() }

/** 默认圆角，供 actual 实现复用。 */
val NoCorner: Dp = 0.dp
