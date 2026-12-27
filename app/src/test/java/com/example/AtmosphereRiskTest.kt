package com.example

import com.example.data.local.MountainEntity
import com.example.data.remote.CurrentWeather
import com.example.data.remote.DailyData
import com.example.data.remote.HourlyData
import com.example.data.remote.WeatherUnits
import com.example.ui.risk.RiskLevel
import com.example.ui.screens.HourlyPressureStormPoint
import com.example.ui.screens.buildAtmosphereStats
import com.example.ui.screens.buildPressureStormPoints
import com.example.ui.screens.evaluateAtmosphereRisks
import com.example.ui.screens.evaluateStormPointRisk
import com.example.ui.screens.resolvePressureTrendRisk
import com.example.ui.util.MountaineeringHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AtmosphereRiskTest {

    private val testTime = "2026-08-15T12:00"
    private val testMountain = MountainEntity(
        name = "Test Peak",
        persianName = "قله آزمون",
        province = "Tehran",
        persianProvince = "تهران",
        latitude = 35.7,
        longitude = 51.4,
        altitude = 3000
    )
    private val testTimes = (0 until 4).map {
        String.format(java.util.Locale.US, "2026-08-15T%02d:00", 12 + it)
    }

    private fun levels(
        wind: Double? = 10.0,
        gust: Double? = 15.0,
        chill: Double? = 0.0,
        oxygen: Int? = 90,
        freezing: Int? = 4500,
        altitude: Int = 4000,
        uv: Double = 1.0,
        isNight: Boolean? = false,
        humidity: Double? = 50.0,
        visibility: Double? = 10000.0,
        cloud: Double? = 20.0,
        spread: Double? = 5.0,
        airTemp: Double = 10.0,
        cape: Double? = 100.0,
        snowfall: Double? = 0.0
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

    @Test
    fun unknownAtmosphereMetricsStayNeutralInsteadOfSafe() {
        val r = levels(
            wind = null,
            gust = null,
            chill = null,
            oxygen = null,
            freezing = null,
            uv = 0.0,
            isNight = null,
            humidity = null,
            visibility = null,
            cloud = null,
            spread = null,
            cape = null,
            snowfall = null
        )
        assertNull(r.wind)
        assertNull(r.gust)
        assertNull(r.chill)
        assertNull(r.oxygen)
        assertNull(r.freezing)
        assertNull(r.humidity)
        assertNull(r.visibility)
        assertNull(r.spread)
        assertNull(r.cape)
        assertNull(r.snowfall)
        assertEquals(RiskLevel.SAFE, r.uv)
    }

    @Test
    fun missingHumidityStaysUnknownUnlessVisibilityProvesWhiteout() {
        assertNull(levels(humidity = null, visibility = 10000.0, cloud = 20.0).humidity)
        assertNull(levels(humidity = null, visibility = null, cloud = 90.0).humidity)
        assertEquals(
            RiskLevel.DANGER,
            levels(humidity = null, visibility = 900.0, cloud = 20.0).humidity
        )
        // Heavy cloud with 1400 m visibility is a DANGER for visibility itself,
        // but humidity remains unknown because the <=1000 m whiteout rule is not met.
        assertNull(levels(humidity = null, visibility = 1400.0, cloud = 90.0).humidity)
        assertEquals(
            RiskLevel.DANGER,
            levels(humidity = null, visibility = 1400.0, cloud = 90.0).visibility
        )
    }

    @Test
    fun stormPointRiskReturnsNullWhenEveryInputIsUnknown() {
        assertNull(evaluateStormPointRisk(null, null, null, null, null, 4000))
        assertEquals(
            RiskLevel.DANGER,
            evaluateStormPointRisk(null, 2.0, null, null, null, 4000)
        )
        assertEquals(
            RiskLevel.CAUTION,
            evaluateStormPointRisk(30, null, null, null, null, 4000)
        )
    }

    @Test
    fun buildAtmosphereStatsNormalizesImperialUnits() {
        val units = WeatherUnits(
            temperature2m = "°F",
            windSpeed10m = "mph",
            windSpeed80m = "mph",
            windGusts10m = "mph",
            precipitation = "inch",
            snowfall = "inch",
            snowDepth = "in"
        )
        val current = CurrentWeather(
            time = testTime,
            temperature2m = 50.0, // 10°C
            relativeHumidity2m = 60.0,
            precipitation = 0.1, // 2.54 mm
            snowfall = 1.0, // 2.54 cm
            weatherCode = 1,
            windSpeed10m = 10.0,
            windSpeed80m = 20.0,
            windGusts10m = 30.0,
            surfacePressure = 700.0,
            pressureMsl = 1013.25,
            freezingLevelHeight = 4500.0,
            visibility = 8000.0,
            cloudCover = 40.0,
            isDay = 1,
            dewPoint2m = 32.0, // 0°C
            cape = 500.0,
            snowDepth = 10.0 // 25.4 cm
        )
        val stats = buildAtmosphereStats(
            current = current,
            hourly = null,
            daily = null,
            altitude = 3000,
            mountain = testMountain,
            units = units,
            apiUtcOffsetSeconds = 0
        )

        assertEquals(20.0 * 1.60934, stats.windSpeed80m!!, 0.01)
        assertEquals(RiskLevel.CAUTION, stats.risks.gust)
        assertEquals(2.54, stats.snowfall!!, 0.001)
        assertEquals(0.0, stats.dewPoint!!, 0.001)
        assertEquals(10.0, stats.spread!!, 0.001)
        assertEquals(700.0, stats.surfacePressure!!, 0.001)
        assertEquals(60.0, stats.humidity!!, 0.001)
        assertEquals(69, stats.oxygenRatio)
        assertEquals(500.0, stats.cape!!, 0.001)
        assertEquals(RiskLevel.CAUTION, stats.risks.cape)
        assertEquals(RiskLevel.CAUTION, stats.risks.snowfall)
        assertEquals(RiskLevel.SAFE, stats.risks.spread)
    }

    @Test
    fun buildAtmosphereStatsKeepsUnknownMetricsNeutral() {
        val current = CurrentWeather(
            time = testTime,
            temperature2m = 10.0,
            weatherCode = 0,
            windDirection10m = Double.NaN
        )
        val stats = buildAtmosphereStats(
            current = current,
            hourly = null,
            daily = null,
            altitude = 3000,
            mountain = testMountain,
            apiUtcOffsetSeconds = 0
        )

        assertNull(stats.humidity)
        assertNull(stats.surfacePressure)
        assertNull(stats.oxygenRatio)
        assertNull(stats.freezingLevel)
        assertNull(stats.visibility)
        assertNull(stats.cloudCover)
        assertNull(stats.isDay)
        assertNull(stats.dewPoint)
        assertNull(stats.cape)
        assertNull(stats.snowfall)
        assertNull(stats.spread)
        assertNull(stats.windDirection80m)
        assertEquals("نامشخص", MountaineeringHelper.getWindDirectionPersian(stats.windDirection80m))
        assertNull(stats.risks.oxygen)
        assertNull(stats.risks.freezing)
        assertNull(stats.risks.humidity)
        assertNull(stats.risks.visibility)
        assertNull(stats.risks.spread)
        assertNull(stats.risks.cape)
        assertNull(stats.risks.snowfall)
        assertNull(stats.risks.gust)
        assertNull(stats.uvIndex)
        assertNull(stats.risks.uv)
        assertEquals("نامشخص", stats.uvStatus)
        assertEquals("نامشخص", stats.hypoxiaWarning)
        assertEquals("نامشخص", stats.humidityWarning)
        assertEquals("نامشخص", stats.cloudCoverWarning)
        assertEquals("نامشخص", stats.dewPointWarning)
        assertEquals("نامشخص", stats.snowfallWarning)
        assertEquals("نامشخص", stats.spreadWarning)
    }

    @Test
    fun resolvedUvIndexStaysUnknownWithoutObservationsButKnownNightIsZero() {
        val noUvCurrent = CurrentWeather(time = testTime, temperature2m = 10.0, weatherCode = 0)
        assertNull(
            MountaineeringHelper.calculateResolvedUvIndexOrNull(
                current = noUvCurrent,
                hourly = null,
                altitude = 3000,
                daily = null
            )
        )
        // Backward-compatible non-null wrapper keeps returning 0.0 for callers
        // outside the atmosphere section that still require a number.
        assertEquals(
            0.0,
            MountaineeringHelper.calculateResolvedUvIndex(
                current = noUvCurrent,
                hourly = null,
                altitude = 3000,
                daily = null
            ),
            0.001
        )
        // A known night is a real 0.0 observation, not missing data.
        val nightCurrent = noUvCurrent.copy(isDay = 0)
        assertEquals(
            0.0,
            MountaineeringHelper.calculateResolvedUvIndexOrNull(
                current = nightCurrent,
                hourly = null,
                altitude = 3000,
                daily = null
            )!!,
            0.001
        )
    }

    @Test
    fun corruptOrOutOfRangeUvObservationsStayUnknown() {
        val noon = CurrentWeather(time = "2026-08-15T12:00", isDay = 1)
        val corruptDaily = DailyData(
            time = listOf("2026-08-15"),
            uvIndexMax = listOf(99.0)
        )
        assertNull(
            MountaineeringHelper.calculateResolvedUvIndexOrNull(
                current = noon,
                hourly = null,
                altitude = 3000,
                daily = corruptDaily
            )
        )
        val nanDaily = DailyData(
            time = listOf("2026-08-15"),
            uvIndexMax = listOf(Double.NaN)
        )
        assertNull(
            MountaineeringHelper.calculateResolvedUvIndexOrNull(
                current = noon,
                hourly = null,
                altitude = 3000,
                daily = nanDaily
            )
        )
        val extremeDaily = DailyData(
            time = listOf("2026-08-15"),
            uvIndexMax = listOf(25.0)
        )
        assertNull(
            MountaineeringHelper.calculateResolvedUvIndexOrNull(
                current = noon,
                hourly = null,
                altitude = 6000,
                daily = extremeDaily
            )
        )
        val corruptRadiation = HourlyData(
            time = listOf("2026-08-15T12:00"),
            isDay = listOf(1),
            shortwaveRadiation = listOf(100000.0),
            cloudCover = listOf(0.0)
        )
        assertNull(
            MountaineeringHelper.calculateResolvedUvIndexOrNull(
                current = noon,
                hourly = corruptRadiation,
                altitude = 3000,
                hourlyIndex = 0
            )
        )
    }

    @Test
    fun corruptPressureIsNotTreatedAsMeasuredStationPressure() {
        val corrupt = CurrentWeather(
            time = testTime,
            temperature2m = 10.0,
            surfacePressure = 5.0,
            pressureMsl = 2000.0,
            weatherCode = 0
        )
        val adjusted = MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
            cur = corrupt,
            hourly = null,
            mountainAltitude = 3000,
            targetAltitude = 3000,
            mountainName = testMountain.name,
            lat = testMountain.latitude,
            lon = testMountain.longitude,
            apiUtcOffsetSeconds = 0
        )
        assertNull(adjusted.surfacePressure)
    }

    @Test
    fun buildAtmosphereStatsUsesQnhAndHourlyPressureWithoutIsaFabrication() {
        val qnhCurrent = CurrentWeather(
            time = testTime,
            temperature2m = 10.0,
            weatherCode = 0,
            pressureMsl = 1005.0
        )
        val qnhStats = buildAtmosphereStats(
            current = qnhCurrent,
            hourly = null,
            daily = null,
            altitude = 3000,
            mountain = testMountain,
            apiUtcOffsetSeconds = 0
        )
        val expectedQnhPressure = MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = 10.0,
            baseAltitude = 3000.0,
            targetAltitude = 3000.0,
            targetTemp = 10.0,
            qnh = 1005.0
        )
        assertNotNull(qnhStats.surfacePressure)
        assertEquals(expectedQnhPressure, qnhStats.surfacePressure!!, 0.001)
        assertNotNull(qnhStats.oxygenRatio)

        val hourly = HourlyData(
            time = listOf(testTime),
            temperature2m = listOf(10.0),
            surfacePressure = listOf(700.0)
        )
        val hourlyStats = buildAtmosphereStats(
            current = CurrentWeather(time = testTime, temperature2m = 10.0, weatherCode = 0),
            hourly = hourly,
            daily = null,
            altitude = 2500,
            mountain = testMountain,
            apiUtcOffsetSeconds = 0
        )
        val expectedHourlyPressure = MountaineeringHelper.calculateBarometricPressure(
            basePressure = 700.0,
            baseTemp = 10.0,
            baseAltitude = 3000.0,
            targetAltitude = 2500.0,
            targetTemp = 10.0
        )
        assertNotNull(hourlyStats.surfacePressure)
        assertEquals(expectedHourlyPressure, hourlyStats.surfacePressure!!, 0.001)
        assertTrue(hourlyStats.surfacePressure!! > 700.0)
    }

    @Test
    fun buildAtmosphereStatsMissingHumidityStillSurfacesWhiteoutDanger() {
        val whiteout = CurrentWeather(
            time = testTime,
            temperature2m = 5.0,
            relativeHumidity2m = null,
            weatherCode = 45,
            visibility = 500.0,
            cloudCover = 20.0
        )
        val dangerStats = buildAtmosphereStats(
            current = whiteout,
            hourly = null,
            daily = null,
            altitude = 3000,
            mountain = testMountain,
            apiUtcOffsetSeconds = 0
        )
        assertNull(dangerStats.humidity)
        assertEquals(RiskLevel.DANGER, dangerStats.risks.humidity)
        assertEquals("کور شدن دید (وایت‌اوت)", dangerStats.humidityWarning)

        val clearStats = buildAtmosphereStats(
            current = whiteout.copy(visibility = 10000.0),
            hourly = null,
            daily = null,
            altitude = 3000,
            mountain = testMountain,
            apiUtcOffsetSeconds = 0
        )
        assertNull(clearStats.humidity)
        assertNull(clearStats.risks.humidity)
        assertEquals("نامشخص", clearStats.humidityWarning)
    }

    @Test
    fun buildPressureStormPointsNormalizesImperialCurrentAndHourly() {
        val units = WeatherUnits(
            temperature2m = "°F",
            windSpeed10m = "mph",
            windSpeed80m = "mph",
            windGusts10m = "mph",
            precipitation = "inch",
            snowfall = "inch",
            snowDepth = "in"
        )
        val current = CurrentWeather(
            time = testTimes[0],
            temperature2m = 50.0,
            relativeHumidity2m = 50.0,
            precipitation = 0.1,
            snowfall = 0.0,
            weatherCode = 1,
            windSpeed10m = 10.0,
            windSpeed80m = 20.0,
            windGusts10m = 30.0,
            surfacePressure = 700.0,
            pressureMsl = 1013.25,
            freezingLevelHeight = 4500.0,
            visibility = 10000.0,
            cloudCover = 20.0,
            isDay = 1,
            dewPoint2m = 32.0,
            cape = 100.0
        )
        val hourly = HourlyData(
            time = testTimes,
            temperature2m = listOf(50.0, 23.0, 41.0, 50.0),
            relativeHumidity2m = List(4) { 60.0 },
            precipitationProbability = listOf(10, 20, 30, 40),
            precipitation = List(4) { 0.0 },
            snowfall = List(4) { 0.0 },
            weatherCode = listOf(1, 61, 1, 1),
            windSpeed10m = List(4) { 10.0 },
            windGusts10m = List(4) { 20.0 },
            surfacePressure = List(4) { 700.0 },
            pressureMsl = List(4) { 1013.25 },
            freezingLevelHeight = List(4) { 4500.0 },
            visibility = List(4) { 10000.0 },
            cloudCover = List(4) { 20.0 },
            isDay = List(4) { 1 },
            cape = List(4) { 100.0 }
        )
        val points = buildPressureStormPoints(
            hourly = hourly,
            altitude = 3000,
            mountain = testMountain,
            current = current,
            units = units,
            apiUtcOffsetSeconds = 0
        )

        assertEquals(4, points.size)
        val first = points[0]
        assertEquals(700.0, first.pressure!!, 0.001)
        assertEquals(30.0 * 1.60934, first.windGusts!!, 0.01)
        assertEquals(100.0, first.cape!!, 0.001)
        assertEquals(30, first.stormProbability)
        assertEquals(RiskLevel.CAUTION, first.riskLevel)
        // No 3-hour lookback exists for the first three hours of the window.
        assertNull(first.p3hDrop)

        val second = points[1]
        assertEquals(71, second.weatherCode)
        assertEquals(20.0 * 1.60934, second.windGusts!!, 0.01)
        assertEquals(20, second.precipProb)
        assertNull(second.p3hDrop)
        assertNull(points[2].p3hDrop)
    }

    @Test
    fun buildPressureStormPointsKeepsMissingDataUnknownAndUsesQnhFallback() {
        val current = CurrentWeather(
            time = testTimes[0],
            temperature2m = 10.0,
            weatherCode = 0
        )
        val hourly = HourlyData(time = testTimes)
        val points = buildPressureStormPoints(
            hourly = hourly,
            altitude = 3000,
            mountain = testMountain,
            current = current,
            apiUtcOffsetSeconds = 0
        )
        assertEquals(4, points.size)
        val first = points[0]
        assertNull(first.pressure)
        assertNull(first.cape)
        assertNull(first.windGusts)
        assertNull(first.p3hDrop)
        assertNull(first.precipProb)
        assertEquals(0, first.stormProbability)
        assertEquals(RiskLevel.SAFE, first.riskLevel)

        val future = points[1]
        assertNull(future.pressure)
        assertNull(future.cape)
        assertNull(future.windGusts)
        assertNull(future.p3hDrop)
        assertNull(future.precipProb)
        assertNull(future.stormProbability)
        assertNull(future.riskLevel)

        val qnhExpected = MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = 10.0,
            baseAltitude = 3000.0,
            targetAltitude = 3000.0,
            targetTemp = 10.0,
            qnh = 1000.0
        )
        val qnhPoints = buildPressureStormPoints(
            hourly = hourly,
            altitude = 3000,
            mountain = testMountain,
            current = current.copy(pressureMsl = 1000.0),
            apiUtcOffsetSeconds = 0
        )
        assertEquals(qnhExpected, qnhPoints[0].pressure!!, 0.001)
        assertNull(qnhPoints[1].pressure)

        val hourlyQnhOnly = HourlyData(
            time = testTimes,
            temperature2m = List(4) { 10.0 },
            surfacePressure = List(4) { null },
            pressureMsl = List(4) { 1000.0 }
        )
        val hourlyQnhPoints = buildPressureStormPoints(
            hourly = hourlyQnhOnly,
            altitude = 3000,
            mountain = testMountain,
            current = current,
            apiUtcOffsetSeconds = 0
        )
        assertEquals(qnhExpected, hourlyQnhPoints[1].pressure!!, 0.001)
    }

    @Test
    fun buildPressureStormPointsComputesPressureDropAndAlignsRiskScore() {
        val current = CurrentWeather(
            time = testTimes[0],
            temperature2m = 10.0,
            relativeHumidity2m = 50.0,
            precipitation = 0.0,
            weatherCode = 1,
            windSpeed10m = 0.0,
            windSpeed80m = 0.0,
            windGusts10m = 0.0,
            surfacePressure = 700.0,
            pressureMsl = 1013.25,
            freezingLevelHeight = 4500.0,
            visibility = 10000.0,
            cloudCover = 0.0,
            isDay = 1,
            cape = 0.0
        )
        val hourly = HourlyData(
            time = testTimes,
            temperature2m = List(4) { 10.0 },
            relativeHumidity2m = List(4) { 50.0 },
            precipitationProbability = List(4) { 0 },
            precipitation = List(4) { 0.0 },
            weatherCode = List(4) { 1 },
            windSpeed10m = List(4) { 0.0 },
            windGusts10m = List(4) { 0.0 },
            surfacePressure = listOf(700.0, 699.0, 698.0, 697.0),
            pressureMsl = List(4) { 1013.25 },
            freezingLevelHeight = List(4) { 4500.0 },
            visibility = List(4) { 10000.0 },
            cloudCover = List(4) { 0.0 },
            isDay = List(4) { 1 },
            cape = List(4) { 0.0 }
        )
        val points = buildPressureStormPoints(
            hourly = hourly,
            altitude = 3000,
            mountain = testMountain,
            current = current,
            apiUtcOffsetSeconds = 0
        )
        assertNull(points[0].p3hDrop)
        assertEquals(RiskLevel.SAFE, points[0].riskLevel)
        assertEquals(3.0, points[3].p3hDrop!!, 0.001)
        assertEquals(RiskLevel.DANGER, points[3].riskLevel)
        assertEquals(60, points[3].stormProbability)
    }

    @Test
    fun buildAtmosphereStatsDoesNotInferSnowCoverOrPhaseWithoutHumidity() {
        val daily = DailyData(
            time = listOf("2026-08-15"),
            uvIndexMax = listOf(8.0),
            sunrise = listOf("2026-08-15T05:30"),
            sunset = listOf("2026-08-15T19:30")
        )
        val dryHumidity = CurrentWeather(
            time = testTime,
            temperature2m = -5.0,
            relativeHumidity2m = null,
            precipitation = 5.0,
            weatherCode = 61,
            isDay = 1
        )
        val unknownHumidityStats = buildAtmosphereStats(
            current = dryHumidity,
            hourly = null,
            daily = daily,
            altitude = 3000,
            mountain = testMountain,
            apiUtcOffsetSeconds = 0
        )
        assertNull(unknownHumidityStats.snowfall)
        assertFalse(unknownHumidityStats.uvHint.contains("بازتاب برف"))
        assertEquals(
            61,
            MountaineeringHelper.adjustWeatherCodeForPhase(61, -5.0, null)
        )

        val knownHumidityStats = buildAtmosphereStats(
            current = dryHumidity.copy(relativeHumidity2m = 60.0),
            hourly = null,
            daily = daily,
            altitude = 3000,
            mountain = testMountain,
            apiUtcOffsetSeconds = 0
        )
        assertNull(knownHumidityStats.snowfall)
        assertTrue(knownHumidityStats.uvHint.contains("بازتاب برف"))
    }

    @Test
    fun resolvePressureTrendRiskNeedsTwoReadingsAndDetectsDrop() {
        fun point(pressure: Double?) = HourlyPressureStormPoint(
            hourLabel = "۱۲:۰۰",
            fullTime = "۱۲:۰۰",
            pressure = pressure,
            stormProbability = null,
            cape = null,
            windGusts = null,
            precipProb = null,
            weatherCode = null,
            p3hDrop = null,
            riskLevel = null
        )

        val (singleDelta, singleRisk) = resolvePressureTrendRisk(
            listOf(point(700.0), point(null))
        )
        assertNull(singleDelta)
        assertNull(singleRisk)

        val (fallingDelta, fallingRisk) = resolvePressureTrendRisk(
            listOf(point(700.0), point(null), point(694.0))
        )
        assertEquals(-6.0, fallingDelta!!, 0.001)
        assertEquals(RiskLevel.DANGER, fallingRisk)

        val (risingDelta, risingRisk) = resolvePressureTrendRisk(
            listOf(point(700.0), point(703.0))
        )
        assertEquals(3.0, risingDelta!!, 0.001)
        assertEquals(RiskLevel.SAFE, risingRisk)
    }

    @Test
    fun sharedPressureAndCapeSanitizersKeepInvalidObservationsUnknown() {
        assertNull(MountaineeringHelper.validPressureHpa(null))
        assertNull(MountaineeringHelper.validPressureHpa(100.0))
        assertNull(MountaineeringHelper.validPressureHpa(1100.1))
        assertNull(MountaineeringHelper.validPressureHpa(Double.NaN))
        assertEquals(100.1, MountaineeringHelper.validPressureHpa(100.1)!!, 0.001)
        assertEquals(1100.0, MountaineeringHelper.validPressureHpa(1100.0)!!, 0.001)

        assertNull(MountaineeringHelper.sanitizeCapeOrNull(null))
        assertNull(MountaineeringHelper.sanitizeCapeOrNull(-0.1))
        assertNull(MountaineeringHelper.sanitizeCapeOrNull(Double.NaN))
        assertEquals(0.0, MountaineeringHelper.sanitizeCapeOrNull(0.0)!!, 0.001)
        assertEquals(8000.0, MountaineeringHelper.sanitizeCapeOrNull(9000.0)!!, 0.001)
    }

    @Test
    fun adjustedHourlyCurrentPreservesUnknownWindDirectionAndCorruptPressure() {
        val hourly = HourlyData(
            time = listOf(testTime),
            temperature2m = listOf(10.0),
            windSpeed10m = listOf(12.0),
            windDirection10m = listOf<Double?>(Double.NaN),
            windSpeed80m = listOf(20.0),
            windDirection80m = listOf<Double?>(Double.NaN),
            surfacePressure = listOf<Double?>(5.0),
            pressureMsl = listOf<Double?>(2000.0),
            cape = listOf<Double?>(-1.0)
        )
        val adjusted = MountaineeringHelper.createAdjustedHourlyCurrentForAltitude(
            hourly = hourly,
            hourIdx = 0,
            fallbackTime = testTime,
            mountainAltitude = 3000,
            targetAltitude = 3000,
            mountainName = testMountain.name,
            lat = testMountain.latitude,
            lon = testMountain.longitude,
            apiUtcOffsetSeconds = 0
        )
        assertNull(adjusted.windDirection10m)
        assertNull(adjusted.windDirection80m)
        assertNull(adjusted.surfacePressure)
        assertNull(MountaineeringHelper.sanitizeCapeOrNull(adjusted.cape))
    }

    @Test
    fun buildPressureStormPointsPresentCorruptStepZeroAndLookbackStayUnknown() {
        val current = CurrentWeather(
            time = testTimes[0],
            temperature2m = 10.0,
            relativeHumidity2m = 50.0,
            precipitation = 0.0,
            weatherCode = 1,
            windSpeed10m = 10.0,
            windGusts10m = -5.0,
            surfacePressure = 700.0,
            pressureMsl = null,
            freezingLevelHeight = 99999.0,
            visibility = 10000.0,
            cloudCover = 150.0,
            isDay = 1,
            cape = -5.0
        )
        val hourly = HourlyData(
            time = testTimes,
            temperature2m = listOf(Double.NaN, 10.0, 10.0, 10.0),
            relativeHumidity2m = List(4) { 50.0 },
            precipitationProbability = List(4) { 10 },
            precipitation = List(4) { 0.0 },
            weatherCode = List(4) { 1 },
            windSpeed10m = List(4) { 10.0 },
            windGusts10m = List(4) { 20.0 },
            surfacePressure = List(4) { 700.0 },
            pressureMsl = List(4) { null },
            freezingLevelHeight = List(4) { 4500.0 },
            visibility = List(4) { 10000.0 },
            cloudCover = List(4) { 20.0 },
            isDay = List(4) { 1 },
            cape = List(4) { 900.0 }
        )
        val points = buildPressureStormPoints(
            hourly = hourly,
            altitude = 3000,
            mountain = testMountain,
            current = current,
            apiUtcOffsetSeconds = 0
        )
        assertEquals(4, points.size)
        val first = points[0]
        // Present-but-corrupt current CAPE/gust must stay unknown instead of
        // being masked by valid hourly observations or fabricated from wind.
        assertNull(first.cape)
        assertNull(first.windGusts)
        assertEquals(700.0, first.pressure!!, 0.001)
        // The 3h lookback temperature at index 0 is present-but-corrupt and
        // there is no QNH fallback, so the pressure trend cannot be derived.
        assertNull(points[3].p3hDrop)
    }

    @Test
    fun nullableLightningInputsAndWindDirectionStayUnknownWithoutDefaults() {
        val risk = MountaineeringHelper.calculateLightningRisk(
            cape = 1000.0,
            precipitation = 0.0,
            cloudCover = null,
            freezingLevel = null,
            summitElevation = 4000.0,
            weatherCode = 2
        )
        assertEquals(50, risk)
        // Missing CAPE/precipitation/weather-code contribute nothing instead of
        // being coerced to fabricated values; a known cloud deck still scores.
        assertEquals(
            10,
            MountaineeringHelper.calculateLightningRisk(
                cape = null,
                precipitation = null,
                cloudCover = 90.0,
                freezingLevel = null,
                summitElevation = 4000.0,
                weatherCode = null
            )
        )
        assertEquals(
            0,
            MountaineeringHelper.calculateLightningRisk(
                cape = null,
                precipitation = null,
                cloudCover = null,
                freezingLevel = null,
                summitElevation = 4000.0,
                weatherCode = null
            )
        )
        assertEquals("نامشخص", MountaineeringHelper.getWindDirectionPersian(null))
        assertEquals("نامشخص", MountaineeringHelper.getWindDirectionPersian(Double.NaN))
        assertEquals("شمال", MountaineeringHelper.getWindDirectionPersian(-10.0))
        assertEquals("شمال", MountaineeringHelper.getWindDirectionPersian(350.0))
    }
}
