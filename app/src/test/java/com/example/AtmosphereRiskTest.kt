package com.example

import com.example.ui.risk.RiskLevel
import com.example.ui.screens.evaluateAtmosphereRisks
import com.example.ui.screens.evaluateStormPointRisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AtmosphereRiskTest {

    private fun levels(
        wind: Double = 10.0,
        gust: Double = 15.0,
        chill: Double = 0.0,
        oxygen: Int = 90,
        freezing: Int? = 4500,
        altitude: Int = 4000,
        uv: Double = 1.0,
        isNight: Boolean = false,
        humidity: Double = 50.0,
        visibility: Double? = 10000.0,
        cloud: Double? = 20.0,
        spread: Double = 5.0,
        airTemp: Double = 10.0,
        cape: Double = 100.0,
        snowfall: Double = 0.0
    ) = evaluateAtmosphereRisks(
        windSpeedKmh = wind,
        windGustKmh = gust,
        windChillC = chill,
        oxygenPct = oxygen,
        freezingLevelM = freezing,
        altitudeM = altitude,
        uvIndex = uv,
        isNight = isNight,
        humidityPct = humidity,
        visibilityMeters = visibility,
        cloudCoverPct = cloud,
        spreadC = spread,
        airTempC = airTemp,
        capeJKg = cape,
        snowfallCm = snowfall
    )

    @Test
    fun calmAtmosphereIsAllSafe() {
        val r = levels()
        assertEquals(RiskLevel.SAFE, r.wind)
        assertEquals(RiskLevel.SAFE, r.gust)
        assertEquals(RiskLevel.SAFE, r.chill)
        assertEquals(RiskLevel.SAFE, r.freezing)
        assertEquals(RiskLevel.SAFE, r.uv)
        assertEquals(RiskLevel.SAFE, r.humidity)
        assertEquals(RiskLevel.SAFE, r.visibility)
        assertEquals(RiskLevel.SAFE, r.spread)
        assertEquals(RiskLevel.SAFE, r.cape)
        assertEquals(RiskLevel.SAFE, r.snowfall)
        assertEquals(RiskLevel.SAFE, r.oxygen)
    }

    @Test
    fun windAndGustUseClimbAltitude() {
        // High altitude (> 3500 m): caution 25 / gust 38, danger 35 / gust 50.
        assertEquals(RiskLevel.SAFE, levels(wind = 24.9, gust = 37.9).wind)
        assertEquals(RiskLevel.CAUTION, levels(wind = 25.0, gust = 15.0).wind)
        assertEquals(RiskLevel.DANGER, levels(wind = 35.0, gust = 15.0).wind)
        assertEquals(RiskLevel.CAUTION, levels(wind = 10.0, gust = 38.0).gust)
        assertEquals(RiskLevel.DANGER, levels(wind = 10.0, gust = 50.0).gust)

        // Low altitude (<= 2000 m): caution 40 / gust 55, danger 60 / gust 80.
        assertEquals(RiskLevel.SAFE, levels(wind = 35.0, gust = 50.0, altitude = 1500).wind)
        assertEquals(RiskLevel.CAUTION, levels(wind = 40.0, gust = 15.0, altitude = 1500).wind)
        assertEquals(RiskLevel.DANGER, levels(wind = 60.0, gust = 15.0, altitude = 1500).wind)
        assertEquals(RiskLevel.CAUTION, levels(wind = 10.0, gust = 55.0, altitude = 1500).gust)
        assertEquals(RiskLevel.DANGER, levels(wind = 10.0, gust = 80.0, altitude = 1500).gust)
    }

    @Test
    fun oxygenUsesCentralPolicy() {
        assertEquals(RiskLevel.SAFE, levels(oxygen = 75).oxygen)
        assertEquals(RiskLevel.CAUTION, levels(oxygen = 74).oxygen)
        assertEquals(RiskLevel.CAUTION, levels(oxygen = 60).oxygen)
        assertEquals(RiskLevel.DANGER, levels(oxygen = 59).oxygen)
    }

    @Test
    fun windChillUsesApparentColdPolicy() {
        assertEquals(RiskLevel.SAFE, levels(chill = -7.9).chill)
        assertEquals(RiskLevel.CAUTION, levels(chill = -8.0).chill)
        assertEquals(RiskLevel.DANGER, levels(chill = -18.0).chill)
    }

    @Test
    fun freezingLevelUsesClimbRelativePolicyAndUnknownIsNeutral() {
        assertNull(levels(freezing = null).freezing)
        assertEquals(RiskLevel.DANGER, levels(freezing = 3999).freezing)
        assertEquals(RiskLevel.CAUTION, levels(freezing = 4000).freezing)
        assertEquals(RiskLevel.CAUTION, levels(freezing = 4299).freezing)
        assertEquals(RiskLevel.SAFE, levels(freezing = 4300).freezing)
    }

    @Test
    fun uvUsesCentralPolicyAndNightIsSafe() {
        assertEquals(RiskLevel.SAFE, levels(uv = 2.9).uv)
        assertEquals(RiskLevel.CAUTION, levels(uv = 3.0).uv)
        assertEquals(RiskLevel.DANGER, levels(uv = 8.0).uv)
        assertEquals(RiskLevel.SAFE, levels(uv = 11.0, isNight = true).uv)
    }

    @Test
    fun humidityIncludesFogAndWhiteoutRules() {
        assertEquals(RiskLevel.CAUTION, levels(humidity = 86.0).humidity)
        assertEquals(RiskLevel.DANGER, levels(humidity = 90.0, visibility = 900.0).humidity)
        assertEquals(RiskLevel.DANGER, levels(humidity = 96.0, cloud = 90.0).humidity)
    }

    @Test
    fun visibilityIsNullableAndCloudAware() {
        assertNull(levels(visibility = null, cloud = null).visibility)
        assertEquals(RiskLevel.SAFE, levels(visibility = 4001.0, cloud = 50.0).visibility)
        assertEquals(RiskLevel.CAUTION, levels(visibility = 4000.0, cloud = 20.0).visibility)
        assertEquals(RiskLevel.CAUTION, levels(visibility = 10000.0, cloud = 70.0).visibility)
        assertEquals(RiskLevel.DANGER, levels(visibility = 1000.0, cloud = 20.0).visibility)
        assertEquals(RiskLevel.DANGER, levels(visibility = 1400.0, cloud = 90.0).visibility)
        assertEquals(RiskLevel.CAUTION, levels(visibility = null, cloud = 90.0).visibility)
    }

    @Test
    fun dewPointSpreadIncludesFreezingExtraRule() {
        assertEquals(RiskLevel.DANGER, levels(spread = 0.9, airTemp = 10.0).spread)
        assertEquals(RiskLevel.CAUTION, levels(spread = 1.5, airTemp = 0.1).spread)
        assertEquals(RiskLevel.DANGER, levels(spread = 1.5, airTemp = 0.0).spread)
        assertEquals(RiskLevel.CAUTION, levels(spread = 2.9, airTemp = 10.0).spread)
        assertEquals(RiskLevel.SAFE, levels(spread = 3.0, airTemp = 10.0).spread)
    }

    @Test
    fun capeAndSnowfallUseSharedBands() {
        assertEquals(RiskLevel.SAFE, levels(cape = 399.9, snowfall = 0.9).cape)
        assertEquals(RiskLevel.CAUTION, levels(cape = 400.0, snowfall = 1.0).cape)
        assertEquals(RiskLevel.DANGER, levels(cape = 1000.0, snowfall = 3.0).cape)
        assertEquals(RiskLevel.SAFE, levels(cape = 399.9, snowfall = 0.9).snowfall)
        assertEquals(RiskLevel.CAUTION, levels(cape = 399.9, snowfall = 1.0).snowfall)
        assertEquals(RiskLevel.DANGER, levels(cape = 399.9, snowfall = 3.0).snowfall)
    }

    @Test
    fun stormPointRiskUsesWorstOfCentralMetrics() {
        assertEquals(
            RiskLevel.SAFE,
            evaluateStormPointRisk(
                stormProbabilityPct = 0,
                pressureDrop3hHpa = 0.0,
                gustsKmh = 15.0,
                capeJKg = 100.0,
                weatherCode = 0,
                altitudeM = 4000
            )
        )
        // Storm hazard bands 30/60.
        assertEquals(
            RiskLevel.CAUTION,
            evaluateStormPointRisk(30, 0.0, 15.0, 100.0, 0, 4000)
        )
        assertEquals(
            RiskLevel.DANGER,
            evaluateStormPointRisk(60, 0.0, 15.0, 100.0, 0, 4000)
        )
        // 3-hour pressure drop bands 1/2 hPa.
        assertEquals(
            RiskLevel.CAUTION,
            evaluateStormPointRisk(0, 1.0, 15.0, 100.0, 0, 4000)
        )
        assertEquals(
            RiskLevel.DANGER,
            evaluateStormPointRisk(0, 2.0, 15.0, 100.0, 0, 4000)
        )
        // Altitude-aware gusts.
        assertEquals(
            RiskLevel.CAUTION,
            evaluateStormPointRisk(0, 0.0, 38.0, 100.0, 0, 4000)
        )
        assertEquals(
            RiskLevel.SAFE,
            evaluateStormPointRisk(0, 0.0, 38.0, 100.0, 0, 1000)
        )
        // CAPE and thunderstorm code.
        assertEquals(
            RiskLevel.CAUTION,
            evaluateStormPointRisk(0, 0.0, 15.0, 400.0, 0, 4000)
        )
        assertEquals(
            RiskLevel.DANGER,
            evaluateStormPointRisk(0, 0.0, 15.0, 1000.0, 0, 4000)
        )
        assertEquals(
            RiskLevel.DANGER,
            evaluateStormPointRisk(0, 0.0, 15.0, 100.0, 95, 4000)
        )
    }
}
