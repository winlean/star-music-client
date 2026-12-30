package com.zxhhyj.music.ui.feature

import androidx.compose.runtime.Composable
import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.SourceActionKind
import com.zxhhyj.music.resources.Res
import com.zxhhyj.music.resources.ic_material_folder
import com.zxhhyj.music.resources.ic_material_insert_drive_file
import com.zxhhyj.music.resources.ic_material_refresh
import com.zxhhyj.music.resources.ic_material_cloud_download
import com.zxhhyj.music.resources.ic_material_link
import com.zxhhyj.music.resources.local_import_directory
import com.zxhhyj.music.resources.local_import_directory_hint
import com.zxhhyj.music.resources.local_import_files
import com.zxhhyj.music.resources.local_import_files_hint
import com.zxhhyj.music.resources.media_scan_hint
import com.zxhhyj.music.resources.refresh_local_media_lib
import com.zxhhyj.music.resources.navidrome_sign_in_hint
import com.zxhhyj.music.resources.source_provider_navidrome
import com.zxhhyj.music.resources.star_music_cloud
import com.zxhhyj.music.resources.media_add_cloud_hint
import org.jetbrains.compose.resources.stringResource

/**
 * 从 SAE 来源描述符生成 Add-Source 入口：动作与能力由 provider descriptor 唯一声明。
 * Generates Add-Source actions from SAE source descriptors; the descriptor is the single source of truth.
 */
internal fun mediaSourceActions(descriptors: List<MediaSourceDescriptor>): List<MediaSourceAction> =
    descriptors.flatMap { descriptor ->
        descriptor.actions.mapNotNull { action ->
            val uiKind = action.toUiKind() ?: return@mapNotNull null
            MediaSourceAction(
                id = action.id,
                kind = uiKind,
                providerType = descriptor.type,
                title = action.title(),
                icon = action.icon(),
                subtitle = action.subtitle(),
            )
        }
    }

private fun com.zxhhyj.sae.data.media.provider.SourceActionDescriptor.toUiKind(): MediaSourceActionKind? =
    when (kind) {
        SourceActionKind.SCAN -> MediaSourceActionKind.LocalScan
        SourceActionKind.IMPORT_FILES -> MediaSourceActionKind.LocalFiles
        SourceActionKind.IMPORT_DIRECTORY -> MediaSourceActionKind.LocalDirectory
        SourceActionKind.CONFIGURE -> when (formId) {
            "navidrome" -> MediaSourceActionKind.Navidrome
            "star-music-cloud" -> MediaSourceActionKind.StarMusicCloud
            // 未知表单由 app 未注册：不生成入口（不假装已安装）。
            else -> null
        }
    }

private fun com.zxhhyj.sae.data.media.provider.SourceActionDescriptor.title() = when (kind) {
    SourceActionKind.SCAN -> Res.string.refresh_local_media_lib
    SourceActionKind.IMPORT_FILES -> Res.string.local_import_files
    SourceActionKind.IMPORT_DIRECTORY -> Res.string.local_import_directory
    SourceActionKind.CONFIGURE -> when (formId) {
        "star-music-cloud" -> Res.string.star_music_cloud
        "navidrome" -> Res.string.source_provider_navidrome
        // 未知表单在 toUiKind 里已过滤，不会走到这里。 / Unknown forms are filtered out in toUiKind.
        else -> Res.string.source_provider_navidrome
    }
}

private fun com.zxhhyj.sae.data.media.provider.SourceActionDescriptor.icon() = when (kind) {
    SourceActionKind.SCAN -> Res.drawable.ic_material_refresh
    SourceActionKind.IMPORT_FILES -> Res.drawable.ic_material_insert_drive_file
    SourceActionKind.IMPORT_DIRECTORY -> Res.drawable.ic_material_folder
    SourceActionKind.CONFIGURE ->
        if (formId == "star-music-cloud") Res.drawable.ic_material_cloud_download else Res.drawable.ic_material_link
}

private fun com.zxhhyj.sae.data.media.provider.SourceActionDescriptor.subtitle(): @Composable () -> String =
    when (kind) {
        SourceActionKind.SCAN -> { { stringResource(Res.string.media_scan_hint) } }
        SourceActionKind.IMPORT_FILES ->
            { { stringResource(Res.string.local_import_files_hint) } }
        SourceActionKind.IMPORT_DIRECTORY -> { { stringResource(Res.string.local_import_directory_hint) } }
        SourceActionKind.CONFIGURE -> {
            val resource = when (formId) {
                "star-music-cloud" -> Res.string.media_add_cloud_hint
                "navidrome" -> Res.string.navidrome_sign_in_hint
                // 未知表单在 toUiKind 里已过滤，不会走到这里。 / Unknown forms are filtered out in toUiKind.
                else -> Res.string.navidrome_sign_in_hint
            }
            { stringResource(resource) }
        }
    }
