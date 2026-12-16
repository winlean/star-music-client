package com.zxhhyj.music.ui.theme

import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zxhhyj.ui.theme.LocalContentAlpha
import com.zxhhyj.ui.theme.LocalContentColor
import com.zxhhyj.ui.theme.LocalTextStyle
import com.zxhhyj.ui.theme.StarColorScheme
import com.zxhhyj.ui.theme.StarShapes
import com.zxhhyj.ui.theme.StarTextStyles
import com.zxhhyj.ui.theme.StarTheme
import com.zxhhyj.ui.theme.starDarkColorScheme
import com.zxhhyj.ui.theme.starLightColorScheme
import com.zxhhyj.ui.theme.starTextStyles
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 只运行 Compose runtime 的有界主题回归，不创建窗口或访问平台服务。 / Bounded theme regressions using only Compose runtime, without windows or platform services. */
@kotlin.test.Ignore("Needs an Android runtime: the Compose runtime calls android.os.Trace, which the host test JVM does not mock.")
class StarThemeCompositionTest {
    @Test
    fun nestedColorOverrideInheritsTypographyAndShapesWithoutLeakingColors() {
        val outerColors = starDarkColorScheme(primary = Color(0xFF164E82))
        val innerColors = starLightColorScheme(primary = Color(0xFF9B2815))
        val typography = starTextStyles(fontFamily = FontFamily.Monospace)
        val shapes = StarShapes(cornerRadius = 42.dp)
        val observations = mutableMapOf<String, ThemeSnapshot>()

        runThemeComposition(
            content = {
                StarTheme(colorScheme = outerColors, typography = typography, shapes = shapes) {
                    RecordTheme { observations["before"] = it }
                    StarTheme(colorScheme = innerColors) {
                        RecordTheme { observations["inner"] = it }
                    }
                    RecordTheme { observations["after"] = it }
                }
            },
        ) {
            val before = assertNotNull(observations["before"])
            val inner = assertNotNull(observations["inner"])
            val after = assertNotNull(observations["after"])

            assertThemeMatches(before, outerColors, typography, shapes)
            assertThemeMatches(inner, innerColors, typography, shapes)
            assertThemeMatches(after, outerColors, typography, shapes)
            assertNotEquals(before.colors.primary, inner.colors.primary)
            assertNotEquals(before.contentColor, inner.contentColor)
            assertEquals(FontFamily.Monospace, inner.typography.body.fontFamily)
            assertEquals(FontFamily.Monospace, inner.typography.caption.fontFamily)
            assertEquals(FontFamily.Monospace, inner.typography.paragraph.fontFamily)
            assertEquals(42.dp, inner.shapes.cornerRadius)
            assertEquals(before.colors, after.colors)
            assertEquals(before.contentColor, after.contentColor)
            assertEquals(before.indication, after.indication)
            assertNotEquals(before.indication, inner.indication)
        }
    }

    @Test
    fun stateColorUpdatesRefreshDerivedRolesAndSelectionColors() {
        val initialColors = starLightColorScheme(primary = Color.Black)
        val updatedColors = initialColors.copy(
            primary = Color.White,
            onSurface = Color.White,
            background = Color.Black,
            surface = Color.Black,
        )
        val scheme = mutableStateOf(initialColors)
        val typography = starTextStyles(fontFamily = FontFamily.Serif)
        val shapes = StarShapes(cornerRadius = 42.dp)
        val observations = mutableListOf<ThemeSnapshot>()

        runThemeComposition(
            content = {
                StarTheme(colorScheme = scheme.value, typography = typography, shapes = shapes) {
                    RecordTheme { observations += it }
                }
            },
        ) { recomposer ->
            val before = assertNotNull(observations.lastOrNull())
            assertThemeMatches(before, initialColors, typography, shapes)
            assertEquals(Color.White, before.colors.onPrimary)
            assertEquals(Color.Black.copy(alpha = 0.12f).compositeOver(Color.White), before.colors.disabledContainer)
            val observationCount = observations.size

            scheme.value = updatedColors
            Snapshot.sendApplyNotifications()
            recomposer.awaitIdle()

            assertTrue(observations.size > observationCount, "The state update must recompose the theme reader")
            val after = observations.last()
            assertThemeMatches(after, updatedColors, typography, shapes)
            assertEquals(Color.Black, after.colors.onPrimary)
            assertEquals(Color.White.copy(alpha = 0.12f).compositeOver(Color.Black), after.colors.disabledContainer)
            assertNotEquals(before.colors.onPrimary, after.colors.onPrimary)
            assertNotEquals(before.colors.disabledContainer, after.colors.disabledContainer)
            assertEquals(Color.Black, before.selectionColors.handleColor)
            assertEquals(Color.White, after.selectionColors.handleColor)
        }
    }

    private fun assertThemeMatches(
        actual: ThemeSnapshot,
        colors: StarColorScheme,
        typography: StarTextStyles,
        shapes: StarShapes,
    ) {
        assertEquals(colors, actual.colors)
        assertEquals(typography, actual.typography)
        assertEquals(shapes, actual.shapes)
        assertEquals(listOf(16.dp, 52.dp, 1280.dp, 0.dp), actual.layoutDefaults)
        assertEquals(colors.onSurface, actual.contentColor)
        assertEquals(1f, actual.contentAlpha)
        assertEquals(typography.body, actual.contentStyle)
        assertEquals(colors.primary, actual.selectionColors.handleColor)
        assertEquals(colors.primary.copy(alpha = 0.4f), actual.selectionColors.backgroundColor)
        assertTrue(actual.indication is IndicationNodeFactory)
    }

    @Composable
    private fun RecordTheme(onRecorded: (ThemeSnapshot) -> Unit) {
        val snapshot = ThemeSnapshot(
            colors = StarTheme.colors,
            typography = StarTheme.typography,
            shapes = StarTheme.shapes,
            layoutDefaults = listOf(
                StarTheme.spacing.lg,
                StarTheme.sizes.inputHeight,
                StarTheme.layout.contentMaxWidth,
                StarTheme.elevation.none,
            ),
            contentColor = LocalContentColor.current,
            contentAlpha = LocalContentAlpha.current,
            contentStyle = LocalTextStyle.current,
            selectionColors = LocalTextSelectionColors.current,
            indication = LocalIndication.current,
        )
        SideEffect { onRecorded(snapshot) }
    }

    private data class ThemeSnapshot(
        val colors: StarColorScheme,
        val typography: StarTextStyles,
        val shapes: StarShapes,
        val layoutDefaults: List<Dp>,
        val contentColor: Color,
        val contentAlpha: Float,
        val contentStyle: TextStyle,
        val selectionColors: TextSelectionColors,
        val indication: Indication,
    )

    /** 提供协作式虚拟帧并限制等待时间，且始终释放组合与重组器。 / Supplies cooperative virtual frames with bounded waits and always disposes the composition and recomposer. */
    private fun runThemeComposition(
        content: @Composable () -> Unit,
        assertions: suspend (Recomposer) -> Unit,
    ) = runBlocking(TestFrameClock()) {
        withTimeout(5_000L) {
            val recomposer = Recomposer(coroutineContext)
            val composition = Composition(NoUiApplier(), recomposer)
            val runner = launch(start = CoroutineStart.UNDISPATCHED) {
                recomposer.runRecomposeAndApplyChanges()
            }
            try {
                composition.setContent(content)
                Snapshot.sendApplyNotifications()
                recomposer.awaitIdle()
                assertions(recomposer)
            } finally {
                composition.dispose()
                recomposer.cancel()
                runner.cancelAndJoin()
            }
        }
    }

    private class TestFrameClock : MonotonicFrameClock {
        private var timeNanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            yield()
            timeNanos += 16_000_000L
            return onFrame(timeNanos)
        }
    }

    private class NoUiApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = error("Theme tests must not emit UI nodes")
        override fun insertBottomUp(index: Int, instance: Unit) = error("Theme tests must not emit UI nodes")
        override fun move(from: Int, to: Int, count: Int) = error("Theme tests must not move UI nodes")
        override fun remove(index: Int, count: Int) = error("Theme tests must not remove UI nodes")
        override fun onClear() = Unit
    }
}
