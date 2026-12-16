package com.zxhhyj.music.ui.screen.about
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import com.zxhhyj.ui.basic.Icon
import com.zxhhyj.ui.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.zxhhyj.music.ui.content.GitProjectHome
import com.zxhhyj.music.ui.content.PrivacyPolicyURL
import com.zxhhyj.music.ui.content.RedBookHome
import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.platform.openMail
import com.zxhhyj.music.platform.openUrl
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.about
import com.zxhhyj.music.resources.about_link
import com.zxhhyj.music.resources.contact_label
import com.zxhhyj.music.resources.gitee
import com.zxhhyj.music.resources.ic_material_link
import com.zxhhyj.music.resources.ic_material_star_rate
import com.zxhhyj.music.resources.mail
import com.zxhhyj.music.resources.privacy_policy
import com.zxhhyj.music.resources.qq_group
import com.zxhhyj.music.resources.red_book
import com.zxhhyj.music.resources.version
import com.zxhhyj.ui.basic.AppCenterTopBar
import com.zxhhyj.ui.basic.AppScaffold
import com.zxhhyj.ui.basic.RoundColumn
import com.zxhhyj.ui.basic.item.Item
import com.zxhhyj.ui.basic.item.ItemArrowRight
import com.zxhhyj.ui.basic.item.ItemDivider
import com.zxhhyj.ui.basic.item.ItemSubTitle
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource


@Composable
fun AboutScreen(
) {
    AppScaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            AppCenterTopBar(title = { Text(text = stringResource(Res.string.about)) })
        }) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(), contentPadding = insets) {
            item {
                RoundColumn() {
                    Item(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_star_rate),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.version)) },
                        subText = { Text(text = "${PlatformInfo.versionName} (${PlatformInfo.versionCode})") }) {
                        //不需要反?
                    }
                }
            }
            item {
                ItemSubTitle {
                    Text(text = stringResource(Res.string.about_link))
                }
            }
            item {
                RoundColumn() {
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_link),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.privacy_policy)) },
                        subText = { }) {
                        openUrl(PrivacyPolicyURL)
                    }
                    ItemDivider()
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_link),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.gitee)) },
                        subText = { }) {
                        openUrl(GitProjectHome)
                    }
                }
            }
            item {
                ItemSubTitle {
                    Text(text = stringResource(Res.string.contact_label))
                }
            }
            item {
                RoundColumn() {
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_link),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.mail)) },
                        subText = { }) {
                        openMail("957447668@qq.com")
                    }
                    ItemDivider()
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_link),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.red_book)) },
                        subText = { }) {
                        openUrl(RedBookHome)
                    }
                    ItemDivider()
                    ItemArrowRight(
                        icon = {
                            Icon(
                                imageVector = vectorResource(Res.drawable.ic_material_link),
                                contentDescription = null
                            )
                        },
                        text = { Text(text = stringResource(Res.string.qq_group)) },
                        subText = { }) {
                        // ?ActivityUtils.openQQGroup 的等价实现（mqqopensdkapi scheme，交给平?openUrl 打开?
                        openUrl(
                            "mqqopensdkapi://bizAgent/qm/qr?url=http%3A%2F%2Fqm.qq.com%2Fcgi-bin%2Fqm%2Fqr%3Ffrom%3Dapp%26p%3Dandroid%26jump_from%3Dwebapi%26k%3D" +
                                "Cd-49roM1cv_k39_CJmsBh_J3AS9m3Mz"
                        )
                    }
                }
            }
        }
    }
}
