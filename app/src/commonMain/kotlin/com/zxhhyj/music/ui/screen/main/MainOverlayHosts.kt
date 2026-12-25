package com.zxhhyj.music.ui.screen.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.kyant.shapes.UnevenRoundedRectangle
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.ui.component.musicSheetBounds
import com.zxhhyj.music.ui.feature.PlayerMenuAction
import com.zxhhyj.music.ui.navigation.DialogDestination
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.ui.navigation.SheetDestination
import com.zxhhyj.music.ui.overlay.DialogSlotHost
import com.zxhhyj.music.ui.overlay.OverlayEntry
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.close
import com.zxhhyj.ui.basic.BottomSheetProperties
import com.zxhhyj.ui.basic.SheetHost
import org.jetbrains.compose.resources.stringResource
import com.zxhhyj.music.ui.theme.BottomSheetAnimation
import com.zxhhyj.ui.theme.StarTheme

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
) {
    val safe = WindowInsets.safeDrawing
    SheetHost(
        item = sheets.lastOrNull(),
        itemKey = { it.id },
        onDismissRequest = { entry -> if (sheets.lastOrNull()?.id == entry.id) sheets.clear() },
        closeLabel = stringResource(Res.string.close),
        properties = BottomSheetProperties(
            animationSpec = BottomSheetAnimation,
            confirmValueChange = { SettingsController.AgreePrivacyPolicy },
            skipHalfExpanded = true,
        ),
        sheetLayoutModifier = Modifier.musicSheetBounds(),
    ) { sheetEntry ->
        Column(
            modifier = Modifier
                .clip(
                    UnevenRoundedRectangle(
                        topStart = StarTheme.shapes.cornerRadius,
                        topEnd = StarTheme.shapes.cornerRadius
                    )
                )
                .background(StarTheme.colors.background)
                .windowInsetsPadding(
                    safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                        .union(WindowInsets(bottom = StarTheme.spacing.lg))
                )
        ) {
            StarSheet(sheetEntry.route, navigator, playerMenuActions)
        }
    }
}
