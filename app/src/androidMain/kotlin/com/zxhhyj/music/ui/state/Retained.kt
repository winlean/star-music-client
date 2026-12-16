package com.zxhhyj.music.ui.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

@Composable
actual fun <T : Any> rememberRetained(
    key: String,
    factory: () -> T,
    onDisposed: (T) -> Unit,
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
