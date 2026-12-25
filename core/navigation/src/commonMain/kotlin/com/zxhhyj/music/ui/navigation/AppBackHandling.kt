package com.zxhhyj.music.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** 可取消句柄，用于释放返回处理或订阅。 / Cancellable handle for a back handler or subscription. */
fun interface AppCancellable {
    fun cancel()
}

/**
 * 一条返回处理的注册。`consumed` 记录「这次返回是否被消费」，保留应用原有的「谁先消费谁赢」语义。
 * One back registration. `consumed` records whether this back press was handled, preserving the app's
 * "first consumer wins" semantics.
 */
private class BackRegistration(
    val priority: Int,
    val sequence: Long,
    private val handler: () -> Boolean,
) {
    var cancelled: Boolean = false
    var consumed: Boolean = false

    /** 清零并触发一次回调，返回本次是否消费。 / Reset, invoke once, and report whether it consumed. */
    fun poll(): Boolean {
        consumed = false
        consumed = handler()
        return consumed
    }
}

/**
 * 组件内部的返回处理栈：后注册的回调先询问（LIFO），适合选择模式、展开页签等嵌套状态。
 * Component-local back stack: later registrations are asked first (LIFO), suited to nested state such as selection
 * mode or expanded tabs.
 *
 * 与 [AppBackDispatcher] 分工：后者是宿主级优先级注册表，前者只属于一个组件，并在组件销毁后永久失效。
 * Division of labor with [AppBackDispatcher]: the latter is the host-level priority registry, while this one belongs
 * to a single component and becomes permanently inert after the component is destroyed.
 */
class AppBackHandler {

    private val registrations = mutableListOf<BackRegistration>()
    private var nextSequence: Long = 0L
    private var active: Boolean = true

    /** 是否还有有效处理者。 / Whether any live handler remains. */
    val isEmpty: Boolean get() = registrations.isEmpty()

    /** 注册回调；返回 true 表示消费。 / Register a callback; true consumes the event. */
    fun register(callback: () -> Boolean): AppCancellable {
        if (!active) return AppCancellable { }
        val registration = BackRegistration(0, nextSequence++, callback)
        registrations += registration
        return AppCancellable {
            registration.cancelled = true
            registrations.remove(registration)
        }
    }

    /** 从最近注册的回调开始询问，直到某个回调消费。 / Ask from the newest callback until one consumes. */
    fun dispatch(): Boolean {
        if (!active) return false
        for (registration in registrations.toList().asReversed()) {
            if (registration.cancelled) continue
            if (registration.poll()) return true
        }
        return false
    }

    /** 释放全部回调并永久停用；组件销毁时调用。 / Release every callback and deactivate permanently; call on component destruction. */
    fun clear() {
        active = false
        registrations.forEach { it.cancelled = true }
        registrations.clear()
    }
}

/**
 * 宿主级返回处理注册表：按优先级从高到低询问，第一个返回 true 的处理者消费事件。
 * Host-level back registry: asks handlers from highest to lowest priority; the first returning true consumes the event.
 *
 * 同一优先级内后注册者先询问。分派期间的注册与取消不会破坏本轮遍历。
 * Within one priority, later registrations run first. Registration and cancellation during dispatch do not break the
 * current traversal.
 */
class AppBackDispatcher {

    private val registrations = mutableListOf<BackRegistration>()
    private var nextSequence: Long = 0L
    private var registrationCount by mutableIntStateOf(0)

    /** 是否还有有效处理者。 / Whether any live handler remains. */
    val isEmpty: Boolean get() = registrations.none { !it.cancelled }

    /** 供 Compose 观察是否有已注册的返回处理者。 / Observable flag for Compose back-handler enablement. */
    val hasHandlers: Boolean get() = registrationCount > 0

    /** 注册一个可能消费返回事件的处理者。 / Register a handler that may consume a back event. */
    fun register(priority: Int, handler: () -> Boolean): AppCancellable {
        val registration = BackRegistration(priority, nextSequence++, handler)
        registrations += registration
        registrationCount = registrations.size
        return AppCancellable {
            if (!registration.cancelled) {
                registration.cancelled = true
                registrations.remove(registration)
                registrationCount = registrations.size
            }
        }
    }

    /** 从最高优先级开始分派，全部未消费时返回 false。 / Dispatch from the highest priority; false when nothing consumed. */
    fun dispatch(): Boolean {
        if (registrations.isEmpty()) return false
        val ordered = registrations.sortedWith(
            compareByDescending<BackRegistration> { it.priority }.thenByDescending { it.sequence }
        )
        for (registration in ordered) {
            if (registration.cancelled) continue
            if (registration.poll()) return true
        }
        return false
    }

    /** 释放全部处理者；重复调用安全。 / Release every handler; repeated calls are safe. */
    fun clear() {
        registrations.forEach { it.cancelled = true }
        registrations.clear()
        registrationCount = 0
    }
}

/** 当前宿主级返回调度器；在无宿主环境（如独立预览/测试）下为 null。 / Current host back dispatcher, or null outside the main shell. */
val LocalAppBackDispatcher = staticCompositionLocalOf<AppBackDispatcher?> { null }

/**
 * 星音乐的分层返回优先级；Sheet 高于 Dialog，Dialog 高于 Panel，Panel 高于 Page。
 * Star Music's layered back priorities: Sheet over Dialog over Panel over Page.
 */
object BackPriority {
    const val Page: Int = 0
    const val Panel: Int = 100
    const val Dialog: Int = 200
    const val Sheet: Int = 300
}
