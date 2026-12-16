package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.ScreenDestination
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** 导航入口不负责选择窄屏或宽屏的呈现形式。 / Navigation targets do not choose the compact or wide presentation. */
internal sealed interface PrimaryNavTarget {
    data class Screen(val route: ScreenDestination) : PrimaryNavTarget
    data class Home(val route: HomeNavigationDestination) : PrimaryNavTarget
}

/** 外壳使用这些区域呈现主导航，而不依赖具体功能。 / The shell places navigation using these regions without naming individual features. */
internal enum class PrimaryNavSection { Main, Playlists, Footer }

internal data class PrimaryNavAppearance(
    val title: StringResource,
    val icon: DrawableResource,
    val contentDescription: String? = null,
)

/** 可同时被底栏、导航轨与侧栏消费的入口。 / An entry consumable by bottom navigation, the rail, or the sidebar. */
internal class PrimaryNavEntry(
    val id: String,
    val target: PrimaryNavTarget,
    val appearance: PrimaryNavAppearance,
    val compactOrder: Int? = null,
    val compactAppearance: PrimaryNavAppearance = appearance,
    val section: PrimaryNavSection = PrimaryNavSection.Main,
    val keepsCompactBarOnScreen: Boolean = false,
    val isVisible: @Composable () -> Boolean = { true },
    val isSelected: (ScreenDestination, HomeNavigationDestination) -> Boolean = { screen, home ->
        when (target) {
            is PrimaryNavTarget.Screen -> screen == target.route
            is PrimaryNavTarget.Home -> screen == ScreenDestination.Main && home == target.route
        }
    },
)
