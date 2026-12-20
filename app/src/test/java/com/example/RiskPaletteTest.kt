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
        assertEquals(Color(0xFF15803D), RiskPalette.tint(RiskLevel.SAFE, isDark = false))
        assertEquals(Color(0xFFB45309), RiskPalette.tint(RiskLevel.CAUTION, isDark = false))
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
        assertEquals(Color(0xFF64748B), RiskPalette.tint(null, isDark = false))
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
}
