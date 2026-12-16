package com.zxhhyj.music.ui.dialog

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.platform.PlatformBackHandler
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.close
import com.zxhhyj.music.resources.ic_material_clear
import com.zxhhyj.music.resources.media_add_music
import com.zxhhyj.music.resources.media_add_music_heading
import com.zxhhyj.music.resources.media_add_music_subheading
import com.zxhhyj.ui.basic.AppCard
import com.zxhhyj.ui.basic.BottomSheetProperties
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.SheetHost
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 一个「添加音乐」入口的可选项；本地与在线共用同一个选择器。 / One add-source entry shared by local and online options. */
data class AddMediaSourceOption(
    val title: String,
    val subtitle: String,
    val icon: DrawableResource,
    /** 图标底色。不同来源用不同颜色，便于在网格里快速区分。 */
    val tint: Color = Color(0xFF3B82F6),
    val onClick: () -> Unit,
)

/**
 * 添加音乐：真正的底部 Sheet。
 *
 * 动画、遮罩和拖拽关闭由 [SheetHost] 统一处理，返回键在这里补；这里只放内容。不再用 Dialog
 * 把页面搬进独立窗口，否则会叠加平台 Dialog 自带的缩放/淡入动画。
 * The add-music bottom sheet. [SheetHost] owns the slide, scrim and drag-to-dismiss; this composable
 * adds the platform back handler and content. Using a Dialog would add the platform dialog scale/fade
 * transition on top of the sheet animation.
 */
@Composable
fun AddMediaSourceSheet(
    visible: Boolean,
    options: List<AddMediaSourceOption>,
    onDismiss: () -> Unit,
) {
    // SheetHost 不碰平台返回键；Android/OHOS 上用返回键关闭，Web 端是 no-op。
    // SheetHost does not own the platform back gesture; close on back on Android/OHOS (no-op on web).
    PlatformBackHandler(enabled = visible, onBack = onDismiss)
    // SheetHost 用 item 的相等性驱动过渡；Unit 是稳定值，最新 options 通过 rememberUpdatedState 读取，
    // 避免每次重组的列表/回调新实例让过渡重新开始。
    // SheetHost keys its transition on item equality. Unit is stable; latest options are read through
    // rememberUpdatedState so rebuilt lists/callbacks do not restart the transition.
    val currentOptions by rememberUpdatedState(options)
    SheetHost(
        item = if (visible) Unit else null,
        itemKey = { "add-media-source" },
        onDismissRequest = { onDismiss() },
        closeLabel = stringResource(Res.string.close),
        properties = BottomSheetProperties(
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            skipHalfExpanded = true,
        ),
        sheetLayoutModifier = Modifier.fillMaxWidth(),
    ) {
        AddMediaSourceSheetContent(options = currentOptions, onDismiss = onDismiss)
    }
}

@Composable
private fun AddMediaSourceSheetContent(
    options: List<AddMediaSourceOption>,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        // 顶部把手只是视觉提示；拖拽手势由 SheetHost 统一处理。
        // The handle is visual only; SheetHost owns the drag gesture.
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = StarTheme.spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(StarTheme.colors.onSurfaceVariant.copy(alpha = 0.3f)),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StarTheme.spacing.lg, vertical = StarTheme.spacing.sm),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(40.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(StarTheme.colors.surface)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_clear),
                    contentDescription = stringResource(Res.string.close),
                    modifier = Modifier.size(StarTheme.sizes.iconSmall),
                )
            }
            Text(
                text = stringResource(Res.string.media_add_music),
                modifier = Modifier.align(Alignment.Center),
                style = StarTheme.typography.navigationTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StarTheme.spacing.lg)
                .padding(bottom = StarTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.lg),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs)) {
                Text(
                    text = stringResource(Res.string.media_add_music_heading),
                    style = StarTheme.typography.sectionTitle,
                )
                Text(
                    text = stringResource(Res.string.media_add_music_subheading),
                    style = StarTheme.typography.caption,
                    color = StarTheme.colors.onSurfaceVariant,
                )
            }

            // 两列网格：整行取最高卡片的高度，保证同一行左右严格等高。
            Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md)) {
                options.chunked(2).forEach { rowOptions ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
                    ) {
                        rowOptions.forEach { option ->
                            SourceOptionCard(
                                option = option,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        if (rowOptions.size == 1) Box(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceOptionCard(option: AddMediaSourceOption, modifier: Modifier = Modifier) {
    AppCard(
        backgroundColor = StarTheme.colors.surface,
        modifier = modifier.clickable(onClick = option.onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(StarTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
        ) {
            SourceIconTile(icon = option.icon, tint = option.tint, size = 52.dp)
            Column(verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xxs)) {
                Text(
                    text = option.title,
                    style = StarTheme.typography.labelStrong,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = option.subtitle,
                    style = StarTheme.typography.caption,
                    color = StarTheme.colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 圆角图标块：来源列表与选择器共用，保证两处视觉一致。 */
@Composable
internal fun SourceIconTile(
    icon: DrawableResource,
    tint: Color,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 44.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3.4f))
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = vectorResource(icon),
            contentDescription = null,
            modifier = Modifier.size(size * 0.52f),
            tint = tint,
        )
    }
}
