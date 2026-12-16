package com.zxhhyj.music.ui.component

import androidx.compose.runtime.Composable
import com.zxhhyj.music.platform.KeepScreenOn as PlatformKeepScreenOn

/**
 * 保持屏幕常亮的兼容入口。
 *
 * 真正的实现已下沉到平台契约 [com.zxhhyj.music.platform.KeepScreenOn]；
 * 这里保留同名函数，使旧的 `import com.zxhhyj.music.ui.component.KeepScreenOn` 调用点继续可用。
 */
@Composable
fun KeepScreenOn(enable: Boolean) {
    PlatformKeepScreenOn(enable = enable)
}
