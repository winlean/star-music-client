package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable

/** 个性化页需要的导航动作；页面不再直接依赖 presenter。 / Navigation actions the personalize page needs; the page no longer depends on a presenter. */
internal class PersonalizeActions(
    val openHomeLayout: () -> Unit,
    val openLyricSettings: () -> Unit,
)

/** 个性化页的一行，同组的行共享一张卡片。 / A personalization row; rows in the same group share a card. */
internal class PersonalizeSection(
    val id: String,
    val order: Int,
    val group: String,
    val visible: @Composable () -> Boolean = { true },
    val content: @Composable (PersonalizeActions) -> Unit,
)
