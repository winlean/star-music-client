package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.ui.screen.personalize.PersonalizeLyricLink
import com.zxhhyj.music.ui.screen.personalize.PersonalizeSongPreview
import com.zxhhyj.music.ui.screen.personalize.PersonalizeSoundQualityLabel
import com.zxhhyj.music.ui.screen.personalize.PersonalizeThemeLink

private const val APPEARANCE_GROUP = "appearance"

/** 各端共享的个性化入口，顺序独立于平台附加顺序。/ Shared personalization entries ordered independently of platform extras. */
internal val StarCommonPersonalizeSections: List<PersonalizeSection> = listOf(
    PersonalizeSection("sound-quality-label", 10, APPEARANCE_GROUP) {
        PersonalizeSoundQualityLabel()
    },
    PersonalizeSection("song-preview", 30, "preview") {
        PersonalizeSongPreview()
    },
    PersonalizeSection("lyric-settings", 40, "lyrics") { actions ->
        PersonalizeLyricLink(actions.openLyricSettings)
    },
    PersonalizeSection("theme-settings", 50, "theme") { actions ->
        PersonalizeThemeLink(actions.openTheme)
    },
)

/** 共享个性化入口加平台附加分区。/ Shared personalization entries plus platform extra sections. */
internal fun personalizeSections(extra: List<PersonalizeSection> = emptyList()): List<PersonalizeSection> =
    StarCommonPersonalizeSections + extra
