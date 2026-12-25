package com.zxhhyj.music.ui.screen.theme

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.domain.settings.DarkModeEnum
import com.zxhhyj.music.domain.settings.ThemeModeEnum
import androidx.compose.foundation.layout.fillMaxSize
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.dark_mode
import com.zxhhyj.music.resources.follow_system
import com.zxhhyj.music.resources.ic_material_mode_night
import com.zxhhyj.music.resources.ic_material_nightlight
import com.zxhhyj.music.resources.ic_material_smartphone
import com.zxhhyj.music.resources.ic_material_wb_sunny
import com.zxhhyj.music.resources.light_mode
import com.zxhhyj.music.resources.theme
import com.zxhhyj.music.resources.white_moonlight_and_cinnabar
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.ItemCheckbox
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSubTitle
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

private val DarkModeEnum.itemName: String
    @Composable get() = when (this) {
        DarkModeEnum.AUTO -> stringResource(Res.string.follow_system)
        DarkModeEnum.LIGHT -> stringResource(Res.string.light_mode)
        DarkModeEnum.DARK -> stringResource(Res.string.dark_mode)
    }

private val DarkModeEnum.itemIcon: ImageVector
    @Composable get() = when (this) {
        DarkModeEnum.AUTO -> vectorResource(Res.drawable.ic_material_smartphone)
        DarkModeEnum.LIGHT -> vectorResource(Res.drawable.ic_material_wb_sunny)
        DarkModeEnum.DARK -> vectorResource(Res.drawable.ic_material_mode_night)
    }

@Composable
fun ThemeScreen() {
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.theme)) })
        }) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(), contentPadding = insets) {
            item {
                RoundColumn {
                    ItemCheckbox(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_nightlight),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.white_moonlight_and_cinnabar)) },
                        subText = { },
                        checked = SettingsController.ThemeMode == ThemeModeEnum.DEFAULT,
                        onCheckedChange = {
                            SettingsController.ThemeMode = ThemeModeEnum.DEFAULT
                        }
                    )
                }
            }
            item {
                ItemSubTitle {
                    Text(text = stringResource(Res.string.dark_mode))
                }
            }
            item {
                RoundColumn {
                    DarkModeEnum.entries.forEachIndexed { index, type ->
                        ItemCheckbox(
                            icon = {
                                Icon(
                                    imageVector = type.itemIcon,
                                    contentDescription = type.itemName
                                )
                            },
                            text = { Text(text = type.itemName) },
                            subText = { },
                            checked = SettingsController.DarkMode == type,
                            onCheckedChange = {
                                SettingsController.DarkMode = type
                            }
                        )
                        if (index != DarkModeEnum.entries.size - 1) {
                            ItemDivider()
                        }
                    }
                }
            }
        }
    }
}
