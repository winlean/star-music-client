package com.zxhhyj.music.ui.feature

import com.zxhhyj.music.data.media.StarMusicCloudProviderFactory
import com.zxhhyj.sae.data.media.provider.LocalStoreCapability
import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.SourceActionDescriptor
import com.zxhhyj.sae.data.media.provider.SourceActionKind
import com.zxhhyj.sae.data.media.provider.local.LocalMediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.navidrome.NavidromeMediaSourceProviderFactory
import com.zxhhyj.sae.platform.LocalStoreProfiles
import kotlin.test.Test
import kotlin.test.assertEquals

/** 来源操作完全由已安装的 SAE provider 描述符生成。 / Source actions come solely from installed SAE provider descriptors. */
class MediaSourceActionsTest {

    @Test
    fun sourceActionsFollowActualSaeProfilesAndInstalledProviders() {
        assertEquals(
            listOf("local.scan", "local.files", "local.directory"),
            mediaSourceActions(descriptors(LocalStoreProfiles.android)).map { it.id },
        )
        assertEquals(
            listOf("local.scan", "local.files", "local.directory"),
            mediaSourceActions(descriptors(LocalStoreProfiles.harmony)).map { it.id },
        )
        assertEquals(
            emptyList<String>(),
            mediaSourceActions(descriptors(emptySet())).map { it.id },
        )
        assertEquals(
            listOf("star-music-cloud"),
            mediaSourceActions(descriptors(emptySet()) + StarMusicCloudProviderFactory().descriptor).map { it.id },
        )

        // 原生端注册的 Navidrome 会出现在「添加音乐」里，并映射到自己的表单。 / The native Navidrome provider surfaces its own entry.
        val navidrome = mediaSourceActions(
            listOf(
                NavidromeMediaSourceProviderFactory {
                    error("Descriptor lookup must not create HTTP transport")
                }.descriptor,
            ),
        )
        assertEquals(listOf("navidrome"), navidrome.map { it.id })
        assertEquals(MediaSourceActionKind.Navidrome, navidrome.single().kind)

        val newSource = NavidromeMediaSourceProviderFactory {
            error("Descriptor lookup must not create HTTP transport")
        }.descriptor.copy(
            type = "future-source",
            actions = listOf(SourceActionDescriptor("future-source", SourceActionKind.CONFIGURE, "future-form")),
        )
        // 内核接受新的来源/表单 ID；app 未安装的表单不生成入口。 / The kernel accepts new source/form IDs; an uninstalled app form yields no action.
        assertEquals(emptyList<MediaSourceAction>(), mediaSourceActions(listOf(newSource)))
    }

    private fun descriptors(capabilities: Set<LocalStoreCapability>): List<MediaSourceDescriptor> =
        listOf(LocalMediaSourceProviderFactory(capabilities) { error("UI must not create a store") }.descriptor)
}
