package com.zxhhyj.music.ui.sheet

import com.zxhhyj.music.ui.component.MusicLazyColumn
import com.zxhhyj.music.domain.settings.SettingsController

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zxhhyj.music.ui.content.PrivacyPolicyURL
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.platform.openUrl
import com.zxhhyj.music.resources.Res
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSpacer
import com.zxhhyj.ui.basic.item.ItemSubTitle
import com.zxhhyj.ui.basic.item.ItemTint
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import com.zxhhyj.music.resources.app_name
import com.zxhhyj.music.resources.ic_material_check
import com.zxhhyj.music.resources.ic_material_star_rate
import com.zxhhyj.music.resources.post_notifications_permission
import com.zxhhyj.music.resources.post_notifications_permission_info
import com.zxhhyj.music.resources.privacy_policy
import com.zxhhyj.music.resources.read_and_agree
import com.zxhhyj.music.resources.read_internal_storage_permission
import com.zxhhyj.music.resources.read_internal_storage_permission_info
import com.zxhhyj.music.resources.request_permission
import com.zxhhyj.music.resources.splash_dialog_text
import com.zxhhyj.music.ui.presentation.overlay.LocalOverlayActions

/**
 * 首次启动 / 隐私政策确认面板。
 *
 * Android-only 的 `Activity.finish()` 与 `ActivityUtils.openUrl(activity, url)` 已替换为
 * 返回键由主界面返回调度器处理；外部链接走平台契约 [openUrl]。
 */
@Composable
fun StartSheet() {
    val actions = LocalOverlayActions.current
    MusicLazyColumn(modifier = Modifier.background(StarTheme.colors.background)) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = vectorResource(Res.drawable.ic_material_star_rate),
                    contentDescription = null,
                    tint = StarTheme.colors.primary,
                    modifier = Modifier.size(80.dp)
                )
                Text(
                    text = stringResource(Res.string.app_name),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = StarTheme.colors.onSurface
                )
            }
        }
        item { ItemSpacer() }
        item {
            RoundColumn {
                ItemTint {
                    val policyTitle = stringResource(Res.string.privacy_policy)
                    val message = stringResource(Res.string.splash_dialog_text, policyTitle)
                    Text(text = buildAnnotatedString {
                        append(message)
                        val policyStart = message.indexOf(policyTitle)
                        if (policyStart >= 0) {
                            addStyle(
                                style = SpanStyle(
                                    color = StarTheme.colors.primary,
                                    fontWeight = FontWeight.Bold,
                                ),
                                start = policyStart,
                                end = policyStart + policyTitle.length,
                            )
                        }
                    }, color = StarTheme.colors.onSurface, modifier = Modifier.clickable {
                        openUrl(PrivacyPolicyURL)
                    })
                }
            }
        }
        if (PlatformInfo.platformName != "web") {
            item { ItemSpacer() }
            item {
                ItemSubTitle {
                    Text(text = stringResource(Res.string.request_permission))
                }
            }
            item {
                RoundColumn {
                    Item(text = { Text(text = stringResource(Res.string.read_internal_storage_permission)) },
                        subText = { Text(text = stringResource(Res.string.read_internal_storage_permission_info)) }) {

                    }
                    ItemDivider()
                    Item(text = { Text(text = stringResource(Res.string.post_notifications_permission)) },
                        subText = { Text(text = stringResource(Res.string.post_notifications_permission_info)) }) {

                    }
                }
            }
        }
        item { ItemSpacer() }
        item {
            StarTheme(
                colorScheme = StarTheme.colors.copy(
                    primary = Color.White,
                    onSurface = Color.White,
                    onSurfaceVariant = Color.White,
                    surface = StarTheme.colors.primary,
                )
            ) {
                RoundColumn {
                    ItemArrowRight(icon = {
                        Icon(
                            imageVector = vectorResource(Res.drawable.ic_material_check),
                            contentDescription = null
                        )
                    },
                        text = { Text(text = stringResource(Res.string.read_and_agree)) },
                        subText = { }) {
                        SettingsController.AgreePrivacyPolicy = true
                        actions.popSheet()
                    }
                }
            }
        }
        item { ItemSpacer() }
    }
}
