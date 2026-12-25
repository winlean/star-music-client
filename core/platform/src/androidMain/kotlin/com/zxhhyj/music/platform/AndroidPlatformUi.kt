package com.zxhhyj.music.platform

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.view.RoundedCorner
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.zxhhyj.music.platform.AndroidPlatform
import kotlin.system.exitProcess

/**
 * 在 ContextWrapper 链上找到宿主 Activity。
 */
private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

private fun isPermissionGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/**
 * 权限是否已授权，并在 Activity `ON_RESUME` 时自动刷新
 * （从系统权限弹窗 / 设置页返回后能拿到最新状态）。
 */
@Composable
private fun rememberPermissionGranted(permission: String): Boolean {
    val context = LocalContext.current
    var granted by remember(context, permission) {
        mutableStateOf(isPermissionGranted(context, permission))
    }
    val lifecycleOwner = context.findActivity() as? LifecycleOwner
    DisposableEffect(lifecycleOwner, context, permission) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = isPermissionGranted(context, permission)
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }
    return granted
}

/**
 * [PlatformBackHandler] 的 Android 实现：androidx.activity 的 BackHandler。
 */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

/**
 * [KeepScreenOn] 的 Android 实现：原 `ui/common/KeepScreenOn.kt` 的 window flag 版本。
 */
@Composable
actual fun KeepScreenOn(enable: Boolean) {
    if (!enable) {
        return
    }
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

/** 在 setContent 前完成窗口布局，避免首帧按非沉浸式尺寸测量。 */
fun ComponentActivity.enableMusicEdgeToEdge() {
    val dark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
        else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    window.isNavigationBarContrastEnforced = false
}

@Composable
actual fun PlatformEdgeToEdge(light: Boolean, navigationLight: Boolean) {
    val window = LocalContext.current.findActivity()?.window ?: return
    val view = LocalView.current
    DisposableEffect(window, view, light, navigationLight) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = light
        controller.isAppearanceLightNavigationBars = navigationLight
        onDispose { }
    }
}

/**
 * [screenCornerRadius] 的 Android 实现：读取窗口圆角（Android 12+），否则返回 0.dp。
 */
@Composable
actual fun screenCornerRadius(): Dp {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return NoCorner
    }
    val view = LocalView.current
    val density = LocalDensity.current
    fun readCornerPx(): Int = runCatching {
        view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
    }.getOrDefault(0)
    var radiusPx by remember(view) { mutableStateOf(readCornerPx()) }
    DisposableEffect(view) {
        val listener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val updated = readCornerPx()
            if (updated != radiusPx) radiusPx = updated
        }
        view.addOnLayoutChangeListener(listener)
        onDispose { view.removeOnLayoutChangeListener(listener) }
    }
    return with(density) { radiusPx.toDp() }
}

/**
 * [rememberMediaPermissionState] 的 Android 实现。
 * Android 13+ 用 READ_MEDIA_AUDIO，否则用 READ_EXTERNAL_STORAGE。
 */
@Composable
actual fun rememberMediaPermissionState(): PermissionState {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val granted = rememberPermissionGranted(permission)
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    return remember(granted, launcher, permission) {
        object : PermissionState {
            override val granted: Boolean = granted
            override fun request() {
                if (!granted) {
                    runCatching { launcher.launch(permission) }
                }
            }
        }
    }
}

/**
 * [rememberNotificationPermissionState] 的 Android 实现。Android 13 以下恒为已授权。
 */
@Composable
actual fun rememberNotificationPermissionState(): PermissionState {
    val runtimeGranted =
        rememberPermissionGranted(Manifest.permission.POST_NOTIFICATIONS)
    val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || runtimeGranted
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }
    return remember(granted, launcher) {
        object : PermissionState {
            override val granted: Boolean = granted
            override fun request() {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !granted) {
                    runCatching { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                }
            }
        }
    }
}

private fun isAllFilesAccessGranted(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
} else {
    true
}

private fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    runCatching {
        val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).apply {
            data = Uri.parse("package:${context.packageName}")
            // Application context 启动 Activity 必须带 NEW_TASK。
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

/**
 * [rememberAllFilesPermissionState] 的 Android 实现（Android 11+ 的 MANAGE_EXTERNAL_STORAGE）。
 * 授权页是系统设置页，所以 request() 直接打开设置；返回 App 时在 ON_RESUME 刷新状态。
 */
@Composable
actual fun rememberAllFilesPermissionState(): PermissionState {
    val context = LocalContext.current
    var granted by remember(context) { mutableStateOf(isAllFilesAccessGranted()) }
    val lifecycleOwner = context.findActivity() as? LifecycleOwner
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = isAllFilesAccessGranted()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
        }
    }
    return remember(granted, context) {
        object : PermissionState {
            override val granted: Boolean = granted
            override fun request() {
                openAllFilesAccessSettings(context)
            }
        }
    }
}

/**
 * [exitApplication] 的 Android 实现：优先 `finishAffinity()`，没有 Activity 时兜底杀进程。
 * 用于「未同意隐私政策」时按返回键退出。
 */
actual fun exitApplication() {
    val activity = AndroidPlatform.activityOrNull()
    if (activity != null) {
        runCatching { activity.finishAffinity() }
        return
    }
    runCatching { android.os.Process.killProcess(android.os.Process.myPid()) }
    exitProcess(0)
}
