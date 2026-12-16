package com.zxhhyj.sae.platform.audio

import kotlinx.serialization.Serializable

/** 效果的持久化配置；id 对应 EffectDescriptor.id。 / Persisted effect config keyed by EffectDescriptor.id. */
@Serializable
data class EffectConfig(
    val id: String,
    val enabled: Boolean = true,
    val params: Map<String, Float> = emptyMap(),
)
