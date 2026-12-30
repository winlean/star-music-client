package com.zxhhyj.music.ui.screen.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.lerp
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.ui.component.MusicSheetHost
import com.zxhhyj.music.ui.feature.PlayerMenuAction
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.overlay.DialogSlotHost
import com.zxhhyj.music.ui.overlay.OverlayEntry
import com.zxhhyj.ui.basic.BottomSheetProperties
import com.zxhhyj.music.ui.theme.BottomSheetAnimation
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.starDarkColorScheme

/** 主界面对话框宿主：单槽位只组合当前弹窗。 / Main-screen dialog host composing only the current dialog. */
@Composable
internal fun MainDialogHost(
    dialogs: SnapshotStateList<OverlayEntry<DialogDestination>>,
    navigator: MainNavigator,
) {
    DialogSlotHost(dialogs) { dialogEntry ->
        StarDialog(dialogEntry.route, navigator)
    }
}

/** 主界面底部 Sheet 宿主：顶层条目 + 动画与隐私确认策略。 / Main-screen bottom-sheet host with the top entry, animation and privacy-confirmation policy. */
@Composable
internal fun MainSheetHost(
    sheets: SnapshotStateList<OverlayEntry<SheetDestination>>,
    navigator: MainNavigator,
    playerMenuActions: List<PlayerMenuAction>,
    playerOpen: Boolean,
) {
    val colors = StarTheme.colors
    val menuColors = remember(colors, playerOpen) {
        if (playerOpen) {
            val dark = starDarkColorScheme(primary = lerp(colors.primary, colors.onArtwork, 0.35f))
            dark.copy(surface = dark.onSurface.copy(alpha = 0.09f))
        } else colors
    }
    val shapes = StarTheme.shapes
    StarTheme(
        colorScheme = menuColors,
        shapes = if (playerOpen) shapes.copy(cornerRadius = shapes.input.cornerRadius) else shapes,
    ) {
        MusicSheetHost(
            item = sheets.lastOrNull(),
            itemKey = { it.id },
            onDismissRequest = { entry -> if (sheets.lastOrNull()?.id == entry.id) sheets.clear() },
            properties = BottomSheetProperties(
                animationSpec = BottomSheetAnimation,
                confirmValueChange = { SettingsController.AgreePrivacyPolicy },
                skipHalfExpanded = true,
            ),
            surface = if (playerOpen) menuColors.background.copy(alpha = 0.84f) else menuColors.background,
            showHandle = { it.route != SheetDestination.Start },
        ) { sheetEntry ->
            StarSheet(sheetEntry.route, navigator, playerMenuActions)
        }
    }
}
