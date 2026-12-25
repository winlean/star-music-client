package com.zxhhyj.music.ui.screen.lyricconfig

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.settings.SettingsController

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.ui.state.rememberComponentState
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.default_
import com.zxhhyj.music.resources.ic_material_format_bold
import com.zxhhyj.music.resources.ic_material_translate
import com.zxhhyj.music.resources.lyric
import com.zxhhyj.music.resources.lyric_font_bold
import com.zxhhyj.music.resources.lyric_font_size
import com.zxhhyj.music.resources.lyric_lyric_font_line_height
import com.zxhhyj.music.resources.lyrics_translation
import com.zxhhyj.music.resources.now_playing
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.ui.media.AlbumMotionBlur
import com.zxhhyj.music.ui.media.Lyric
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.AppTab
import com.zxhhyj.ui.basic.AppTabRow
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSlider
import com.zxhhyj.ui.basic.item.ItemSwitcher
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

enum class LyricConfigTabs {
    DEFAULT, NOW_PLAYING
}

val LyricConfigTabs.tabName: String
    @Composable get() = when (this) {
        LyricConfigTabs.DEFAULT -> stringResource(Res.string.default_)
        LyricConfigTabs.NOW_PLAYING -> stringResource(Res.string.now_playing)
    }

private const val defaultLyric =
    "[00:00.00]我着眼\n[00:00.01]万万千渺小、偏执、浪漫的方圆\n[00:00.00]我著眼\n[00:00.01]萬萬千渺小、偏執、浪漫的方圓"

@Composable
fun LyricConfigScreen() {
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.lyric)) })
        }) { insets ->
        var currentLyricShowType by rememberSaveable {
            mutableStateOf(LyricConfigTabs.DEFAULT)
        }
        MusicLazyColumn(
            modifier = Modifier
                .fillMaxSize(),
            contentPadding = insets
        ) {
            item {
                RoundColumn {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                    ) {
                        val currentSong by PlayerManager.currentSong.collectAsState()
                        AlbumMotionBlur(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.DarkGray),
                            albumUrl = currentSong?.coverUrl,
                            paused = false
                        )
                        when (currentLyricShowType) {
                            LyricConfigTabs.DEFAULT -> {
                                Lyric(
                                    modifier = Modifier
                                        .fillMaxSize(),
                                    lyricItemModifier = Modifier.padding(
                                        horizontal = StarTheme.spacing.lg,
                                        vertical = StarTheme.sizes.itemVerticalPadding
                                    ),
                                    lyric = defaultLyric,
                                    liveTime = remember { mutableIntStateOf(10) },
                                    translation = SettingsController.EnableLyricsTranslation
                                ) {}
                            }

                            LyricConfigTabs.NOW_PLAYING -> {
                                //这里参数与播放界面的歌词要保持一致
                                val liveTime = PlayerManager.progress.collectAsState()
                                val paused by PlayerManager.pause.collectAsState()
                                Lyric(
                                    modifier = Modifier
                                        .fillMaxSize(),
                                    lyricItemModifier = Modifier.padding(
                                        horizontal = StarTheme.spacing.lg,
                                        vertical = StarTheme.sizes.itemVerticalPadding
                                    ),
                                    lyric = currentSong?.lyric,
                                    liveTime = liveTime,
                                    translation = SettingsController.EnableLyricsTranslation,
                                    paused = paused,
                                ) {}
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures { /* 处理点击事件 */ }
                                    detectDragGestures { _, _ -> /* 处理拖动事件 */ }
                                }
                        ) {
                            // 空内容，用于拦截触摸事件
                        }
                    }
                }
            }
            item {
                AppTabRow {
                    LyricConfigTabs.entries.forEach {
                        AppTab(
                            selected = currentLyricShowType == it,
                            onClick = { currentLyricShowType = it }) {
                            Text(text = it.tabName)
                        }
                    }
                }
            }
            item {
                val valueRange = 20f..44f
                RoundColumn {
                    ItemSlider(
                        text = {
                            Text(text = stringResource(Res.string.lyric_font_size))
                        },
                        subText = {
                            Text(text = "${SettingsController.LyricFontSize}")
                        },
                        value = SettingsController.LyricFontSize.toFloat(),
                        onValueChange = {
                            SettingsController.LyricFontSize = it.toInt()
                        },
                        valueRange = valueRange
                    )
                    ItemDivider()
                    ItemSlider(
                        text = {
                            Text(text = stringResource(Res.string.lyric_lyric_font_line_height))
                        },
                        subText = {
                            Text(text = "${SettingsController.LyricFontLineHeight}")
                        },
                        value = SettingsController.LyricFontLineHeight.toFloat(),
                        onValueChange = {
                            SettingsController.LyricFontLineHeight = it.toInt()
                        },
                        valueRange = (valueRange.start + 2f)..(valueRange.endInclusive + 2f)
                    )
                    ItemDivider()
                    ItemSwitcher(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_format_bold),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.lyric_font_bold)) },
                        subText = { },
                        checked = SettingsController.LyricFontBold,
                        onCheckedChange = {
                            SettingsController.LyricFontBold = it
                        }
                    )
                    ItemDivider()
                    ItemSwitcher(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_translate),
                                contentDescription = null
                            )
                        },
                        text = {
                            Text(text = stringResource(Res.string.lyrics_translation))
                        },
                        subText = {},
                        checked = SettingsController.EnableLyricsTranslation,
                        onCheckedChange = {
                            SettingsController.EnableLyricsTranslation = it
                        }
                    )
                }
            }
        }
    }
}
