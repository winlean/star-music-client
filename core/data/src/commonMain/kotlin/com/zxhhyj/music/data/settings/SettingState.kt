package com.zxhhyj.music.data.settings

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zxhhyj.music.platform.KeyValueStore
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

/**
 * Compose 可观察的设置项状态：读写会同步持久化到 [KeyValueStore]。
 * 用于替代原 ComposeDataSaver 的 `mutableDataSaverStateOf`。
 * Observable settings state: reads and writes persist to [KeyValueStore] synchronously.
 */
@Stable
class SettingState<T> constructor(
    private val key: String,
    private val defaultValue: T,
    private val serializer: KSerializer<T>
) : MutableState<T> {

    private var backing by mutableStateOf(readFromStore())

    private fun readFromStore(): T {
        val raw = settingsStore.getString(key) ?: return defaultValue
        return runCatching { settingsJson.decodeFromString(serializer, raw) }
            .getOrDefault(defaultValue)
    }

    private fun writeToStore(newValue: T) {
        if ((newValue as Any?) == null) {
            settingsStore.remove(key)
        } else {
            settingsStore.putString(key, settingsJson.encodeToString(serializer, newValue))
        }
    }

    override var value: T
        get() = backing
        set(newValue) {
            backing = newValue
            writeToStore(newValue)
        }

    override fun component1(): T = value

    override fun component2(): (T) -> Unit = { value = it }
}

/**
 * 创建一个持久化的 Compose 状态，用作 `var x by mutableSettingStateOf(...)`。
 * Create a persisted Compose state for `var x by mutableSettingStateOf(...)`.
 */
inline fun <reified T> mutableSettingStateOf(
    key: String,
    initialValue: T
): SettingState<T> = SettingState(key, initialValue, serializer<T>())

/**
 * 显式指定序列化器的重载。
 *
 * Kotlin/Wasm 上 `serializer<T>()` 无法为枚举解析出序列化器（没有反射），
 * 这类设置必须在这里把 `XxxEnum.serializer()` 传进来。
 */
fun <T> mutableSettingStateOf(
    key: String,
    initialValue: T,
    serializer: KSerializer<T>,
): SettingState<T> = SettingState(key, initialValue, serializer)
