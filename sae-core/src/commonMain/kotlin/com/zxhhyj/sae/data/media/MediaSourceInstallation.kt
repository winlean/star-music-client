package com.zxhhyj.sae.data.media

import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderRegistry
import com.zxhhyj.sae.data.media.provider.indexMediaSourceFactories

/**
 * 启动时安装一次的工厂清单，不持有媒体引擎或 provider 实例。
 * 引擎不强制任何来源类型：默认/受保护来源由 app 的引擎构造参数显式给出。
 * A factory profile installed once at startup, without holding engine or provider instances.
 * The engine mandates no source type; default/protected sources are explicit app parameters.
 */
class MediaSourceInstallation {
    private var installed: Map<String, MediaSourceProviderFactory>? = null

    fun install(factories: List<MediaSourceProviderFactory>) {
        check(installed == null) { "Media source factories are already installed" }
        installed = indexMediaSourceFactories(factories)
    }

    fun availableTypes(): Set<String> = requireInstalled().keys

    fun descriptors(): List<com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor> =
        requireInstalled().values.map { it.descriptor }

    fun createRegistry(): MediaSourceProviderRegistry = MediaSourceProviderRegistry(requireInstalled().values.toList())

    private fun requireInstalled(): Map<String, MediaSourceProviderFactory> =
        checkNotNull(installed) { "Install media source factories before using the media engine" }
}

