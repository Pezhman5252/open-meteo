package com.example

import com.example.ui.risk.RiskLevel
import com.example.ui.screens.HeroAlertLevel
import com.example.ui.screens.evaluateHeroAlert
import com.example.ui.screens.resolveHeroAlertLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroAlertLevelTest {

    private fun level(
        wind: Double = 10.0,
        gusts: Double = 15.0,
        apparent: Double = 5.0,
        temp: Double = 8.0,
        oxygen: Double = 90.0,
        precip: Int? = 10,
        weatherCode: Int = 0,
        altitude: Int = 4000
    ) = resolveHeroAlertLevel(
        windSpeed = wind,
        windGusts = gusts,
        apparentTemp = apparent,
        airTemp = temp,
        oxygenPct = oxygen,
        precipitationProbability = precip,
        weatherCode = weatherCode,
        altitudeM = altitude
    )

    @Test
    fun calmConditionsAreSafe() {
        assertEquals(HeroAlertLevel.SAFE, level())
    }

    // ---------- Altitude-aware wind ----------

    @Test
    fun highAltitudeWindThresholds() {
        // > 3500 m: caution 25 / gust 38, danger 35 / gust 50
        assertEquals(HeroAlertLevel.SAFE, level(wind = 24.9, gusts = 37.9))
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 25.0))
        assertEquals(HeroAlertLevel.CAUTION, level(gusts = 38.0))
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 34.9, gusts = 49.9))
        assertEquals(HeroAlertLevel.DANGER, level(wind = 35.0))
        assertEquals(HeroAlertLevel.DANGER, level(gusts = 50.0))
    }

    @Test
    fun midAltitudeWindThresholds() {
        // 2001..3500 m: caution 30 / gust 45, danger 45 / gust 65
        assertEquals(HeroAlertLevel.SAFE, level(wind = 25.0, gusts = 38.0, altitude = 3000))
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 30.0, altitude = 3000))
        assertEquals(HeroAlertLevel.CAUTION, level(gusts = 45.0, altitude = 3000))
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 44.9, gusts = 64.9, altitude = 3000))
        assertEquals(HeroAlertLevel.DANGER, level(wind = 45.0, altitude = 3000))
        assertEquals(HeroAlertLevel.DANGER, level(gusts = 65.0, altitude = 3000))
    }

    @Test
    fun lowAltitudeWindThresholds() {
        // <= 2000 m: caution 40 / gust 55, danger 60 / gust 80
        assertEquals(HeroAlertLevel.SAFE, level(wind = 25.0, gusts = 38.0, altitude = 1000))
        assertEquals(HeroAlertLevel.SAFE, level(wind = 39.9, gusts = 54.9, altitude = 1000))
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 40.0, altitude = 1000))
        assertEquals(HeroAlertLevel.CAUTION, level(gusts = 55.0, altitude = 1000))
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 59.9, gusts = 79.9, altitude = 1000))
        assertEquals(HeroAlertLevel.DANGER, level(wind = 60.0, altitude = 1000))
        assertEquals(HeroAlertLevel.DANGER, level(gusts = 80.0, altitude = 1000))
    }

    @Test
    fun windAltitudeBandBoundaries() {
        // 3500 m is still the mid band; 3501 m is high.
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 35.0, altitude = 3500))
        assertEquals(HeroAlertLevel.DANGER, level(wind = 35.0, altitude = 3501))
        // 2000 m is still the low band; 2001 m is mid.
        assertEquals(HeroAlertLevel.SAFE, level(wind = 30.0, altitude = 2000))
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 30.0, altitude = 2001))
    }

    // ---------- Temperature ----------

    @Test
    fun moderateConditionsAreCaution() {
        assertEquals(HeroAlertLevel.CAUTION, level(apparent = -8.0))
        assertEquals(HeroAlertLevel.CAUTION, level(temp = -5.0))
        assertEquals(HeroAlertLevel.CAUTION, level(oxygen = 70.0))
        assertEquals(HeroAlertLevel.CAUTION, level(precip = 40))
        assertEquals(HeroAlertLevel.CAUTION, level(temp = 30.0))
        assertEquals(HeroAlertLevel.CAUTION, level(apparent = 33.0))
    }

    @Test
    fun mildConditionsAreNotCaution() {
        assertEquals(HeroAlertLevel.SAFE, level(apparent = -7.9, temp = 8.0))
        assertEquals(HeroAlertLevel.SAFE, level(temp = -4.9))
        assertEquals(HeroAlertLevel.SAFE, level(temp = 29.9, apparent = 20.0))
        assertEquals(HeroAlertLevel.SAFE, level(apparent = 32.9, temp = 20.0))
        assertEquals(HeroAlertLevel.SAFE, level(precip = 39))
    }

    @Test
    fun severeConditionsAreDanger() {
        assertEquals(HeroAlertLevel.DANGER, level(apparent = -18.0))
        assertEquals(HeroAlertLevel.DANGER, level(temp = -20.0))
        assertEquals(HeroAlertLevel.DANGER, level(oxygen = 59.9))
        assertEquals(HeroAlertLevel.DANGER, level(temp = 35.0))
        assertEquals(HeroAlertLevel.DANGER, level(apparent = 40.0))
        assertEquals(HeroAlertLevel.DANGER, level(weatherCode = 95))
        assertEquals(HeroAlertLevel.DANGER, level(precip = 80))
    }

    @Test
    fun dangerOverridesCautionWhenBothApply() {
        assertEquals(HeroAlertLevel.DANGER, level(wind = 40.0, precip = 80, oxygen = 70.0))
    }

    @Test
    fun unavailablePrecipitationDoesNotTriggerCaution() {
        assertEquals(HeroAlertLevel.SAFE, level(precip = null))
    }

    @Test
    fun evaluateHeroAlertExposesPerMetricLevels() {
        val assessment = evaluateHeroAlert(
            windSpeed = 30.0,
            windGusts = 50.0,
            apparentTemp = -10.0,
            airTemp = -6.0,
            oxygenPct = 92.0,
            precipitationProbability = 40,
            weatherCode = 1,
            altitudeM = 4000
        )

        assertEquals(RiskLevel.CAUTION, assessment.wind)
        assertEquals(RiskLevel.DANGER, assessment.gusts)
        assertEquals(RiskLevel.CAUTION, assessment.cold)
        assertEquals(RiskLevel.SAFE, assessment.heat)
        assertEquals(RiskLevel.SAFE, assessment.oxygen)
        assertEquals(RiskLevel.CAUTION, assessment.precipitation)
        assertEquals(RiskLevel.SAFE, assessment.thunder)
        assertEquals(RiskLevel.DANGER, assessment.windLevel)
        assertEquals(RiskLevel.CAUTION, assessment.thermalLevel)
        assertEquals(RiskLevel.DANGER, assessment.riskLevel)
        assertEquals(HeroAlertLevel.DANGER, assessment.level)
        assertTrue(assessment.reasons.any { it.level == RiskLevel.DANGER })
    }

    @Test
    fun evaluateHeroAlertMatchesResolveHelper() {
        val assessment = evaluateHeroAlert(
            windSpeed = 25.0,
            windGusts = 38.0,
            apparentTemp = -8.0,
            airTemp = -5.0,
            oxygenPct = 70.0,
            precipitationProbability = 40,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertEquals(
            assessment.level,
            level(wind = 25.0, gusts = 38.0, apparent = -8.0, temp = -5.0, oxygen = 70.0, precip = 40)
        )
    }
}
