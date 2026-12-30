package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.ui.screen.personalize.PersonalizeHomeLink
import com.zxhhyj.music.ui.screen.personalize.PersonalizeLyricLink
import com.zxhhyj.music.ui.screen.personalize.PersonalizeSoundQualityLabel

/** 各端共享的个性化入口，顺序独立于平台附加顺序。/ Shared personalization entries ordered independently of platform extras. */
internal val StarCommonPersonalizeSections: List<PersonalizeSection> = listOf(
    PersonalizeSection("home-layout", 5, "library") { actions ->
        PersonalizeHomeLink(actions.openHomeLayout)
    },
    PersonalizeSection("sound-quality-label", 10, "library") {
        PersonalizeSoundQualityLabel()
    },
    PersonalizeSection("lyric-settings", 40, "lyrics") { actions ->
        PersonalizeLyricLink(actions.openLyricSettings)
    },
)

/** 共享个性化入口加平台附加分区。/ Shared personalization entries plus platform extra sections. */
internal fun personalizeSections(extra: List<PersonalizeSection> = emptyList()): List<PersonalizeSection> =
    StarCommonPersonalizeSections + extra
