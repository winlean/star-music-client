package com.zxhhyj.music.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_check
import com.zxhhyj.music.resources.ic_material_info
import com.zxhhyj.music.resources.ic_material_repeat
import com.zxhhyj.music.resources.ic_material_repeat_one
import com.zxhhyj.music.resources.ic_material_shuffle
import com.zxhhyj.music.resources.ic_material_speaker
import com.zxhhyj.sae.domain.model.playback.PlayMode
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.vectorResource

internal enum class ToastKind { Success, Failure, Volume, PlayMode }

internal class ToastMessage(val text: String, val kind: ToastKind, val mode: PlayMode? = null) {
    val transientControl get() = kind == ToastKind.Volume || kind == ToastKind.PlayMode
    val durationMs: Long get() = when {
        transientControl -> 1200L
        text.length > 36 || '\n' in text -> 4200L
        kind == ToastKind.Failure -> 3200L
        else -> 2000L
    }
}

/** Repeated controls update the visible message without replaying its entrance. */
internal class ToastQueue {
    val messages = MutableStateFlow<List<ToastMessage>>(emptyList())

    fun post(message: ToastMessage) {
        if (message.text.isBlank()) return
        messages.update { current ->
            val match = current.indexOfFirst {
                (it.transientControl && message.transientControl) ||
                    (it.kind == message.kind && it.text == message.text)
            }
            when {
                match >= 0 -> current.toMutableList().apply { set(match, message) }
                // A volume value shown after an unrelated message would already be stale.
                message.transientControl && current.isNotEmpty() -> current
                current.size < 3 -> current + message
                else -> {
                    // Keep the visible message and prefer pending errors over success notices.
                    val pending = current.drop(1)
                    val replace = pending.firstOrNull { it.kind != ToastKind.Failure }
                    when {
                        replace != null -> current - replace + message
                        message.kind == ToastKind.Failure -> listOf(current.first(), current.last(), message)
                        else -> current
                    }
                }
            }
        }
    }

    fun finish(message: ToastMessage) {
        messages.update { if (it.firstOrNull() === message) it.drop(1) else it }
    }
}

object MusicToast {
    internal val queue = ToastQueue()

    fun success(message: String) = queue.post(ToastMessage(message.trim(), ToastKind.Success))
    fun failure(message: String) = queue.post(ToastMessage(message.trim(), ToastKind.Failure))
    fun volume(message: String) = queue.post(ToastMessage(message.trim(), ToastKind.Volume))
    fun playMode(message: String, mode: PlayMode) = queue.post(ToastMessage(message.trim(), ToastKind.PlayMode, mode))
}

@Composable
fun MusicToastHost() {
    val queue = MusicToast.queue
    val messages by queue.messages.collectAsState()
    val message = messages.firstOrNull() ?: return
    val motion = remember { Animatable(0f) }
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(message) {
        motion.animateTo(1f, tween(210, easing = LinearOutSlowInEasing))
        val dwell = accessibility?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = message.durationMs,
            containsIcons = true,
            containsText = true,
            containsControls = false,
        ) ?: message.durationMs
        delay(dwell)
        motion.animateTo(0f, tween(150, easing = FastOutLinearInEasing))
        queue.finish(message)
    }

    // This layer never intercepts a tap or moves the underlying page or playback controls.
    Box(
        modifier = Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            // Clear both the toolbar and the expanded page title.
            .padding(top = 96.dp, start = 8.dp, end = 8.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        val shape = RoundedCornerShape(22.dp)
        val background = if (StarTheme.colors.isDark) Color(0xFC3A3A40) else Color(0xFC26262B)
        Row(
            modifier = Modifier
                .graphicsLayer {
                    val visible = motion.value
                    alpha = visible
                    translationY = -12.dp.toPx() * (1f - visible)
                    transformOrigin = TransformOrigin(0.5f, 0f)
                    scaleX = 0.96f + 0.04f * visible
                    scaleY = scaleX
                }
                // Include the shadow in the fading layer so it isn't clipped during motion.
                .padding(12.dp)
                .widthIn(max = 288.dp)
                .shadow(5.dp, shape, clip = false)
                .background(background, shape)
                .border(0.75.dp, Color.White.copy(alpha = 0.14f), shape)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .heightIn(min = 44.dp)
                .padding(start = 13.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            ToastIcon(message, background)
            Text(
                text = message.text,
                modifier = Modifier.weight(1f, fill = false),
                style = StarTheme.typography.body,
                color = Color.White,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ToastIcon(message: ToastMessage, background: Color) {
    when (message.kind) {
        ToastKind.Success -> Icon(
            vectorResource(Res.drawable.ic_material_check), null,
            Modifier.size(20.dp).background(Color(0xFF91E5BC), CircleShape).padding(2.dp),
            tint = background,
        )
        ToastKind.Failure -> Icon(
            vectorResource(Res.drawable.ic_material_info), null,
            Modifier.size(24.dp).rotate(180f), tint = Color(0xFFFFA5A0),
        )
        ToastKind.Volume, ToastKind.PlayMode -> {
            val icon = when (message.mode) {
                PlayMode.SINGLE_LOOP -> Res.drawable.ic_material_repeat_one
                PlayMode.LIST_LOOP -> Res.drawable.ic_material_repeat
                PlayMode.RANDOM -> Res.drawable.ic_material_shuffle
                null -> Res.drawable.ic_material_speaker
            }
            Icon(vectorResource(icon), null, Modifier.size(20.dp), tint = Color.White)
        }
    }
}
