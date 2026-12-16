package com.zxhhyj.sae.platform.audio

/**
 * 效果描述符与构造工厂注册表；实际生效的效果由播放后端注入的 EffectRack 决定。
 * Registers effect descriptors/factories. The injected EffectRack determines the actual active chain.
 */
object EffectRegistry {

    private val factories = LinkedHashMap<String, () -> PcmEffect>()
    private val descriptorById = LinkedHashMap<String, EffectDescriptor>()
    private var defaultsRegistered = false

    /** 由接入 PCM 管线的原生后端调用（Android / HarmonyOS）。 / Installed by native PCM backends (Android / HarmonyOS). */
    fun registerDefaults() {
        if (defaultsRegistered) return
        defaultsRegistered = true
        register(EqualizerEffect.descriptor) { EqualizerEffect() }
        register(LimiterEffect.descriptor) { LimiterEffect() }
        register(SpatialEffect.descriptor) { SpatialEffect() }
    }

    fun register(descriptor: EffectDescriptor, factory: () -> PcmEffect) {
        require(descriptor.id.isNotBlank()) { "Effect id must not be blank" }
        require(descriptor.id !in factories) { "Effect already registered: ${descriptor.id}" }
        descriptorById[descriptor.id] = descriptor
        factories[descriptor.id] = factory
    }

    fun create(id: String): PcmEffect? = factories[id]?.invoke()

    fun descriptor(id: String): EffectDescriptor? = descriptorById[id]

    fun descriptors(): List<EffectDescriptor> = descriptorById.values.toList()
}
