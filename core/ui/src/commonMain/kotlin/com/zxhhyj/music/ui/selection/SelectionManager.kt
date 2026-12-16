package com.zxhhyj.music.ui.selection

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.zxhhyj.music.ui.presentation.SelectionGateway

/** 列表内稳定选择键；不依赖列表下标。/ Stable selection key independent of list indices. */
/**
 * 全局选择管理器：同一时间只有一个列表处于选择模式。
 * Global selection manager: at most one list is in selection mode at a time.
 *
 * 选择状态属于当前列表；切换页面时由根宿主清理，旋转时保留。
 * Selection belongs to the active list; the root host clears it on page changes and keeps it across rotation.
 */
@Stable
class SelectionManager : SelectionGateway {

    var scope: String? by mutableStateOf(null)
        private set

    var selectedKeys: Set<String> by mutableStateOf(emptySet())
        private set

    var anchorIndex: Int by mutableStateOf(-1)
        private set

    override val active: Boolean get() = scope != null

    override val count: Int get() = selectedKeys.size

    override fun isActiveIn(scope: String): Boolean = this.scope == scope

    override fun isSelected(key: String): Boolean = key in selectedKeys

    override fun start(scope: String, key: String, index: Int) {
        this.scope = scope
        selectedKeys = setOf(key)
        anchorIndex = index
    }

    override fun toggle(key: String) {
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }

    override fun selectAll(keys: Collection<String>) {
        selectedKeys = keys.toSet()
    }

    override fun clear() {
        scope = null
        selectedKeys = emptySet()
        anchorIndex = -1
    }
}

val LocalSelectionManager = staticCompositionLocalOf<SelectionManager> {
    error("SelectionManager is not provided; wrap the UI with LocalSelectionManager")
}
