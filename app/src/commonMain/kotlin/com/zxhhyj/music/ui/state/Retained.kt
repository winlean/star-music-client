package com.zxhhyj.music.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/**
 * 保证根组合一定存在 [ViewModelStoreOwner]：
 * - 宿主已提供时（如 Android `ComponentActivity`）直接复用，跨配置变更保留状态；
 * - 宿主未提供时（如无宿主 owner 的 OHOS / Web 入口）创建根级 [ViewModelStore]，随根组合释放时统一 `clear()`。
 */
@Composable
internal fun ProvideRootViewModelStoreOwner(content: @Composable () -> Unit) {
    if (LocalViewModelStoreOwner.current != null) {
        content()
        return
    }
    val owner = remember {
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) {
        onDispose { owner.viewModelStore.clear() }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

/**
 * 统一使用 [ViewModel] 保留对象：三端都挂载在当前 [LocalViewModelStoreOwner] 上；
 * Android 可跨配置变更保留，[onDisposed] 仅在对应 `ViewModelStore` 清理时触发。
 * 仅在独立预览或无 [LocalViewModelStoreOwner] 的测试环境退化为组合内 `remember`。
 */
@Composable
fun <T : Any> rememberRetained(
    key: String,
    factory: () -> T,
    onDisposed: (T) -> Unit = {},
): T {
    val owner = LocalViewModelStoreOwner.current
    if (owner == null) {
        val value = remember(key) { factory() }
        DisposableEffect(value) {
            onDispose { onDisposed(value) }
        }
        return value
    }
    val holder: RetainedComponentViewModel = viewModel(
        viewModelStoreOwner = owner,
        key = key,
        factory = viewModelFactory {
            @Suppress("UNCHECKED_CAST")
            initializer { RetainedComponentViewModel(factory(), onDisposed as (Any) -> Unit) }
        },
    )
    @Suppress("UNCHECKED_CAST")
    return holder.value as T
}

/** 仅负责在 ViewModel 真正清理时释放保留对象。 / Releases the retained object only when the ViewModel is truly cleared. */
internal class RetainedComponentViewModel(
    val value: Any,
    private val onDisposed: (Any) -> Unit,
) : ViewModel() {
    override fun onCleared() {
        onDisposed(value)
    }
}
