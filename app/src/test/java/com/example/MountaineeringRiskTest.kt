package com.example

import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MountaineeringRiskTest {

    // ---------- Daylight monitoring ----------

    @Test
    fun daylightStatusMatchesExistingThresholds() {
        // Missing astronomical calculation is the error state (danger).
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.daylight(isAvailable = false)
        )
        // Polar day is favorable; polar night is dangerous.
        assertEquals(
            RiskLevel.SAFE,
            RiskPolicy.daylight(isAvailable = true, isPolarDay = true)
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.daylight(isAvailable = true, isPolarNight = true)
        )
        // Daylight: less than 3 hours remaining is caution; 3+ hours is safe.
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.daylight(
                isAvailable = true,
                isCurrentlyDaylight = true,
                remainingDaylightHours = 2.99
            )
        )
        assertEquals(
            RiskLevel.SAFE,
            RiskPolicy.daylight(
                isAvailable = true,
                isCurrentlyDaylight = true,
                remainingDaylightHours = 3.0
            )
        )
        assertEquals(
            RiskLevel.SAFE,
            RiskPolicy.daylight(
                isAvailable = true,
                isCurrentlyDaylight = true,
                remainingDaylightHours = 12.0
            )
        )
        // Waiting in darkness before sunrise is caution.
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.daylight(isAvailable = true, isCurrentlyDaylight = false)
        )
    }

    // ---------- Alpine golden climbing window ----------

    @Test
    fun alpineWindowStatusMatchesExistingThresholds() {
        // Missing/polar calculation is the error state (danger).
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.alpineWindow(isAvailable = false)
        )
        // Inside the window: safe weather is favorable, hazardous weather is danger.
        assertEquals(
            RiskLevel.SAFE,
            RiskPolicy.alpineWindow(isAvailable = true, isInside = true)
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.alpineWindow(
                isAvailable = true,
                isInside = true,
                hasWeatherHazard = true
            )
        )
        // Outside the window: within 12 hours of start is caution, otherwise danger.
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.alpineWindow(
                isAvailable = true,
                isInside = false,
                hoursUntilStart = 11.99
            )
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.alpineWindow(
                isAvailable = true,
                isInside = false,
                hoursUntilStart = 12.0
            )
        )
        // Outside the window the pre-window caution state is independent of
        // current weather hazard; hazard only matters inside an active window.
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.alpineWindow(
                isAvailable = true,
                isInside = false,
                hasWeatherHazard = true,
                hoursUntilStart = 1.0
            )
        )
    }

    // ---------- Moonlight navigation ----------

    @Test
    fun moonlightStatusMatchesExistingThresholds() {
        // Invalid / non-finite calculations are danger.
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.moonlight(
                effectiveIlluminationPercent = 80.0,
                isMoonInSky = true,
                isCurrentlyDaylight = false,
                isValid = false
            )
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.moonlight(
                effectiveIlluminationPercent = Double.NaN,
                isMoonInSky = true,
                isCurrentlyDaylight = false
            )
        )
        // Daytime has no nighttime navigation risk (neutral).
        assertNull(
            RiskPolicy.moonlight(
                effectiveIlluminationPercent = 0.0,
                isMoonInSky = false,
                isCurrentlyDaylight = true
            )
        )
        assertNull(
            RiskPolicy.moonlight(
                effectiveIlluminationPercent = 90.0,
                isMoonInSky = true,
                isCurrentlyDaylight = true
            )
        )
        // Night: below the horizon is danger regardless of illumination.
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.moonlight(
                effectiveIlluminationPercent = 95.0,
                isMoonInSky = false,
                isCurrentlyDaylight = false
            )
        )
        // Night in sky: 45%+ favorable, 15..44.9% needs a headlamp (caution), below 15% danger.
        assertEquals(
            RiskLevel.SAFE,
            RiskPolicy.moonlight(45.0, isMoonInSky = true, isCurrentlyDaylight = false)
        )
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.moonlight(44.99, isMoonInSky = true, isCurrentlyDaylight = false)
        )
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.moonlight(15.0, isMoonInSky = true, isCurrentlyDaylight = false)
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.moonlight(14.99, isMoonInSky = true, isCurrentlyDaylight = false)
        )
    }
}
