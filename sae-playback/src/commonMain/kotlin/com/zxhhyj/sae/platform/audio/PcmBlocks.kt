package com.zxhhyj.sae.platform.audio

/**
 * 补齐 PCM 块，返回实际读取的采样数；只有到文件尾才补零。读函数从临时缓冲的开头写入，返回 0 表示 EOF。
 * Fills a PCM block and returns its valid sample count. Only EOF is padded; each read starts at scratch index zero and returns 0 at EOF.
 */
inline fun readPcmBlock(
    destination: ShortArray,
    scratch: ShortArray,
    count: Int = destination.size,
    read: (ShortArray, Int) -> Int,
): Int {
    require(count in 0..destination.size) { "PCM block size exceeds the destination" }
    if (count == 0) return 0
    require(scratch.isNotEmpty() && scratch !== destination) { "PCM reads require a separate, nonempty scratch buffer" }

    var filled = 0
    while (filled < count) {
        val requested = minOf(count - filled, scratch.size)
        val samples = read(scratch, requested)
        check(samples in 0..requested) { "PCM read returned $samples for $requested requested samples" }
        if (samples == 0) {
            destination.fill(0, fromIndex = filled, toIndex = count)
            break
        }
        scratch.copyInto(destination, destinationOffset = filled, endIndex = samples)
        filled += samples
    }
    return filled
}

inline fun readPcmFrames(
    destination: FloatArray,
    scratch: FloatArray,
    channels: Int,
    frames: Int,
    read: (FloatArray, Int) -> Int,
): Int {
    require(channels > 0 && frames in 0..destination.size / channels)
    if (frames == 0) return 0
    val scratchFrames = scratch.size / channels
    require(scratchFrames > 0 && scratch !== destination)

    var filled = 0
    while (filled < frames) {
        val requested = minOf(frames - filled, scratchFrames)
        val actual = read(scratch, requested)
        check(actual in 0..requested) { "PCM read returned $actual for $requested requested frames" }
        if (actual == 0) {
            destination.fill(0f, fromIndex = filled * channels, toIndex = frames * channels)
            break
        }
        scratch.copyInto(destination, destinationOffset = filled * channels, endIndex = actual * channels)
        filled += actual
    }
    return filled
}

/**
 * s16 交错 PCM 的逐帧增益斜坡：累加到浮点缓冲并返回下一帧增益。上升用正步长，下降用负步长。
 * s16 interleaved per-frame gain ramp: mixes into a float accumulator and returns the next gain.
 * Positive steps raise gain; negative steps lower it.
 */
fun mixPcmRamp(
    input: ShortArray,
    count: Int,
    channels: Int,
    output: FloatArray,
    startGain: Float,
    targetGain: Float,
    stepPerFrame: Float,
): Float {
    require(channels > 0) { "PCM channel count must be positive" }
    require(count in 0..minOf(input.size, output.size)) { "PCM mixes require complete frames within both buffers" }
    return mixRamp(count, channels, output, startGain, targetGain, stepPerFrame) { input[it].toFloat() }
}

/**
 * f32 交错 PCM 的逐帧增益斜坡；鸿蒙输出端与 s16 端共用同一套交叉淡化语义。
 * f32 interleaved per-frame gain ramp; HarmonyOS shares the s16 crossfade semantics.
 */
fun mixF32Ramp(
    input: FloatArray,
    count: Int,
    channels: Int,
    output: FloatArray,
    startGain: Float,
    targetGain: Float,
    stepPerFrame: Float,
): Float {
    require(channels > 0) { "PCM channel count must be positive" }
    require(count in 0..minOf(input.size, output.size)) { "PCM mixes require complete frames within both buffers" }
    return mixRamp(count, channels, output, startGain, targetGain, stepPerFrame) { input[it] }
}

/** 两种采样格式共用的斜坡累加核心。 / Shared ramp accumulator for both sample formats. */
private inline fun mixRamp(
    count: Int,
    channels: Int,
    output: FloatArray,
    startGain: Float,
    targetGain: Float,
    stepPerFrame: Float,
    sampleAt: (Int) -> Float,
): Float {
    require(channels > 0) { "PCM channel count must be positive" }
    require(count in 0..output.size && count % channels == 0) { "PCM mixes require complete frames within both buffers" }
    require(startGain.isFinite() && targetGain.isFinite() && stepPerFrame.isFinite()) { "PCM gains must be finite" }
    require((stepPerFrame <= 0f || targetGain >= startGain) && (stepPerFrame >= 0f || targetGain <= startGain)) {
        "PCM gain step must point toward its target"
    }

    var gain = startGain
    var offset = 0
    while (offset < count) {
        val nextFrame = offset + channels
        while (offset < nextFrame) {
            output[offset] += sampleAt(offset) * gain
            offset++
        }
        gain = when {
            gain == targetGain -> gain
            stepPerFrame > 0f -> minOf(gain + stepPerFrame, targetGain)
            stepPerFrame < 0f -> maxOf(gain + stepPerFrame, targetGain)
            else -> gain
        }
    }
    return gain
}
