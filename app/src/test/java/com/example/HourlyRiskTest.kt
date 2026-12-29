package com.example

import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import com.example.ui.screens.evaluateHourlyRisks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HourlyRiskTest {

    private fun hourly(
        tempC: Double = 5.0,
        apparentC: Double = 5.0,
        wind: Double = 10.0,
        gust: Double = 20.0,
        altitude: Int = 4000,
        humidity: Double? = 50.0,
        precipMm: Double = 0.0,
        prob: Int? = 0,
        snowfallCm: Double = 0.0,
        visibility: Double? = 10000.0,
        cloud: Double? = 20.0,
        freezing: Double? = 5000.0,
        uv: Double? = 1.0,
        isNight: Boolean = false,
        cape: Double? = 100.0,
        weatherCode: Int = 0,
        pressure: Double? = RiskPolicy.standardPressureAt(altitude)
    ) = evaluateHourlyRisks(
        tempC = tempC,
        apparentC = apparentC,
        windSpeedKmh = wind,
        windGustKmh = gust,
        altitudeM = altitude,
        humidityPct = humidity,
        precipitationMm = precipMm,
        precipProbabilityPct = prob,
        snowfallCm = snowfallCm,
        visibilityMeters = visibility,
        cloudCoverPct = cloud,
        freezingLevelM = freezing,
        uvIndex = uv,
        isNight = isNight,
        capeJKg = cape,
        weatherCode = weatherCode,
        pressureHpa = pressure
    )

    @Test
    fun calmHourIsSafeAcrossAllMetrics() {
        val r = hourly()
        assertEquals(RiskLevel.SAFE, r.wind)
        assertEquals(RiskLevel.SAFE, r.gust)
        assertEquals(RiskLevel.SAFE, r.temperature)
        assertEquals(RiskLevel.SAFE, r.apparent)
        assertEquals(RiskLevel.SAFE, r.precipitation)
        assertEquals(RiskLevel.SAFE, r.snowfall)
        assertEquals(RiskLevel.SAFE, r.visibility)
        assertEquals(RiskLevel.SAFE, r.humidity)
        assertEquals(RiskLevel.SAFE, r.freezing)
        assertEquals(RiskLevel.SAFE, r.uv)
        assertEquals(RiskLevel.SAFE, r.cape)
        assertEquals(RiskLevel.SAFE, r.thunder)
        assertEquals(RiskLevel.SAFE, r.pressure)
        assertEquals(RiskLevel.SAFE, r.overall)
    }

    @Test
    fun windAndGustUseCentralAltitudeBands() {
        // > 3500 m: caution 25 / gust 38, danger 35 / gust 50.
        assertEquals(RiskLevel.SAFE, hourly(wind = 24.9, gust = 37.9).wind)
        assertEquals(RiskLevel.CAUTION, hourly(wind = 25.0, gust = 15.0).wind)
        assertEquals(RiskLevel.DANGER, hourly(wind = 35.0, gust = 15.0).wind)
        assertEquals(RiskLevel.CAUTION, hourly(wind = 10.0, gust = 38.0).gust)
        assertEquals(RiskLevel.DANGER, hourly(wind = 10.0, gust = 50.0).gust)

        // <= 2000 m: caution 40 / gust 55, danger 60 / gust 80.
        assertEquals(RiskLevel.SAFE, hourly(wind = 35.0, gust = 50.0, altitude = 1500).wind)
        assertEquals(RiskLevel.CAUTION, hourly(wind = 40.0, gust = 15.0, altitude = 1500).wind)
        assertEquals(RiskLevel.DANGER, hourly(wind = 60.0, gust = 15.0, altitude = 1500).wind)
        assertEquals(RiskLevel.CAUTION, hourly(wind = 10.0, gust = 55.0, altitude = 1500).gust)
        assertEquals(RiskLevel.DANGER, hourly(wind = 10.0, gust = 80.0, altitude = 1500).gust)
    }

    @Test
    fun temperatureCoversAirAndApparentBothColdAndHeat() {
        assertEquals(RiskLevel.SAFE, hourly(tempC = 20.0, apparentC = -7.9).apparent)
        assertEquals(RiskLevel.CAUTION, hourly(tempC = 20.0, apparentC = -8.0).apparent)
        assertEquals(RiskLevel.DANGER, hourly(tempC = 20.0, apparentC = -18.0).apparent)
        assertEquals(RiskLevel.SAFE, hourly(tempC = 20.0, apparentC = 32.9).apparent)
        assertEquals(RiskLevel.CAUTION, hourly(tempC = 20.0, apparentC = 33.0).apparent)
        assertEquals(RiskLevel.DANGER, hourly(tempC = 20.0, apparentC = 40.0).apparent)
        assertEquals(RiskLevel.CAUTION, hourly(tempC = -5.0, apparentC = -5.0).temperature)
        assertEquals(RiskLevel.DANGER, hourly(tempC = -20.0, apparentC = -20.0).temperature)
        assertEquals(RiskLevel.CAUTION, hourly(tempC = 30.0, apparentC = 30.0).temperature)
        assertEquals(RiskLevel.DANGER, hourly(tempC = 35.0, apparentC = 35.0).temperature)
    }

    @Test
    fun precipitationUsesHourlyBandsAndFreezingRainSaturationRules() {
        assertEquals(RiskLevel.SAFE, hourly(precipMm = 0.9, prob = 39).precipitation)
        assertEquals(RiskLevel.CAUTION, hourly(precipMm = 1.0, prob = 0).precipitation)
        assertEquals(RiskLevel.DANGER, hourly(precipMm = 5.0, prob = 0).precipitation)
        assertEquals(RiskLevel.CAUTION, hourly(precipMm = 0.0, prob = 40).precipitation)
        assertEquals(RiskLevel.DANGER, hourly(precipMm = 0.0, prob = 80).precipitation)
        assertEquals(RiskLevel.DANGER, hourly(weatherCode = 56, precipMm = 0.1).precipitation)
        assertEquals(
            RiskLevel.DANGER,
            hourly(
                tempC = 0.0,
                precipMm = 0.2,
                snowfallCm = 0.0,
                weatherCode = 61
            ).precipitation
        )
        assertEquals(
            RiskLevel.DANGER,
            hourly(humidity = 96.0, precipMm = 2.1, prob = 0).precipitation
        )
        assertEquals(
            RiskLevel.SAFE,
            hourly(humidity = 96.0, precipMm = 0.5, prob = 0).precipitation
        )
    }

    @Test
    fun snowfallUsesHourlyBands() {
        assertEquals(RiskLevel.SAFE, hourly(snowfallCm = 0.9).snowfall)
        assertEquals(RiskLevel.CAUTION, hourly(snowfallCm = 1.0).snowfall)
        assertEquals(RiskLevel.DANGER, hourly(snowfallCm = 3.0).snowfall)
    }

    @Test
    fun snowfallFallsBackToPrecipitationBelowFreezing() {
        // Reported snowfall always wins.
        assertEquals(RiskLevel.CAUTION, hourly(tempC = 0.0, precipMm = 1.0, snowfallCm = 2.0).snowfall)
        assertEquals(
            RiskLevel.SAFE,
            hourly(tempC = 0.0, precipMm = 0.2, snowfallCm = 0.0).snowfall
        )
        // 4 mm of precipitation at -1°C is treated as 3.2 cm of fresh snow.
        assertEquals(
            RiskLevel.DANGER,
            hourly(tempC = -1.0, precipMm = 4.0, snowfallCm = 0.0).snowfall
        )
        // Above freezing, missing snowfall is not invented.
        assertEquals(
            RiskLevel.SAFE,
            hourly(tempC = 5.0, precipMm = 4.0, snowfallCm = 0.0).snowfall
        )
    }

    @Test
    fun visibilityAndHumidityShareFogAndCloudRules() {
        assertEquals(RiskLevel.DANGER, hourly(visibility = 900.0).visibility)
        assertEquals(RiskLevel.DANGER, hourly(visibility = 1400.0, cloud = 90.0).visibility)
        assertEquals(RiskLevel.CAUTION, hourly(visibility = 4000.0).visibility)
        assertEquals(RiskLevel.CAUTION, hourly(visibility = 10000.0, cloud = 70.0).visibility)
        assertNull(hourly(visibility = null, cloud = null).visibility)
        assertEquals(RiskLevel.SAFE, hourly(visibility = null, cloud = 20.0).visibility)
        assertEquals(RiskLevel.CAUTION, hourly(visibility = null, cloud = 90.0).visibility)

        assertEquals(RiskLevel.CAUTION, hourly(humidity = 86.0).humidity)
        assertEquals(RiskLevel.DANGER, hourly(humidity = 90.0, visibility = 900.0).humidity)
        assertEquals(RiskLevel.DANGER, hourly(humidity = 96.0, cloud = 90.0).humidity)
        // Missing visibility/cloud does not turn unknown data into danger.
        assertEquals(RiskLevel.SAFE, hourly(humidity = 80.0, visibility = null, cloud = null).humidity)
    }

    @Test
    fun freezingLevelIsNullableAndClimbRelative() {
        assertNull(hourly(freezing = null).freezing)
        assertEquals(RiskLevel.DANGER, hourly(altitude = 4000, freezing = 3999.0).freezing)
        assertEquals(RiskLevel.CAUTION, hourly(altitude = 4000, freezing = 4000.0).freezing)
        assertEquals(RiskLevel.CAUTION, hourly(altitude = 4000, freezing = 4299.0).freezing)
        assertEquals(RiskLevel.SAFE, hourly(altitude = 4000, freezing = 4300.0).freezing)
    }

    @Test
    fun uvCapeThunderAndPressureUseCentralBands() {
        assertEquals(RiskLevel.SAFE, hourly(uv = 2.9).uv)
        assertEquals(RiskLevel.CAUTION, hourly(uv = 3.0).uv)
        assertEquals(RiskLevel.DANGER, hourly(uv = 8.0).uv)
        assertEquals(RiskLevel.SAFE, hourly(uv = 11.0, isNight = true).uv)

        assertEquals(RiskLevel.SAFE, hourly(cape = 399.9).cape)
        assertEquals(RiskLevel.CAUTION, hourly(cape = 400.0).cape)
        assertEquals(RiskLevel.DANGER, hourly(cape = 1000.0).cape)

        assertEquals(RiskLevel.SAFE, hourly(weatherCode = 0).thunder)
        assertEquals(RiskLevel.DANGER, hourly(weatherCode = 95).thunder)
        assertEquals(RiskLevel.DANGER, hourly(weatherCode = 99).thunder)

        val std = RiskPolicy.standardPressureAt(4000)
        assertEquals(RiskLevel.SAFE, hourly(pressure = std - 9.9).pressure)
        assertEquals(RiskLevel.CAUTION, hourly(pressure = std - 10.1).pressure)
        assertEquals(RiskLevel.DANGER, hourly(pressure = std - 20.1).pressure)
    }

    @Test
    fun missingHumidityProbabilityAndPressureStayUnknownNotFabricated() {
        val r = hourly(
            humidity = null,
            prob = null,
            pressure = null,
            visibility = null,
            cloud = null
        )
        assertEquals(RiskLevel.SAFE, r.precipitation)
        assertEquals(RiskLevel.SAFE, r.humidity)
        assertNull(r.visibility)
        assertNull(r.pressure)
        assertEquals(RiskLevel.SAFE, r.overall)
    }

    @Test
    fun unknownUvAndCapeStayNullWhileNightUvIsSafe() {
        assertNull(hourly(uv = null).uv)
        assertNull(hourly(uv = Double.NaN).uv)
        assertEquals(RiskLevel.SAFE, hourly(uv = null, isNight = true).uv)
        assertEquals(RiskLevel.SAFE, hourly(uv = Double.NaN, isNight = true).uv)

        assertNull(hourly(cape = null).cape)
        assertNull(hourly(cape = -25.0).cape)
        assertNull(hourly(cape = Double.NaN).cape)
        assertEquals(RiskLevel.CAUTION, hourly(cape = 400.0).cape)
    }

    @Test
    fun corruptPressureValuesStayUnknownAndValidBoundariesRemainUsable() {
        assertNull(hourly(pressure = 0.0).pressure)
        assertNull(hourly(pressure = 100.0).pressure)
        assertNull(hourly(pressure = 1100.1).pressure)
        assertNull(hourly(pressure = Double.NaN).pressure)
        assertNotNull(hourly(pressure = 100.1).pressure)
        assertNotNull(hourly(pressure = 1100.0).pressure)
    }

    @Test
    fun overallIsWorstConditionWithinTheHour() {
        assertEquals(RiskLevel.SAFE, hourly().overall)
        assertEquals(RiskLevel.CAUTION, hourly(wind = 25.0).overall)
        assertEquals(RiskLevel.DANGER, hourly(wind = 25.0, uv = 8.0).overall)
        assertEquals(RiskLevel.DANGER, hourly(weatherCode = 99, wind = 10.0).overall)
        // Unknown visibility and freezing do not force a worse level.
        assertEquals(RiskLevel.SAFE, hourly(visibility = null, cloud = null, freezing = null).overall)
    }
}
