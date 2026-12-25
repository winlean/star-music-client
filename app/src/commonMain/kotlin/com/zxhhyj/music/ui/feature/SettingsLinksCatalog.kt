package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.platform.PlatformInfo
import com.zxhhyj.music.platform.currentDateParts
import com.zxhhyj.music.platform.supportsDownloads
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.about
import com.zxhhyj.music.resources.about_info
import com.zxhhyj.music.resources.account
import com.zxhhyj.music.resources.account_info
import com.zxhhyj.music.resources.audio
import com.zxhhyj.music.resources.audio_info
import com.zxhhyj.music.resources.birthday_wish
import com.zxhhyj.music.resources.ic_material_border_color
import com.zxhhyj.music.resources.ic_material_equalizer
import com.zxhhyj.music.resources.ic_material_miscellaneous_services
import com.zxhhyj.music.resources.ic_material_person
import com.zxhhyj.music.resources.ic_material_science
import com.zxhhyj.music.resources.ic_material_source
import com.zxhhyj.music.resources.ic_material_save
import com.zxhhyj.music.resources.downloads_info
import com.zxhhyj.music.resources.downloads_title
import com.zxhhyj.music.resources.ic_material_star_rate
import com.zxhhyj.music.resources.lab
import com.zxhhyj.music.resources.lab_info
import com.zxhhyj.music.resources.media_lib
import com.zxhhyj.music.resources.media_lib_info
import com.zxhhyj.music.resources.misc
import com.zxhhyj.music.resources.personalize
import com.zxhhyj.music.resources.personalize_info
import com.zxhhyj.music.resources.stats_info
import com.zxhhyj.music.resources.stats_title
import com.zxhhyj.music.ui.navigation.ScreenDestination
import org.jetbrains.compose.resources.stringResource

/** 更多页按平台能力与当前已启用的设置行装配入口。 / Settings links assembled by platform capabilities and enabled rows. */
internal val StarSettingsLinks: List<SettingsLink>
    get() = settingsLinks(
        supportsDownloads = supportsDownloads,
        showLab = StarLabSettingRows.isNotEmpty(),
    )

internal fun settingsLinks(
    supportsDownloads: Boolean,
    showLab: Boolean,
): List<SettingsLink> = allSettingsLinks.filter { link ->
    when (link.id) {
        "downloads" -> supportsDownloads
        "lab" -> showLab
        else -> true
    }
}

private val allSettingsLinks: List<SettingsLink> = listOf(
    SettingsLink(
        id = "account",
        route = ScreenDestination.Account,
        group = 0,
        order = 0,
        title = Res.string.account,
        icon = Res.drawable.ic_material_person,
        summary = { stringResource(Res.string.account_info) },
    ),
    SettingsLink(
        id = "stats",
        route = ScreenDestination.Stats,
        group = 2,
        order = 0,
        title = Res.string.stats_title,
        icon = Res.drawable.ic_material_equalizer,
        summary = { stringResource(Res.string.stats_info) },
    ),
    SettingsLink(
        id = "downloads",
        route = ScreenDestination.Downloads,
        group = 2,
        order = 1,
        title = Res.string.downloads_title,
        icon = Res.drawable.ic_material_save,
        summary = { stringResource(Res.string.downloads_info) },
    ),
    SettingsLink(
        id = "audio",
        route = ScreenDestination.Audio,
        group = 2,
        order = 2,
        title = Res.string.audio,
        icon = Res.drawable.ic_material_equalizer,
        summary = { stringResource(Res.string.audio_info) },
    ),
    SettingsLink(
        id = "personalize",
        route = ScreenDestination.Personalize,
        group = 3,
        order = 0,
        title = Res.string.personalize,
        icon = Res.drawable.ic_material_border_color,
        summary = { stringResource(Res.string.personalize_info) },
    ),
    SettingsLink(
        id = "media-library",
        route = ScreenDestination.MediaLibrarySettings,
        group = 3,
        order = 1,
        title = Res.string.media_lib,
        icon = Res.drawable.ic_material_source,
        summary = { stringResource(Res.string.media_lib_info) },
    ),
    SettingsLink(
        id = "lab",
        route = ScreenDestination.Lab,
        group = 3,
        order = 2,
        title = Res.string.lab,
        icon = Res.drawable.ic_material_science,
        summary = { stringResource(Res.string.lab_info) },
    ),
    SettingsLink(
        id = "misc",
        route = ScreenDestination.Misc,
        group = 3,
        order = 3,
        title = Res.string.misc,
        icon = Res.drawable.ic_material_miscellaneous_services,
        summary = { stringResource(Res.string.misc) },
    ),
    SettingsLink(
        id = "about",
        route = ScreenDestination.About,
        group = 3,
        order = 4,
        title = Res.string.about,
        icon = Res.drawable.ic_material_star_rate,
        summary = {
            val today = currentDateParts()
            if (today.month == 12 && today.day == 13) {
                stringResource(Res.string.birthday_wish, today.year - 2003)
            } else {
                stringResource(Res.string.about_info, PlatformInfo.versionName)
            }
        },
    ),
)
