package com.zxhhyj.music.ui.theme

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.zxhhyj.ui.theme.AppWindowSize
import com.zxhhyj.ui.theme.AppWindowWidthSizeClass
import com.zxhhyj.ui.theme.StarBreakpoints
import com.zxhhyj.ui.theme.StarColorScheme
import com.zxhhyj.ui.theme.StarPalette
import com.zxhhyj.ui.theme.StarShapes
import com.zxhhyj.ui.theme.StarSizes
import com.zxhhyj.ui.theme.contentColorFor
import com.zxhhyj.ui.theme.starDarkColorScheme
import com.zxhhyj.ui.theme.starLightColorScheme
import com.zxhhyj.ui.theme.starTextStyles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** 纯值回归测试，不依赖组合、资源或平台服务。 / Pure value regressions without composition, resources, or platform services. */
class DesignTokensTest {
    @Test
    fun defaultLightPalettePreservesEveryBaseColor() {
        val expected = listOf(
            Color(0xFFE41308),
            Color.Black,
            Color(0xFF7A7A7A),
            Color(0xFFF1F0F5),
            Color.White,
            Color(0xFFDFDFDF),
            Color(0xFF8D8D8D),
        )
        assertEquals(Color(0xFFE41308), StarPalette.brand)
        assertEquals(expected, baseColors(starLightColorScheme()))
    }

    @Test
    fun defaultDarkPalettePreservesEveryBaseColor() {
        val expected = listOf(
            Color(0xFFE41308),
            Color.White,
            Color(0xFF7A7A7A),
            Color(0xFF070707),
            Color(0xFF1C1C1E),
            Color(0xFF383838),
            Color(0xFF8D8D8D),
        )
        assertEquals(expected, baseColors(starDarkColorScheme()))
    }

    @Test
    fun semanticCopiesRecomputeDerivedColors() {
        val original = starLightColorScheme()
        val originalDisabledContainer = original.disabledContainer
        val copied = original.copy(
            primary = Color(0xFF3251A7),
            onSurface = Color.White,
            onSurfaceVariant = Color.White.copy(alpha = 0.5f),
            background = Color(0xFFE7E8E9),
            surface = Color.Black,
            onSurfaceDisabled = Color(0xFF998877),
        )
        assertEquals(copied.onSurface, copied.onBackground)
        assertEquals(copied.background, copied.surfaceContainer)
        assertEquals(Color.White, copied.onSurface)
        assertEquals(Color.White.copy(alpha = 0.5f), copied.onSurfaceVariant)
        assertEquals(Color(0xFF998877), copied.onSurfaceDisabled)
        assertEquals(Color.White.copy(alpha = 0.12f).compositeOver(Color.Black), copied.disabledContainer)
        assertNotEquals(originalDisabledContainer, copied.disabledContainer)
        assertEquals(Color.Black, original.onSurface)
    }

    @Test
    fun primaryCopiesRecomputeContrastAndEveryStateLayer() {
        val original = starLightColorScheme()
        val oldLayers = listOf(original.primaryContainer, original.selectedContainer, original.focusRing)
        for ((primary, foreground) in listOf(Color.Black to Color.White, Color.White to Color.Black)) {
            val copied = original.copy(primary = primary)
            assertEquals(primary, copied.primary)
            assertEquals(foreground, copied.onPrimary)
            assertEquals(primary.copy(alpha = 0.08f), copied.primaryContainer)
            assertEquals(primary.copy(alpha = 0.12f), copied.selectedContainer)
            assertEquals(primary.copy(alpha = 0.55f), copied.focusRing)
            assertNotEquals(oldLayers, listOf(copied.primaryContainer, copied.selectedContainer, copied.focusRing))
        }
        assertEquals(Color(0xFFE41308), original.primary)
        assertEquals(Color.White, original.onPrimary)
    }

    @Test
    fun onPrimaryHasReadableContrastForDefaultSchemes() {
        val schemes = listOf(
            starLightColorScheme(primary = Color.Black),
            starLightColorScheme(primary = Color.White),
            starLightColorScheme(),
            starDarkColorScheme(),
        )
        for (scheme in schemes) {
            val foreground = scheme.onPrimary
            val actualContrast = contrastRatio(foreground, scheme.primary)
            val bestContrast = maxOf(
                contrastRatio(Color.White, scheme.primary),
                contrastRatio(Color.Black, scheme.primary),
            )
            assertTrue(foreground == Color.White || foreground == Color.Black)
            assertTrue(actualContrast >= 4.5f, "Unreadable onPrimary for ${scheme.primary}: $actualContrast")
            assertTrue(actualContrast >= bestContrast - 0.0001f, "onPrimary must choose the higher-contrast foreground")
        }
    }

    @Test
    fun backgroundControlsDarknessAndSemanticErrorColor() {
        for (dark in listOf(false, true)) {
            val scheme = if (dark) starDarkColorScheme() else starLightColorScheme()
            assertEquals(dark, scheme.isDark)
            assertEquals(scheme.onSurface, scheme.onBackground)
            assertEquals(scheme.onBackground, scheme.contentColorFor(scheme.background))
            assertEquals(scheme.onError, scheme.contentColorFor(scheme.error))
        }
        assertEquals(Color(0xFFB3261E), starLightColorScheme().error)
        val darkOverride = starLightColorScheme().copy(background = Color.Black)
        assertTrue(darkOverride.isDark)
        assertEquals(Color(0xFFFFB4AB), darkOverride.error)
    }

    @Test
    fun typographyRolesRetainTheSuppliedFontAndExistingTitleMetrics() {
        val family = FontFamily.Monospace
        val styles = starTextStyles(fontFamily = family)
        val roles = listOf(
            styles.body, styles.caption, styles.paragraph,
            styles.bodyMedium, styles.bodySmall, styles.micro,
            styles.label, styles.labelStrong, styles.navigationTitle,
            styles.sectionTitle, styles.detailTitle, styles.emptyTitle,
            styles.emptyTitleStrong, styles.pageTitleCompact, styles.pageTitle,
            styles.brand, styles.navigationRailLabel,
        )
        roles.forEach { assertEquals(family, it.fontFamily) }
        assertEquals(16.sp, styles.body.fontSize)
        assertEquals(13.sp, styles.caption.fontSize)
        assertEquals(13.sp, styles.paragraph.fontSize)
        assertEquals(1.5f.em, styles.paragraph.lineHeight)
        assertEquals(18.sp, styles.navigationTitle.fontSize)
        assertEquals(FontWeight.Normal, styles.navigationTitle.fontWeight)
        assertEquals(26.sp, styles.pageTitleCompact.fontSize)
        assertEquals(FontWeight.Normal, styles.pageTitleCompact.fontWeight)
        assertEquals(34.sp, styles.pageTitle.fontSize)
        assertEquals(FontWeight.Bold, styles.pageTitle.fontWeight)
    }

    @Test
    fun componentShapesDeriveFromOneCornerRadius() {
        val shapes = StarShapes()
        assertEquals(52.dp, StarSizes.inputHeight)
        assertEquals(8.dp, shapes.cornerRadius)
        assertEquals(RoundedRectangle(8.dp), shapes.card)
        assertEquals(RoundedRectangle(16.dp), shapes.input)
        assertEquals(RoundedRectangle(14.dp), shapes.segmentTrack)
        assertEquals(RoundedRectangle(10.dp), shapes.segment)
        assertEquals(RoundedRectangle(12.dp), shapes.iconBadge)
        assertEquals(RoundedRectangle(11.dp), shapes.navigationItem)
        assertEquals(RoundedRectangle(14.dp), shapes.navigationRailItem)
        assertEquals(RoundedRectangle(13.dp), shapes.brand)

        val customized = shapes.copy(cornerRadius = 42.dp)
        assertEquals(RoundedRectangle(42.dp), customized.card)
        assertEquals(shapes.input, customized.input)
        assertEquals(shapes.segmentTrack, customized.segmentTrack)
        assertEquals(shapes.segment, customized.segment)
    }

    @Test
    fun pillHasCircularEndsForDifferentBounds() {
        for (size in listOf(Size(200f, 12f), Size(12f, 200f), Size(40f, 40f))) {
            val expectedRadius = size.minDimension / 2f
            val outline = StarShapes().pill.createOutline(size, LayoutDirection.Ltr, Density(2f)) as Outline.Rounded
            val corners = listOf(
                outline.roundRect.topLeftCornerRadius,
                outline.roundRect.topRightCornerRadius,
                outline.roundRect.bottomLeftCornerRadius,
                outline.roundRect.bottomRightCornerRadius,
            )
            for (corner in corners) {
                assertEquals(expectedRadius, corner.x, 0.001f)
                assertEquals(expectedRadius, corner.y, 0.001f)
            }
        }
    }

    @Test
    fun windowWidthBoundariesRemainAt600And960Dp() {
        assertEquals(600.dp, StarBreakpoints.medium)
        assertEquals(960.dp, StarBreakpoints.expanded)
        val cases = listOf(
            599 to AppWindowWidthSizeClass.Compact,
            600 to AppWindowWidthSizeClass.Medium,
            959 to AppWindowWidthSizeClass.Medium,
            960 to AppWindowWidthSizeClass.Expanded,
        )
        for ((width, expected) in cases) {
            val window = AppWindowSize(width = width.dp)
            assertEquals(expected, window.widthSizeClass, "Window width: $width dp")
            assertEquals(expected == AppWindowWidthSizeClass.Compact, window.isCompact)
            assertEquals(expected == AppWindowWidthSizeClass.Expanded, window.isExpanded)
        }
    }

    private fun baseColors(scheme: StarColorScheme): List<Color> = listOf(
        scheme.primary, scheme.onSurface, scheme.onSurfaceVariant, scheme.background,
        scheme.surface, scheme.outline, scheme.onSurfaceDisabled,
    )

    private fun contrastRatio(first: Color, second: Color): Float {
        val firstLuminance = first.luminance()
        val secondLuminance = second.luminance()
        return (maxOf(firstLuminance, secondLuminance) + 0.05f) /
            (minOf(firstLuminance, secondLuminance) + 0.05f)
    }
}
