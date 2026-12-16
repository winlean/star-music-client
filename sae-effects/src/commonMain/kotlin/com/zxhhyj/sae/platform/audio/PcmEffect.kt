package com.zxhhyj.sae.platform.audio

/** 效果处理上下文；prepare 时固定，process 期间不变。 / Fixed at prepare time and immutable during process. */
data class EffectContext(
    val sampleRate: Int,
    val channels: Int,
    val maxBlockFrames: Int,
)

/** 效果参数描述，供 UI 自动生成控件。 / Parameter descriptor for auto-generated UI controls. */
data class EffectParam(
    val key: String,
    val label: String,
    val min: Float,
    val max: Float,
    val default: Float,
    val step: Float = 0.01f,
)

/** 效果元数据；新增效果只需注册 descriptor + factory。 / Register a descriptor and factory to add an effect. */
data class EffectDescriptor(
    val id: String,
    val name: String,
    val params: List<EffectParam> = emptyList(),
    val terminal: Boolean = false,
)

/**
 * PCM 块效果：输入输出帧数不变，音频线程原地处理。
 * PCM block effect: same frame count in/out, processed in place on the audio thread.
 */
interface PcmEffect {
    val id: String
    val params: List<EffectParam>
    val latencyFrames: Int get() = 0
    var enabled: Boolean

    /** 控制线程调用；分配缓冲、计算系数。 / Control thread: allocate buffers and compute coefficients. */
    fun prepare(context: EffectContext)

    /** 音频线程调用；原地处理，禁止分配 / 加锁。 / Audio thread: in-place processing with no allocation or locks. */
    fun process(buffer: FloatArray, frames: Int)

    /** 控制线程调用；实现内部用原子变量或命令环。 / Control thread; implementations use atomics or a command ring internally. */
    fun setParam(key: String, value: Float)

    fun reset() {}

    fun release() {}
}
