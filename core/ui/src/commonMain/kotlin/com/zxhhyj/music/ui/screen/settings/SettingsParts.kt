package com.zxhhyj.music.ui.screen.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.IconButton
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_visibility
import com.zxhhyj.music.resources.ic_material_visibility_off
import com.zxhhyj.music.resources.settings_hide_password
import com.zxhhyj.music.resources.settings_show_password
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.adaptiveContentHorizontalPadding
import com.zxhhyj.ui.basic.AppTextField
import com.zxhhyj.ui.basic.RoundColumn
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

/** 设置分组：标题 + 圆角卡片，卡片内统一间距。 / Settings section: heading plus a rounded card with shared spacing. */
@Composable
fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = adaptiveContentHorizontalPadding,
                    vertical = StarTheme.spacing.sm,
                )
                .padding(top = StarTheme.spacing.lg),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        RoundColumn {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = StarTheme.spacing.lg,
                        vertical = StarTheme.spacing.md,
                    ),
                verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.md),
            ) {
                content()
            }
        }
    }
}

/** 行式设置分组：内容由 `Item`/`ItemSwitcher` 等自带内边距的整行组成。 / Row-based settings section. */
@Composable
fun SettingsRowSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = adaptiveContentHorizontalPadding)
                .padding(top = StarTheme.spacing.lg, bottom = StarTheme.spacing.sm),
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        RoundColumn {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

/** 带标签/说明/密码可见性切换的输入框。 / Field with label, description and password visibility toggle. */
@Composable
fun SettingsField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    description: String? = null,
    isSecret: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    enabled: Boolean = true,
) {
    var revealed by remember { mutableStateOf(false) }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(StarTheme.spacing.xs),
    ) {
        Text(
            text = label,
            color = StarTheme.colors.onSurfaceVariant,
            style = StarTheme.typography.caption,
        )
        AppTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true,
            isError = isError,
            placeholder = placeholder?.let { hint -> { Text(text = hint) } },
            visualTransformation = if (isSecret && !revealed) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            trailingIcon = if (isSecret) {
                {
                    IconButton(
                        onClick = { revealed = !revealed },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            imageVector = vectorResource(
                                if (revealed) Res.drawable.ic_material_visibility_off
                                else Res.drawable.ic_material_visibility
                            ),
                            contentDescription = stringResource(
                                if (revealed) Res.string.settings_hide_password
                                else Res.string.settings_show_password
                            ),
                            tint = StarTheme.colors.onSurfaceVariant,
                        )
                    }
                }
            } else {
                null
            },
        )
        description?.let { text ->
            Text(
                text = text,
                color = if (isError) StarTheme.colors.error else StarTheme.colors.onSurfaceVariant,
                style = StarTheme.typography.caption,
            )
        }
    }
}

/** 一排互斥选项（服务商、搜索服务商等）。 / A row of mutually exclusive choices. */
@Composable
fun <T> SettingsChoiceRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(StarTheme.spacing.sm),
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = StarTheme.sizes.buttonMinHeight)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        if (active) StarTheme.colors.selectedContainer else StarTheme.colors.surface
                    )
                    .border(
                        width = 1.dp,
                        color = if (active) StarTheme.colors.primary else StarTheme.colors.outline,
                        shape = RoundedCornerShape(percent = 50),
                    )
                    .clickable { onSelect(value) }
                    .padding(vertical = StarTheme.spacing.sm, horizontal = StarTheme.spacing.sm),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) StarTheme.colors.primary else StarTheme.colors.onSurfaceVariant,
                    style = StarTheme.typography.caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
