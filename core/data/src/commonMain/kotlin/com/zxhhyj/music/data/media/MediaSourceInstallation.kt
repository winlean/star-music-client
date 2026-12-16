package com.zxhhyj.music.data.media

import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderRegistry
import com.zxhhyj.sae.data.media.MediaSourceInstallation

/** App process binding only; independent SAE consumers own their own installation/registry. */
private val mediaSources = MediaSourceInstallation()

fun installMediaSourceFactories(factories: List<MediaSourceProviderFactory>) = mediaSources.install(factories)
fun registeredMediaSourceTypes(): Set<String> = mediaSources.availableTypes()
fun installedMediaSourceDescriptors(): List<MediaSourceDescriptor> = mediaSources.descriptors()
fun createInstalledMediaSourceRegistry(): MediaSourceProviderRegistry = mediaSources.createRegistry()
