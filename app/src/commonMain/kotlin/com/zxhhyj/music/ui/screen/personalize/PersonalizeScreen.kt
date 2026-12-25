package com.zxhhyj.music.ui.screen.personalize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.library.MediaLibraryController
import com.zxhhyj.music.domain.model.song.nothingSong
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_border_style
import com.zxhhyj.music.resources.ic_material_label
import com.zxhhyj.music.resources.ic_material_lyrics
import com.zxhhyj.music.resources.ic_material_palette
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.match_screen_rounded_corners
import com.zxhhyj.music.resources.personalize
import com.zxhhyj.music.resources.sound_quality_label
import com.zxhhyj.music.resources.sound_quality_label_info
import com.zxhhyj.music.resources.theme
import com.zxhhyj.music.ui.feature.PersonalizeActions
import com.zxhhyj.music.ui.feature.PersonalizeSection
import com.zxhhyj.music.ui.item.SongItem

import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSwitcher
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 保留外观卡片、分隔线和间距，只渲染已安装且可用的贡献。/ Retains the cards, dividers, and spacing while rendering only installed, available contributions. */
@Composable
internal fun PersonalizeScreen(
    sections: List<PersonalizeSection>,
    onOpenLyricSettings: () -> Unit,
    onOpenTheme: () -> Unit,
) {
    val actions = PersonalizeActions(onOpenLyricSettings, onOpenTheme)
    val visibleSections = mutableListOf<PersonalizeSection>()
    for (section in sections.sortedBy { it.order }) {
        if (key(section.id) { section.visible() }) visibleSections += section
    }
    val groups = visibleSections.groupBy { it.group }

    AppScaffold(
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.personalize)) })
        },
        modifier = Modifier.fillMaxSize(),
    ) { insets ->
        MusicLazyColumn(
            modifier = Modifier.fillMaxSize(), contentPadding = insets) {
            groups.entries.forEachIndexed { index, (group, rows) ->
                if (index > 0) {
                    item(key = "spacing:$group") { ItemSpacer() }
                }
                item(key = "group:$group") {
                    RoundColumn {
                        rows.forEachIndexed { rowIndex, section ->
                            key(section.id) {
                                if (rowIndex > 0) ItemDivider()
                                section.content(actions)
                            }
                        }
                    }
                }
            }
        }
    }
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
internal fun PersonalizeSongPreview() {
    val easterEggSong = MediaLibraryController.currentCatalog.songs.find {
        it.songName == "\u7740\u9B54" && it.artistName?.contains("\u53CC\u7B19") == true
    }
    SongItem(songBean = easterEggSong ?: nothingSong) {
        if (easterEggSong != null) {
            PlayerManager.play(listOf(easterEggSong), 0)
        }
    }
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

@Composable
internal fun PersonalizeThemeLink(onClick: () -> Unit) {
    ItemArrowRight(
        icon = { Icon(vectorResource(Res.drawable.ic_material_palette), contentDescription = null) },
        text = { Text(text = stringResource(Res.string.theme)) },
        subText = { },
        onClick = onClick,
    )
}
