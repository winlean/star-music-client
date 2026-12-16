package com.zxhhyj.music.ui.selection

import com.zxhhyj.music.di.coreModule
import com.zxhhyj.music.ui.presentation.SelectionGateway
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 全局选择管理器的单选、全选、作用域与清理。 / Global selection manager: start, toggle, select-all, scope, and clear. */
class SelectionManagerTest {

    @Test
    fun selectionGatewayResolvesToTheSharedManager() {
        val application = koinApplication { modules(coreModule) }
        try {
            val gateway = application.koin.get<SelectionGateway>()
            val manager = application.koin.get<SelectionManager>()

            assertSame(manager, gateway)
            gateway.start("media", "song:1", index = 3)
            assertEquals(setOf("song:1"), manager.selectedKeys)
        } finally {
            application.close()
        }
    }

    @Test
    fun startEntersScopeWithOneSelectedKey() {
        val manager = SelectionManager()

        manager.start("media", "song:1", index = 3)

        assertTrue(manager.active)
        assertTrue(manager.isActiveIn("media"))
        assertFalse(manager.isActiveIn("album"))
        assertEquals(setOf("song:1"), manager.selectedKeys)
        assertEquals(1, manager.count)
        assertEquals(3, manager.anchorIndex)
    }

    @Test
    fun toggleAddsAndRemoves() {
        val manager = SelectionManager()
        manager.start("media", "a", 0)

        manager.toggle("b")
        assertEquals(setOf("a", "b"), manager.selectedKeys)

        manager.toggle("a")
        assertEquals(setOf("b"), manager.selectedKeys)
        assertEquals(1, manager.count)
    }

    @Test
    fun selectAllReplacesSelectionAndClearResetsEverything() {
        val manager = SelectionManager()
        manager.start("media", "old", 5)

        manager.selectAll(listOf("a", "b", "c"))
        assertEquals(setOf("a", "b", "c"), manager.selectedKeys)

        manager.clear()
        assertFalse(manager.active)
        assertEquals(emptySet(), manager.selectedKeys)
        assertEquals(-1, manager.anchorIndex)
    }
}
