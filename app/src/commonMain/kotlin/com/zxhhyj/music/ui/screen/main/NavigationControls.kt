package com.zxhhyj.music.ui.screen.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import com.zxhhyj.ui.basic.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_keyboard_arrow_right
import com.zxhhyj.music.resources.navigation_back
import com.zxhhyj.music.resources.navigation_forward
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppIconButton
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 页面级前后导航，边界禁用，与移动端的层级返回按钮分开。 / Page-history controls with disabled boundaries, separate from mobile parent navigation. */
@Composable
internal fun NavigationControls(
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        AppIconButton(onClick = onBack, enabled = canGoBack, modifier = Modifier.size(StarTheme.sizes.actionLarge)) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_keyboard_arrow_right),
                contentDescription = stringResource(Res.string.navigation_back),
                modifier = Modifier.size(StarTheme.sizes.backIcon).rotate(180f),
                tint = if (canGoBack) StarTheme.colors.onSurface else StarTheme.colors.onSurfaceDisabled,
            )
        }
        AppIconButton(onClick = onForward, enabled = canGoForward, modifier = Modifier.size(StarTheme.sizes.actionLarge)) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_material_keyboard_arrow_right),
                contentDescription = stringResource(Res.string.navigation_forward),
                modifier = Modifier.size(StarTheme.sizes.backIcon),
                tint = if (canGoForward) StarTheme.colors.onSurface else StarTheme.colors.onSurfaceDisabled,
            )
        }
    }
}
