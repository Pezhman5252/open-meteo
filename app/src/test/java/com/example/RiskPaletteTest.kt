package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskPaletteTest {

    @Test
    fun darkThemeUsesVividTints() {
        assertEquals(Color(0xFF00FF87), RiskPalette.tint(RiskLevel.SAFE, isDark = true))
        assertEquals(Color(0xFFFFD54F), RiskPalette.tint(RiskLevel.CAUTION, isDark = true))
        assertEquals(Color(0xFFFF5252), RiskPalette.tint(RiskLevel.DANGER, isDark = true))
    }

    @Test
    fun lightThemeUsesDeepAccessibleTints() {
        assertEquals(Color(0xFF166534), RiskPalette.tint(RiskLevel.SAFE, isDark = false))
        assertEquals(Color(0xFF92400E), RiskPalette.tint(RiskLevel.CAUTION, isDark = false))
        assertEquals(Color(0xFFB91C1C), RiskPalette.tint(RiskLevel.DANGER, isDark = false))
    }

    @Test
    fun eachLevelHasADistinctTintInBothThemes() {
        for (isDark in listOf(true, false)) {
            val safe = RiskPalette.tint(RiskLevel.SAFE, isDark)
            val caution = RiskPalette.tint(RiskLevel.CAUTION, isDark)
            val danger = RiskPalette.tint(RiskLevel.DANGER, isDark)
            assertNotEquals(safe, caution)
            assertNotEquals(caution, danger)
            assertNotEquals(safe, danger)
        }
    }

    @Test
    fun darkAndLightTintsAreDifferentForEveryLevel() {
        for (level in RiskLevel.entries) {
            assertNotEquals(
                RiskPalette.tint(level, isDark = true),
                RiskPalette.tint(level, isDark = false)
            )
        }
    }

    @Test
    fun unknownLevelResolvesToNeutralSlateAndNeverGreen() {
        assertEquals(Color(0xFF94A3B8), RiskPalette.tint(null, isDark = true))
        assertEquals(Color(0xFF475569), RiskPalette.tint(null, isDark = false))
        assertNotEquals(
            RiskPalette.tint(RiskLevel.SAFE, isDark = true),
            RiskPalette.tint(null, isDark = true)
        )
        assertNotEquals(
            RiskPalette.tint(RiskLevel.SAFE, isDark = false),
            RiskPalette.tint(null, isDark = false)
        )
    }

    @Test
    fun toneDerivesContainerBorderAndTrackFromTint() {
        for (isDark in listOf(true, false)) {
            for (level in listOf(RiskLevel.SAFE, RiskLevel.CAUTION, RiskLevel.DANGER, null)) {
                val tone = RiskPalette.tone(level, isDark)
                val tint = RiskPalette.tint(level, isDark)
                assertEquals(tint, tone.tint)
                assertEquals(tint.copy(alpha = tone.container.alpha), tone.container)
                assertEquals(tint.copy(alpha = tone.border.alpha), tone.border)
                assertEquals(tint.copy(alpha = tone.track.alpha), tone.track)
                assertNotEquals(tone.tint, tone.container)
                assertNotEquals(tone.tint, tone.border)
            }
        }
    }

    @Test
    fun lightThemeContainerIsLighterAlphaThanBorder() {
        val tone = RiskPalette.tone(RiskLevel.DANGER, isDark = false)
        assertTrue(tone.container.alpha < tone.border.alpha)
        assertTrue(tone.tint.alpha == 1f)
    }

    @Test
    fun darkThemeContainerIsLighterAlphaThanBorder() {
        val tone = RiskPalette.tone(RiskLevel.DANGER, isDark = true)
        assertTrue(tone.container.alpha < tone.border.alpha)
        assertTrue(tone.tint.alpha == 1f)
    }

    @Test
    fun toneRequiresDarkFlagOnlyViaPalette() {
        // Both themes resolve to fully opaque tints and translucent surfaces.
        for (level in listOf(RiskLevel.SAFE, RiskLevel.CAUTION, RiskLevel.DANGER, null)) {
            for (isDark in listOf(true, false)) {
                val tone = RiskPalette.tone(level, isDark)
                assertEquals(1f, tone.tint.alpha)
                assertTrue(tone.container.alpha > 0f && tone.container.alpha < 1f)
                assertTrue(tone.border.alpha > 0f && tone.border.alpha < 1f)
                assertTrue(tone.track.alpha > 0f && tone.track.alpha < 1f)
            }
        }
    }

    @Test
    fun everyTintMeetsWcagAaContrastOnThemeSurfacesAndOwnContainer() {
        val darkSurfaces = listOf(
            Color(0xFF080C14),
            Color(0xFF0C101A),
            Color(0xFF131722)
        )
        val lightSurfaces = listOf(
            Color(0xFFF1F5F9),
            Color(0xFFFFFFFF),
            Color(0xFFE2E8F0)
        )
        val levels = listOf(RiskLevel.SAFE, RiskLevel.CAUTION, RiskLevel.DANGER, null)

        for (level in levels) {
            val darkTint = RiskPalette.tint(level, isDark = true)
            val darkTone = RiskPalette.tone(level, isDark = true)
            for (surface in darkSurfaces) {
                assertTrue(
                    "Dark $level tint contrast on surface",
                    contrastRatio(darkTint, surface) >= 4.5
                )
                assertTrue(
                    "Dark $level tint contrast on own container",
                    contrastRatio(darkTint, compositeOver(darkTone.container, surface)) >= 4.5
                )
            }

            val lightTint = RiskPalette.tint(level, isDark = false)
            val lightTone = RiskPalette.tone(level, isDark = false)
            for (surface in lightSurfaces) {
                assertTrue(
                    "Light $level tint contrast on surface",
                    contrastRatio(lightTint, surface) >= 4.5
                )
                assertTrue(
                    "Light $level tint contrast on own container",
                    contrastRatio(lightTint, compositeOver(lightTone.container, surface)) >= 4.5
                )
            }
        }
    }

    @Test
    fun surfaceGradientIsDistinctPerLevelAndThemeWithNeutralUnknown() {
        for (isDark in listOf(true, false)) {
            val safe = RiskPalette.surfaceGradient(RiskLevel.SAFE, isDark)
            val caution = RiskPalette.surfaceGradient(RiskLevel.CAUTION, isDark)
            val danger = RiskPalette.surfaceGradient(RiskLevel.DANGER, isDark)
            val neutral = RiskPalette.surfaceGradient(null, isDark)

            for (gradient in listOf(safe, caution, danger, neutral)) {
                assertEquals(2, gradient.size)
                assertTrue(gradient.all { it.alpha == 1f })
            }
            assertNotEquals(safe, caution)
            assertNotEquals(caution, danger)
            assertNotEquals(safe, danger)
            assertNotEquals(safe, neutral)
            assertNotEquals(caution, neutral)
            assertNotEquals(danger, neutral)
        }
        for (level in listOf(RiskLevel.SAFE, RiskLevel.CAUTION, RiskLevel.DANGER, null)) {
            assertNotEquals(
                RiskPalette.surfaceGradient(level, isDark = true),
                RiskPalette.surfaceGradient(level, isDark = false)
            )
        }
    }

    private fun compositeOver(foreground: Color, background: Color): Color {
        val alpha = foreground.alpha
        val inverse = 1f - alpha
        return Color(
            red = foreground.red * alpha + background.red * inverse,
            green = foreground.green * alpha + background.green * inverse,
            blue = foreground.blue * alpha + background.blue * inverse,
            alpha = 1f
        )
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val foregroundLuminance = relativeLuminance(foreground)
        val backgroundLuminance = relativeLuminance(background)
        val lighter = maxOf(foregroundLuminance, backgroundLuminance)
        val darker = minOf(foregroundLuminance, backgroundLuminance)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun channel(component: Float): Double {
            val value = component.toDouble()
            return if (value <= 0.03928) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}
