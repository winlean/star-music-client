package com.zxhhyj.music.feature.medialibrary.api

/** 媒体源详情页向父协调器表达的意图。 / Intents the media-source detail emits to the parent coordinator. */
sealed interface MediaSourceOutput {

    /** 来源已不存在，关闭当前页。 / The source no longer exists; close the page. */
    data object SourceMissing : MediaSourceOutput

    /** 打开账号页管理云曲库账号。 / Open the account page to manage the cloud-library account. */
    data object OpenAccount : MediaSourceOutput
}
