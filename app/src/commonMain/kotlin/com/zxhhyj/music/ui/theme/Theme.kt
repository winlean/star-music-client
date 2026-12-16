package com.zxhhyj.music.ui.theme

import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.domain.settings.DarkModeEnum

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.platform.appFontFamily
import com.zxhhyj.music.platform.screenCornerRadius
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.starDarkColorScheme
import com.zxhhyj.ui.theme.starLightColorScheme
import com.zxhhyj.ui.theme.starTextStyles


val isSystemInDarkMode
    @Composable get() = run {
        val systemInDarkTheme = isSystemInDarkTheme()
        remember(systemInDarkTheme, SettingsController.DarkMode) {
            when (SettingsController.DarkMode) {
                DarkModeEnum.AUTO -> systemInDarkTheme
                DarkModeEnum.LIGHT -> false
                DarkModeEnum.DARK -> true
            }
        }
    }

@Composable
fun StarMusicTheme(
    content: @Composable () -> Unit
) {

    val fontFamily = appFontFamily()
    // 动态取色已移除；固定使用品牌浅色/深色方案。 / Dynamic color is gone; use the fixed brand light/dark schemes.
    val colorScheme = if (isSystemInDarkMode) starDarkColorScheme() else starLightColorScheme()

    // 屏幕圆角只覆盖基础圆角，其余几何配置继续继承。 / Override only the base radius with the platform screen corner; inherit all other geometry.
    val enableRoundedCorners = SettingsController.EnableAndroid12ScreenRoundedCorners
    val cornerRadius = screenCornerRadius()
    val baseShapes = StarTheme.shapes
    val shapes = remember(baseShapes, enableRoundedCorners, cornerRadius) {
        if (enableRoundedCorners && cornerRadius > 0.dp) {
            baseShapes.copy(cornerRadius = cornerRadius)
        } else {
            baseShapes
        }
    }

    StarTheme(
        colorScheme = colorScheme,
        typography = starTextStyles(fontFamily = fontFamily),
        shapes = shapes,
        content = content,
    )
}
