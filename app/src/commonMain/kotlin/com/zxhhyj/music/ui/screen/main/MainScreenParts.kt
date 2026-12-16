package com.zxhhyj.music.ui.screen.main

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.sae.domain.model.song.SongBean
import com.zxhhyj.music.domain.playback.PlayerManager
import com.zxhhyj.music.domain.settings.SettingsController
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_pause
import com.zxhhyj.music.resources.ic_play
import com.zxhhyj.music.resources.ic_skip_next
import com.zxhhyj.music.ui.component.AppAsyncImage
import com.zxhhyj.music.ui.feature.PrimaryNavEntry
import com.zxhhyj.music.ui.feature.PrimaryNavTarget
import com.zxhhyj.ui.basic.PanelController
import com.zxhhyj.ui.basic.PanelState
import com.zxhhyj.music.ui.media.AlbumMotionBlur
import com.zxhhyj.music.ui.navigation.HomeNavigationDestination
import com.zxhhyj.music.ui.navigation.MainNavigator
import com.zxhhyj.music.ui.navigation.ScreenDestination
import com.zxhhyj.music.ui.theme.MediaControllerAnimation
import com.zxhhyj.ui.theme.AppWindowSize
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.AppDivider
import com.zxhhyj.ui.basic.AppIconButton
import com.zxhhyj.ui.basic.HorizontalNavigationBar
import com.zxhhyj.ui.basic.NavigationItem
import com.zxhhyj.ui.basic.silentClickable
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 窄屏显示迷你播放条，宽屏显示完整控制栏。 / Compact windows get the mini-player; wide windows get the full controller. */
@Composable
internal fun MainPlayerBar(
    visible: Boolean,
    windowSize: AppWindowSize,
    panelController: PanelController,
    currentSong: SongBean?,
) {
    AnimatedVisibility(
        visible = visible && windowSize.isCompact,
        enter = if (SettingsController.EnableLinkUI) EnterTransition.None else expandVertically(
            MediaControllerAnimation
        ),
        exit = if (SettingsController.EnableLinkUI) ExitTransition.None else shrinkVertically(
            MediaControllerAnimation
        ),
    ) {
        CompactPlayerBar(
            panelController = panelController,
            currentSong = currentSong,
        )
    }
    AnimatedVisibility(
        visible = visible && !windowSize.isCompact,
        enter = if (SettingsController.EnableLinkUI) EnterTransition.None else expandVertically(
            MediaControllerAnimation
        ),
        exit = if (SettingsController.EnableLinkUI) ExitTransition.None else shrinkVertically(
            MediaControllerAnimation
        ),
    ) {
        AdaptiveMediaController(
            compact = false,
            panelController = panelController,
        )
    }
}

/** 底部导航与安全区由外壳渲染，入口来自主导航槽。 / The shell renders the bottom navigation and insets using entries from the primary navigation slot. */
@Composable
internal fun MainBottomNavigation(
    playerVisible: Boolean,
    windowSize: AppWindowSize,
    navigator: MainNavigator?,
    currentScreen: ScreenDestination,
    currentHome: HomeNavigationDestination,
    canPop: Boolean,
    entries: List<PrimaryNavEntry>,
) {
    val compactEntries = entries.filter { it.compactOrder != null && it.isVisible() }.sortedBy { it.compactOrder }
    val keepCompactBar = compactEntries.any { it.keepsCompactBarOnScreen && it.isSelected(currentScreen, currentHome) }
    val animated = navigator != null && !SettingsController.EnableLinkUI
    AnimatedContent(
        targetState = windowSize.isCompact && compactEntries.isNotEmpty() && (!canPop || keepCompactBar),
        transitionSpec = {
            (if (!animated) EnterTransition.None else expandVertically(
                MediaControllerAnimation
            )).togetherWith(
                if (!animated) ExitTransition.None else shrinkVertically(
                    MediaControllerAnimation
                )
            ).using(null)
        },
        label = "NavigationBar"
    ) { target ->
        if (target) {
            HorizontalNavigationBar(
                modifier = Modifier.fillMaxWidth()
            ) {
                for (entry in compactEntries) {
                    val appearance = entry.compactAppearance
                    NavigationItem(
                        icon = {
                            Icon(
                                vectorResource(appearance.icon),
                                contentDescription = appearance.contentDescription,
                            )
                        },
                        label = { Text(text = stringResource(appearance.title)) },
                        selected = entry.isSelected(currentScreen, currentHome),
                        enabled = navigator != null,
                        onClick = {
                            when (val destination = entry.target) {
                                is PrimaryNavTarget.Screen -> navigator?.showScreen(destination.route)
                                is PrimaryNavTarget.Home -> navigator?.showHome(destination.route)
                            }
                        },
                    )
                }
            }
        }
        if (!playerVisible) {
            AppDivider(modifier = Modifier.fillMaxWidth())
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(StarTheme.colors.surface)
            .clickable(false) { }) {
        Spacer(modifier = Modifier.navigationBarsPadding())
    }
}

/** 窄屏迷你播放条：整条点击展开播放层，内部按钮消费自己的点击。 / Compact mini-player: the whole bar expands the player, inner buttons consume their own taps. */
@Composable
private fun CompactPlayerBar(
    panelController: PanelController,
    currentSong: SongBean?,
) {
    val controlBarHeight = 56.dp
    val elevation = 4.dp
    Box(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier
            .height(controlBarHeight / 2)
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .clickable(enabled = false) {
                //避免点击穿透
            }
            .background(StarTheme.colors.surface)) {
            AppDivider(modifier = Modifier.fillMaxWidth())
        }
        AppCard(
            modifier = Modifier
                .padding(horizontal = StarTheme.spacing.lg)
                .padding(bottom = elevation * 2)
                .fillMaxWidth()
                .height(controlBarHeight)
                .align(Alignment.BottomCenter)
                // 整条都响应“展开播放层”，按钮/滑杆自己消费点击，避免只有封面和文字能点。
                // The whole bar expands the player; buttons and the slider consume their own taps.
                .silentClickable { panelController.swipeTo(PanelState.EXPANDED) },
            shape = RoundedRectangle(StarTheme.shapes.cornerRadius),
            backgroundColor = StarTheme.colors.background,
            elevation = elevation
        ) {
            when (SettingsController.EnableLinkUI) {
                true -> {
                    Box(modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .height(controlBarHeight)
                        .background(Color.DarkGray))
                }

                false -> {
                    AlbumMotionBlur(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .height(controlBarHeight)
                            .background(Color.DarkGray),
                        albumUrl = currentSong?.coverUrl,
                        paused = panelController.panelState != PanelState.COLLAPSED
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(modifier = Modifier.width(StarTheme.spacing.lg / 2))

                AppAsyncImage(
                    modifier = Modifier.size(controlBarHeight * 0.8f),
                    data = currentSong?.coverUrl,
                    onClick = { panelController.swipeTo(PanelState.EXPANDED) },
                )

                Text(
                    modifier = Modifier
                        .padding(start = StarTheme.spacing.lg)
                        .weight(1.0f),
                    text = currentSong?.songName ?: "",
                    fontSize = 16.sp,
                    maxLines = 1,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                val pauseState by PlayerManager.pause.collectAsState()
                val playPauseIcon =
                    if (pauseState) Res.drawable.ic_play else Res.drawable.ic_pause
                val buttonSize = 36.dp
                AppIconButton(onClick = {
                    if (pauseState) {
                        PlayerManager.start()
                    } else {
                        PlayerManager.pause()
                    }
                }) {
                    Icon(
                        imageVector = vectorResource(playPauseIcon),
                        tint = Color.White,
                        contentDescription = null,
                        modifier = Modifier.size(buttonSize)
                    )
                }
                Spacer(modifier = Modifier.width(StarTheme.spacing.lg / 2))
                AppIconButton(onClick = { PlayerManager.skipToNext() }) {
                    Icon(
                        imageVector = vectorResource(Res.drawable.ic_skip_next),
                        tint = Color.White,
                        contentDescription = null,
                        modifier = Modifier.size(buttonSize)
                    )
                }
                Spacer(modifier = Modifier.width(StarTheme.spacing.lg / 2))
            }
        }
    }
}
