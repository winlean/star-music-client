package com.zxhhyj.music.ui.screen.medialib

import com.zxhhyj.music.ui.feature.MediaSourceAction
import com.zxhhyj.music.ui.feature.MediaSourceActionKind
import com.zxhhyj.sae.domain.model.media.LOCAL_MEDIA_SOURCE_ID
import com.zxhhyj.sae.domain.model.media.MediaSource

/** A scan updates the index once. Enabling a source is a separate user choice. */
internal class SourceDetailControls(
    source: MediaSource,
    actions: List<MediaSourceAction>,
    scanning: Boolean,
    importingLocal: Boolean,
    changingEnabled: Boolean,
) {
    val isLocal = source.id == LOCAL_MEDIA_SOURCE_ID
    private val available = actions.filter { it.providerType == source.providerType }
    private val kinds = available.map { it.kind }
    val canScan = if (isLocal) {
        MediaSourceActionKind.LocalScan in kinds
    } else {
        MediaSourceActionKind.Navidrome in kinds || MediaSourceActionKind.StarMusicCloud in kinds
    }
    val imports = available.filter { isLocal && it.kind.pickerKind != null }
    val showImports = source.enabled && imports.isNotEmpty()
    val importing = isLocal && importingLocal
    val busy = scanning || importing || changingEnabled
    val canStartScan = source.enabled && canScan && !busy
}
