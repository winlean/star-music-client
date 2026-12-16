package com.zxhhyj.music.ui.theme

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.zxhhyj.ui.theme.WindowHeightSizeClass
import com.zxhhyj.ui.theme.WindowSizeClass
import com.zxhhyj.ui.theme.WindowWidthSizeClass
import kotlin.test.Test
import kotlin.test.assertEquals

class WindowSizeClassTest {

    @Test
    fun widthBreakpointsMatchMaterial3() {
        assertEquals(
            WindowWidthSizeClass.Compact,
            WindowSizeClass.calculateFromSize(DpSize(599.dp, 800.dp)).widthSizeClass,
        )
        assertEquals(
            WindowWidthSizeClass.Medium,
            WindowSizeClass.calculateFromSize(DpSize(600.dp, 800.dp)).widthSizeClass,
        )
        assertEquals(
            WindowWidthSizeClass.Medium,
            WindowSizeClass.calculateFromSize(DpSize(839.dp, 800.dp)).widthSizeClass,
        )
        assertEquals(
            WindowWidthSizeClass.Expanded,
            WindowSizeClass.calculateFromSize(DpSize(840.dp, 800.dp)).widthSizeClass,
        )
    }

    @Test
    fun heightBreakpointsMatchMaterial3() {
        assertEquals(
            WindowHeightSizeClass.Compact,
            WindowSizeClass.calculateFromSize(DpSize(800.dp, 479.dp)).heightSizeClass,
        )
        assertEquals(
            WindowHeightSizeClass.Medium,
            WindowSizeClass.calculateFromSize(DpSize(800.dp, 480.dp)).heightSizeClass,
        )
        assertEquals(
            WindowHeightSizeClass.Medium,
            WindowSizeClass.calculateFromSize(DpSize(800.dp, 899.dp)).heightSizeClass,
        )
        assertEquals(
            WindowHeightSizeClass.Expanded,
            WindowSizeClass.calculateFromSize(DpSize(800.dp, 900.dp)).heightSizeClass,
        )
    }
}
