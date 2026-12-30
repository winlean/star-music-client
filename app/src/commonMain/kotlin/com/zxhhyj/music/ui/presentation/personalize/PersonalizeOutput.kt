package com.zxhhyj.music.ui.presentation.personalize

/** 个性化页向父协调器表达的导航意图。 / Navigation intents the personalization page emits. */
sealed interface PersonalizeOutput {

    data object OpenHomeLayout : PersonalizeOutput
    data object OpenLyricSettings : PersonalizeOutput
}
