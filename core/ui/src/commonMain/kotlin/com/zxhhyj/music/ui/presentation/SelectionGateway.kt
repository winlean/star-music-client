package com.zxhhyj.music.ui.presentation

/**
 * 页面组件所需的最小选择能力；生产实现由 SelectionManager 提供。
 * Minimal selection capability a page component needs; production is backed by SelectionManager.
 *
 * 抽象成接口后，ViewModel 可以脱离 Compose 与全局宿主单独测试。
 * The interface lets ViewModels be tested without Compose or the global host.
 */
interface SelectionGateway {

    /** 是否有任意列表处于选择模式。 / Whether any list is in selection mode. */
    val active: Boolean

    /** 当前选中的条目数。 / Number of selected entries. */
    val count: Int

    /** 指定作用域是否处于选择模式。 / Whether the given scope is in selection mode. */
    fun isActiveIn(scope: String): Boolean

    /** 指定键是否已选中。 / Whether the given key is selected. */
    fun isSelected(key: String): Boolean

    /** 从指定键开始选择。 / Start selection from the given key. */
    fun start(scope: String, key: String, index: Int)

    /** 切换指定键的选中状态。 / Toggle the given key. */
    fun toggle(key: String)

    /** 全选给定键集合。 / Select every given key. */
    fun selectAll(keys: Collection<String>)

    /** 清空选择并退出选择模式。 / Clear the selection and leave selection mode. */
    fun clear()
}
