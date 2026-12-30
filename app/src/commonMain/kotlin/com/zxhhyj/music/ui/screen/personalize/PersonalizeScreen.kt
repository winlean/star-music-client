package com.zxhhyj.music.ui.screen.personalize

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.zxhhyj.music.domain.settings.DarkModeEnum
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.appearance_mode
import com.zxhhyj.music.resources.dark_mode
import com.zxhhyj.music.resources.follow_system
import com.zxhhyj.music.resources.ic_library_layout
import com.zxhhyj.music.resources.library_home_layout
import com.zxhhyj.music.resources.ic_material_border_style
import com.zxhhyj.music.resources.ic_material_label
import com.zxhhyj.music.resources.ic_material_lyrics
import com.zxhhyj.music.resources.light_mode
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.match_screen_rounded_corners
import com.zxhhyj.music.resources.personalize
import com.zxhhyj.music.resources.sound_quality_label
import com.zxhhyj.music.resources.sound_quality_label_info
import com.zxhhyj.music.ui.component.MusicListPage
import com.zxhhyj.music.ui.feature.PersonalizeActions
import com.zxhhyj.music.ui.feature.PersonalizeSection
import com.zxhhyj.music.ui.screen.settings.SettingsRowSection
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.StarSegmentedControl
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSwitcher
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 保留外观卡片、分隔线和间距，只渲染已安装且可用的贡献。/ Retains the cards, dividers, and spacing while rendering only installed, available contributions. */
@Composable
internal fun PersonalizeScreen(
    sections: List<PersonalizeSection>,
    onOpenHomeLayout: () -> Unit,
    onOpenLyricSettings: () -> Unit,
) {
    val actions = PersonalizeActions(onOpenHomeLayout, onOpenLyricSettings)
    val visibleSections = mutableListOf<PersonalizeSection>()
    for (section in sections.sortedBy { it.order }) {
        if (key(section.id) { section.visible() }) visibleSections += section
    }
    val groups = visibleSections.groupBy { it.group }

    MusicListPage(stringResource(Res.string.personalize)) {
        item(key = "appearance-mode") {
            SettingsRowSection(stringResource(Res.string.appearance_mode)) {
                StarSegmentedControl(
                    items = DarkModeEnum.entries,
                    selected = SettingsController.DarkMode,
                    onSelect = { SettingsController.DarkMode = it },
                    modifier = Modifier.fillMaxWidth().padding(StarTheme.spacing.sm),
                    label = {
                        stringResource(
                            when (it) {
                                DarkModeEnum.AUTO -> Res.string.follow_system
                                DarkModeEnum.LIGHT -> Res.string.light_mode
                                DarkModeEnum.DARK -> Res.string.dark_mode
                            },
                        )
                    },
                )
            }
        }
        groups.forEach { (group, rows) ->
            item(key = "group:$group") {
                ItemSpacer()
                RoundColumn {
                    rows.forEachIndexed { index, section ->
                        key(section.id) {
                            if (index > 0) ItemDivider()
                            section.content(actions)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PersonalizeHomeLink(onClick: () -> Unit) {
    ItemArrowRight(
        icon = { Icon(vectorResource(Res.drawable.ic_library_layout), contentDescription = null) },
        text = { Text(stringResource(Res.string.library_home_layout)) },
        subText = {},
        onClick = onClick,
    )
}

@Composable
internal fun PersonalizeSoundQualityLabel() {
    ItemSwitcher(
        icon = { Icon(vectorResource(Res.drawable.ic_material_label), contentDescription = null) },
        text = { Text(text = stringResource(Res.string.sound_quality_label)) },
        subText = { Text(text = stringResource(Res.string.sound_quality_label_info)) },
        checked = SettingsController.EnableShowSoundQualityLabel,
        onCheckedChange = { SettingsController.EnableShowSoundQualityLabel = it },
    )
}

@Composable
internal fun PersonalizeDeviceRoundedCorners() {
    ItemSwitcher(
        icon = { Icon(vectorResource(Res.drawable.ic_material_border_style), contentDescription = null) },
        text = { Text(text = stringResource(Res.string.match_screen_rounded_corners)) },
        subText = { },
        checked = SettingsController.EnableAndroid12ScreenRoundedCorners,
        onCheckedChange = { SettingsController.EnableAndroid12ScreenRoundedCorners = it },
    )
}

@Composable
internal fun PersonalizeLyricLink(onClick: () -> Unit) {
    ItemArrowRight(
        icon = { Icon(vectorResource(Res.drawable.ic_material_lyrics), contentDescription = null) },
        text = { Text(text = stringResource(Res.string.lyric)) },
        subText = { },
        onClick = onClick,
    )
}
