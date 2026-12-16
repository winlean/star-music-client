package com.zxhhyj.sae.platform

/** 空间音效的可选控制，不暴露 PCM 实现。 / Optional spatial-audio controls without exposing PCM implementation types. */
interface SpatialAudioControl {
    fun setEnableSpatial(value: Boolean)
    fun setWidth(value: Float)
}
