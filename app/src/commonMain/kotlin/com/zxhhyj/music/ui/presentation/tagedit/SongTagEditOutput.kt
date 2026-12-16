package com.zxhhyj.music.ui.presentation.tagedit

/** 标签编辑页向父协调器表达的意图。 / Intents the tag editor emits to the parent coordinator. */
sealed interface SongTagEditOutput {

    /** 保存成功或用户完成后关闭当前页。 / Close the current page after a successful save or completion. */
    data object Close : SongTagEditOutput
}
