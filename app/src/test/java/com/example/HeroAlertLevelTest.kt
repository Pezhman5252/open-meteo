package com.example

import com.example.ui.screens.HeroAlertLevel
import com.example.ui.screens.resolveHeroAlertLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class HeroAlertLevelTest {

    private fun level(
        wind: Double = 10.0,
        gusts: Double = 15.0,
        apparent: Double = 5.0,
        temp: Double = 8.0,
        oxygen: Double = 90.0,
        precip: Int? = 10,
        weatherCode: Int = 0
    ) = resolveHeroAlertLevel(
        windSpeed = wind,
        windGusts = gusts,
        apparentTemp = apparent,
        airTemp = temp,
        oxygenPct = oxygen,
        precipitationProbability = precip,
        weatherCode = weatherCode
    )

    @Test
    fun calmConditionsAreSafe() {
        assertEquals(HeroAlertLevel.SAFE, level())
    }

    @Test
    fun moderateConditionsAreCaution() {
        assertEquals(HeroAlertLevel.CAUTION, level(wind = 25.0))
        assertEquals(HeroAlertLevel.CAUTION, level(gusts = 40.0))
        assertEquals(HeroAlertLevel.CAUTION, level(apparent = -5.0))
        assertEquals(HeroAlertLevel.CAUTION, level(oxygen = 70.0))
        assertEquals(HeroAlertLevel.CAUTION, level(precip = 60))
        assertEquals(HeroAlertLevel.CAUTION, level(temp = 30.0))
    }

    @Test
    fun severeConditionsAreDanger() {
        assertEquals(HeroAlertLevel.DANGER, level(wind = 38.0))
        assertEquals(HeroAlertLevel.DANGER, level(gusts = 55.0))
        assertEquals(HeroAlertLevel.DANGER, level(apparent = -15.0))
        assertEquals(HeroAlertLevel.DANGER, level(temp = -20.0))
        assertEquals(HeroAlertLevel.DANGER, level(oxygen = 59.0))
        assertEquals(HeroAlertLevel.DANGER, level(temp = 35.0))
        assertEquals(HeroAlertLevel.DANGER, level(weatherCode = 95))
    }

    @Test
    fun dangerOverridesCautionWhenBothApply() {
        assertEquals(HeroAlertLevel.DANGER, level(wind = 40.0, precip = 80, oxygen = 70.0))
    }

    @Test
    fun unavailablePrecipitationDoesNotTriggerCaution() {
        assertEquals(HeroAlertLevel.SAFE, level(precip = null))
    }
}
