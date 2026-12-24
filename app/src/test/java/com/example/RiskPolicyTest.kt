package com.example

import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskPolicyTest {

    // ---------- Wind ----------

    @Test
    fun lowAltitudeWindThresholds() {
        // <= 2000 m: caution 40 / gust 55, danger 60 / gust 80
        assertEquals(RiskLevel.SAFE, RiskPolicy.wind(39.9, 54.9, 1500))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(40.0, 0.0, 1500))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(0.0, 55.0, 1500))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(59.9, 79.9, 1500))
        assertEquals(RiskLevel.DANGER, RiskPolicy.wind(60.0, 0.0, 1500))
        assertEquals(RiskLevel.DANGER, RiskPolicy.wind(0.0, 80.0, 1500))
    }

    @Test
    fun midAltitudeWindThresholds() {
        // 2001..3500 m: caution 30 / gust 45, danger 45 / gust 65
        assertEquals(RiskLevel.SAFE, RiskPolicy.wind(29.9, 44.9, 3000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(30.0, 0.0, 3000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(0.0, 45.0, 3000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(44.9, 64.9, 3000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.wind(45.0, 0.0, 3000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.wind(0.0, 65.0, 3000))
    }

    @Test
    fun highAltitudeWindThresholds() {
        // > 3500 m: caution 25 / gust 38, danger 35 / gust 50
        assertEquals(RiskLevel.SAFE, RiskPolicy.wind(24.9, 37.9, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(25.0, 0.0, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(0.0, 38.0, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(34.9, 49.9, 4000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.wind(35.0, 0.0, 4000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.wind(0.0, 50.0, 4000))
    }

    @Test
    fun windAltitudeBandBoundaries() {
        // 3500 m is still the mid band; 3501 m is high.
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(30.0, 0.0, 3500))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(30.0, 0.0, 3501))
        assertEquals(RiskLevel.DANGER, RiskPolicy.wind(35.0, 0.0, 3501))
        // 2000 m is still the low band; 2001 m is mid.
        assertEquals(RiskLevel.SAFE, RiskPolicy.wind(30.0, 0.0, 2000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.wind(30.0, 0.0, 2001))
    }

    @Test
    fun windSpeedAndGustComponentsMatchCombinedWind() {
        for (altitude in listOf(1000, 3000, 4000)) {
            assertEquals(
                RiskPolicy.wind(30.0, 0.0, altitude),
                RiskPolicy.windSpeed(30.0, altitude)
            )
            assertEquals(
                RiskPolicy.wind(0.0, 50.0, altitude),
                RiskPolicy.windGust(50.0, altitude)
            )
            assertEquals(
                RiskPolicy.wind(30.0, 50.0, altitude),
                maxBySeverity(
                    RiskPolicy.windSpeed(30.0, altitude),
                    RiskPolicy.windGust(50.0, altitude)
                )
            )
        }
    }

    private fun maxBySeverity(a: RiskLevel, b: RiskLevel): RiskLevel =
        if (a.severity >= b.severity) a else b

    // ---------- Temperature ----------

    @Test
    fun coldAndHeatComponentsMatchCombinedTemperature() {
        assertEquals(RiskLevel.CAUTION, RiskPolicy.coldAir(-5.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.coldAir(-20.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.coldApparent(-8.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.coldApparent(-18.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.heatAir(30.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.heatAir(35.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.heatApparent(33.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.heatApparent(40.0))

        assertEquals(
            RiskPolicy.temperature(35.0, 40.0),
            maxBySeverity(RiskPolicy.cold(35.0, 40.0), RiskPolicy.heat(35.0, 40.0))
        )
        assertEquals(
            RiskPolicy.temperature(-20.0, -18.0),
            maxBySeverity(RiskPolicy.cold(-20.0, -18.0), RiskPolicy.heat(-20.0, -18.0))
        )
    }

    @Test
    fun coldTemperatureThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.temperature(-4.9, -7.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.temperature(-5.0, 0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.temperature(0.0, -8.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.temperature(-19.9, -17.9))
        assertEquals(RiskLevel.DANGER, RiskPolicy.temperature(-20.0, 0.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.temperature(0.0, -18.0))
    }

    @Test
    fun heatTemperatureThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.temperature(29.9, 32.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.temperature(30.0, 20.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.temperature(20.0, 33.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.temperature(34.9, 39.9))
        assertEquals(RiskLevel.DANGER, RiskPolicy.temperature(35.0, 20.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.temperature(20.0, 40.0))
    }

    // ---------- Oxygen ----------

    @Test
    fun oxygenThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.oxygen(75.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.oxygen(74.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.oxygen(60.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.oxygen(59.9))
    }

    // ---------- Precipitation ----------

    @Test
    fun hourlyPrecipitationThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.precipitation(39, 0.99))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitation(40, 0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitation(0, 1.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitation(79, 4.99))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitation(80, 0.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitation(0, 5.0))
    }

    @Test
    fun dailyPrecipitationThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.precipitation(39, 4.99, period = RiskPolicy.Period.DAILY))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitation(0, 5.0, period = RiskPolicy.Period.DAILY))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitation(0, 14.99, period = RiskPolicy.Period.DAILY))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitation(0, 15.0, period = RiskPolicy.Period.DAILY))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitation(80, 0.0, period = RiskPolicy.Period.DAILY))
    }

    @Test
    fun freezingRainAndSaturationAreDanger() {
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitation(0, 0.1, isFreezingRain = true))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitation(0, 2.1, humidityPct = 96.0))
        // Exactly 2.0 mm is not saturated-danger; the amount itself is hourly caution.
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitation(0, 2.0, humidityPct = 96.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.precipitation(null, 0.0))
    }

    // ---------- Snowfall ----------

    @Test
    fun snowfallThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.snowfall(0.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.snowfall(1.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.snowfall(2.9))
        assertEquals(RiskLevel.DANGER, RiskPolicy.snowfall(3.0))

        assertEquals(RiskLevel.SAFE, RiskPolicy.snowfall(4.9, RiskPolicy.Period.DAILY))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.snowfall(5.0, RiskPolicy.Period.DAILY))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.snowfall(24.9, RiskPolicy.Period.DAILY))
        assertEquals(RiskLevel.DANGER, RiskPolicy.snowfall(25.0, RiskPolicy.Period.DAILY))
    }

    // ---------- UV ----------

    @Test
    fun uvThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.uv(0.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.uv(2.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.uv(3.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.uv(7.9))
        assertEquals(RiskLevel.DANGER, RiskPolicy.uv(8.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.uv(13.0))
    }

    @Test
    fun uvIsSafeAtNight() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.uv(10.0, isNight = true))
    }

    // ---------- Visibility ----------

    @Test
    fun visibilityUnknownReturnsNull() {
        assertNull(RiskPolicy.visibility(null, null))
        assertNull(RiskPolicy.visibility(-1.0, null))
        assertNull(RiskPolicy.visibility(-1.0, -5.0))
    }

    @Test
    fun visibilityThresholds() {
        assertEquals(RiskLevel.DANGER, RiskPolicy.visibility(900.0, 20.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.visibility(1000.0, 20.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.visibility(1001.0, 20.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.visibility(3999.0, 20.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.visibility(4000.0, 20.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.visibility(4001.0, 20.0))
    }

    @Test
    fun heavyCloudWithPoorVisibilityIsDanger() {
        assertEquals(RiskLevel.DANGER, RiskPolicy.visibility(1400.0, 90.0))
        // At 1500 m the heavy-cloud rule no longer upgrades to danger.
        assertEquals(RiskLevel.CAUTION, RiskPolicy.visibility(1500.0, 90.0))
        // High cloud alone (visibility good) is caution, not danger.
        assertEquals(RiskLevel.CAUTION, RiskPolicy.visibility(10000.0, 90.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.visibility(10000.0, 50.0))
    }

    @Test
    fun visibilityFromCloudOnly() {
        // Mirrors the vis+cloud branch: > 85% is danger when visibility is available,
        // so without visibility the same cloud cover stays caution.
        assertEquals(RiskLevel.CAUTION, RiskPolicy.visibility(null, 90.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.visibility(null, 70.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.visibility(null, 50.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.visibility(-1.0, 20.0))
    }

    // ---------- Humidity ----------

    @Test
    fun humidityThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.humidity(85.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.humidity(85.1))
        assertEquals(RiskLevel.DANGER, RiskPolicy.humidity(96.0, visibilityMeters = 1010.0, cloudCoverPct = 90.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.humidity(50.0, visibilityMeters = 900.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.humidity(96.0, visibilityMeters = 5000.0, cloudCoverPct = 80.0))
    }

    @Test
    fun humidityIsNotPenalizedByCloudWhenVisibilityIsGood() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.humidity(60.0, visibilityMeters = 10000.0, cloudCoverPct = 95.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.humidity(60.0, cloudCoverPct = 95.0))
    }

    // ---------- Dew point spread ----------

    @Test
    fun dewPointSpreadThresholds() {
        assertEquals(RiskLevel.DANGER, RiskPolicy.dewPointSpread(0.9, 10.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.dewPointSpread(1.5, 0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.dewPointSpread(1.5, 0.1))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.dewPointSpread(2.9, 10.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.dewPointSpread(3.0, 10.0))
    }

    // ---------- CAPE / thunder ----------

    @Test
    fun capeThresholds() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.cape(399.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.cape(400.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.cape(999.9))
        assertEquals(RiskLevel.DANGER, RiskPolicy.cape(1000.0))
    }

    @Test
    fun thunderstormCodesAreDanger() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.thunder(0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.thunder(63))
        assertEquals(RiskLevel.DANGER, RiskPolicy.thunder(95))
        assertEquals(RiskLevel.DANGER, RiskPolicy.thunder(96))
        assertEquals(RiskLevel.DANGER, RiskPolicy.thunder(97))
        assertEquals(RiskLevel.DANGER, RiskPolicy.thunder(99))
    }

    // ---------- Freezing level ----------

    @Test
    fun freezingLevelThresholds() {
        assertNull(RiskPolicy.freezingLevel(null, 3000))
        assertNull(RiskPolicy.freezingLevel(-1.0, 3000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.freezingLevel(2999.0, 3000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.freezingLevel(3000.0, 3000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.freezingLevel(3299.0, 3000))
        assertEquals(RiskLevel.SAFE, RiskPolicy.freezingLevel(3300.0, 3000))
    }

    // ---------- Pressure ----------

    @Test
    fun pressureThresholds() {
        assertNull(RiskPolicy.pressure(null, 700.0))
        assertNull(RiskPolicy.pressure(700.0, null))
        assertNull(RiskPolicy.pressure(Double.NaN, 700.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.pressure(679.9, 700.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressure(680.0, 700.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressure(689.9, 700.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressure(690.0, 700.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressure(705.0, 700.0))
    }

    @Test
    fun standardPressureAtAltitudeMatchesIsa() {
        assertEquals(1013.25, RiskPolicy.standardPressureAt(0), 0.01)
        // ISA pressure at 4000 m is about 616.4 hPa.
        assertEquals(616.4, RiskPolicy.standardPressureAt(4000), 1.0)
        // Negative altitude is clamped to sea level.
        assertEquals(1013.25, RiskPolicy.standardPressureAt(-500), 0.01)
    }

    @Test
    fun pressureAtAltitudeUsesIsa() {
        val expected = RiskPolicy.standardPressureAt(4000)
        assertNull(RiskPolicy.pressureAtAltitude(null, 4000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.pressureAtAltitude(expected - 20.5, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressureAtAltitude(expected - 10.5, 4000))
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressureAtAltitude(expected - 5.0, 4000))
    }

    @Test
    fun strictBoundaryExceptionsAndNullableHumidityAreExplicit() {
        // Oxygen is strict: exactly 60% is still CAUTION, exactly 75% is SAFE.
        assertEquals(RiskLevel.DANGER, RiskPolicy.oxygen(59.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.oxygen(60.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.oxygen(74.9))
        assertEquals(RiskLevel.SAFE, RiskPolicy.oxygen(75.0))

        // Absolute pressure drop vs ISA is strict: exactly 10 / 20 hPa is not the higher band.
        val expected = RiskPolicy.standardPressureAt(4000)
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressureAtAltitude(expected - 10.0, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressureAtAltitude(expected - 20.0, 4000))

        // Missing humidity cannot fabricate fog/saturation danger.
        assertEquals(RiskLevel.SAFE, RiskPolicy.humidity(null))
        assertEquals(RiskLevel.SAFE, RiskPolicy.humidity(null, visibilityMeters = 10000.0, cloudCoverPct = 90.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.humidity(null, visibilityMeters = 900.0))
    }

    @Test
    fun pressureTrendThresholds() {
        // 3-hour trend: caution >= 1 hPa, danger >= 2 hPa.
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressureTrend3h(-0.5))
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressureTrend3h(0.99))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressureTrend3h(1.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressureTrend3h(1.99))
        assertEquals(RiskLevel.DANGER, RiskPolicy.pressureTrend3h(2.0))

        // 12-hour trend: caution >= 2.5 hPa, danger >= 5 hPa.
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressureTrend12h(0.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.pressureTrend12h(2.49))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressureTrend12h(2.5))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.pressureTrend12h(4.99))
        assertEquals(RiskLevel.DANGER, RiskPolicy.pressureTrend12h(5.0))
    }

    // ---------- Hazard index ----------

    @Test
    fun hazardIndexUsesThirtySixtyBands() {
        assertEquals(RiskLevel.SAFE, RiskPolicy.hazardIndex(0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.hazardIndex(29))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.hazardIndex(30))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.hazardIndex(59))
        assertEquals(RiskLevel.DANGER, RiskPolicy.hazardIndex(60))
        assertEquals(RiskLevel.DANGER, RiskPolicy.hazardIndex(100))
    }

    @Test
    fun riskLevelOrderingIsMonotonic() {
        assertTrue(RiskLevel.DANGER.isAtLeast(RiskLevel.CAUTION))
        assertTrue(RiskLevel.CAUTION.isAtLeast(RiskLevel.SAFE))
        assertTrue(RiskLevel.DANGER.isAtLeast(RiskLevel.SAFE))
        assertTrue(RiskLevel.SAFE.isAtLeast(RiskLevel.SAFE))
        assertTrue(!RiskLevel.SAFE.isAtLeast(RiskLevel.CAUTION))
    }
}
