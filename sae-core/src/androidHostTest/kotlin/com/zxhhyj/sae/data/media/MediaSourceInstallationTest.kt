package com.zxhhyj.sae.data.media

import com.zxhhyj.sae.data.media.provider.MediaPage
import com.zxhhyj.sae.data.media.provider.MediaSourceDescriptor
import com.zxhhyj.sae.data.media.provider.MediaSourceProvider
import com.zxhhyj.sae.data.media.provider.MediaSourceProviderFactory
import com.zxhhyj.sae.domain.model.media.MediaCapability
import com.zxhhyj.sae.domain.model.media.MediaItemRef
import com.zxhhyj.sae.domain.model.media.MediaSource
import com.zxhhyj.sae.domain.model.media.ProviderResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertSame

/** 工厂注册表：不提前创建 provider，也不强制某种来源必然存在。 / The registry creates no provider early and mandates no source type. */
class MediaSourceInstallationTest {

    private class RecordingFactory(
        override val type: String,
        override val displayName: String = type,
    ) : MediaSourceProviderFactory {
        var creationCount: Int = 0
            private set

        override val descriptor: MediaSourceDescriptor = MediaSourceDescriptor(
            type = type,
            displayName = displayName,
            capabilities = setOf(MediaCapability.BROWSE, MediaCapability.PLAY),
        )

        override fun create(): MediaSourceProvider {
            creationCount++
            return object : MediaSourceProvider {
                override val type: String get() = this@RecordingFactory.type
                override val displayName: String get() = displayName
                override val capabilities: Set<MediaCapability> get() = this@RecordingFactory.descriptor.capabilities
                override suspend fun test(source: MediaSource) = ProviderResult.Success(Unit)
                override suspend fun browse(source: MediaSource, parentKey: String?, cursor: String?) =
                    ProviderResult.Success(MediaPage(emptyList()))
                override suspend fun resolvePlayback(source: MediaSource, ref: MediaItemRef): Nothing =
                    error("No playback in this fixture")
            }
        }
    }

    @Test
    fun factoryInstallationAndTypeQueryNeverCreateProviders() {
        val install = MediaSourceInstallation()
        val local = RecordingFactory("local")
        val remote = RecordingFactory("remote")
        val inputs = mutableListOf(local, remote)

        install.install(inputs)
        inputs.clear()

        assertEquals(setOf(local.type, remote.type), install.availableTypes())
        assertEquals(listOf(0, 0), listOf(local.creationCount, remote.creationCount))
        assertEquals(setOf(local.type, remote.type), install.descriptors().map { it.type }.toSet())
        val registry = install.createRegistry()
        assertEquals(install.availableTypes(), registry.availableTypes())
        assertEquals(listOf(1, 1), listOf(local.creationCount, remote.creationCount))
        val provider = assertNotNull(registry.provider(remote.type))
        assertSame(provider, registry.provider(remote.type))
    }

    @Test
    fun installationRequiresAnExplicitProfileAndRejectsDuplicates() {
        val install = MediaSourceInstallation()
        val remote = RecordingFactory("remote")

        assertFailsWith<IllegalStateException> { install.createRegistry() }
        assertFailsWith<IllegalStateException> { install.availableTypes() }
        // 不强制本地来源：只有远程来源的注册表也是合法 profile。
        install.install(listOf(remote))
        assertEquals(setOf("remote"), install.availableTypes())
        assertFailsWith<IllegalStateException> { install.install(listOf(remote)) }
        assertEquals(0, remote.creationCount)
    }

    @Test
    fun duplicateFactoryTypesAreRejectedBeforeAnyProviderIsCreated() {
        val install = MediaSourceInstallation()
        assertFailsWith<IllegalArgumentException> {
            install.install(
                listOf(
                    RecordingFactory("local"),
                    RecordingFactory("local"),
                ),
            )
        }
        assertFailsWith<IllegalStateException> { install.availableTypes() }
    }
}
