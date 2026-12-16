package com.zxhhyj.music.ui.navigation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 局部模态窗口不能让快捷键穿透至底层页面。 / Local modals must not allow shortcuts to navigate the page underneath. */
class PageNavigationBlockerTest {
    @Test
    fun blocksUntilEveryModalHasClosed() {
        val blocker = PageNavigationBlocker()
        assertFalse(blocker.blocked)
        val first = blocker.acquire()
        val second = blocker.acquire()
        assertTrue(blocker.blocked)
        first()
        assertTrue(blocker.blocked)
        second()
        assertFalse(blocker.blocked)
    }

    @Test
    fun releasingTheSameModalTwiceIsSafe() {
        val blocker = PageNavigationBlocker()
        val release = blocker.acquire()
        release()
        release()
        assertFalse(blocker.blocked)
        val next = blocker.acquire()
        assertTrue(blocker.blocked)
        next()
        assertFalse(blocker.blocked)
    }

    @Test
    fun independentHostsDoNotBlockEachOther() {
        val first = PageNavigationBlocker()
        val second = PageNavigationBlocker()
        val release = first.acquire()
        assertTrue(first.blocked)
        assertFalse(second.blocked)
        release()
    }
}
