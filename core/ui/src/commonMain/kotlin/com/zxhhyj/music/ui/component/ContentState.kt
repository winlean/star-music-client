package com.zxhhyj.music.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_info
import com.zxhhyj.music.resources.ic_material_star_border
import com.zxhhyj.music.resources.load_failed_hint
import com.zxhhyj.music.resources.load_failed_title
import com.zxhhyj.music.resources.nothing
import com.zxhhyj.music.resources.retry
import com.zxhhyj.music.ui.model.UiState
import com.zxhhyj.ui.basic.AppButton
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.LoadingContent
import com.zxhhyj.ui.basic.Text
import com.zxhhyj.ui.theme.StarTheme
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
fun LibraryReadStatus(state: UiState<*>, onRetry: () -> Unit) {
    when (state) {
        UiState.Idle, UiState.Loading -> LoadingContent()
        is UiState.Error -> ErrorContent(message = state.detail, onRetry = onRetry)
        is UiState.Content -> Unit
    }
}

@Composable
fun ErrorContent(
    modifier: Modifier = Modifier.fillMaxSize(),
    message: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    com.zxhhyj.ui.basic.ErrorContent(
        title = stringResource(Res.string.load_failed_title),
        modifier = modifier,
        message = message?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.load_failed_hint),
        icon = { Icon(vectorResource(Res.drawable.ic_material_info), contentDescription = null) },
        action = if (onRetry == null) null else {
            { AppButton(onClick = onRetry, text = { Text(stringResource(Res.string.retry), style = StarTheme.typography.labelStrong) }) }
        },
    )
}

@Composable
fun EmptyContent(
    modifier: Modifier = Modifier.fillMaxSize(),
    message: String? = null,
    title: String = stringResource(Res.string.nothing),
    icon: DrawableResource = Res.drawable.ic_material_star_border,
    action: (@Composable () -> Unit)? = null,
) {
    com.zxhhyj.ui.basic.EmptyContent(
        title = title,
        modifier = modifier,
        message = message,
        icon = { Icon(vectorResource(icon), contentDescription = null) },
        action = action,
    )
}
