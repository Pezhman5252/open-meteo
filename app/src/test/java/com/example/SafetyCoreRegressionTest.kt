package com.example

import com.example.data.local.MountainEntity
import com.example.data.remote.CurrentWeather
import com.example.data.remote.DailyData
import com.example.data.remote.HourlyData
import com.example.data.remote.Minutely15Data
import com.example.data.remote.WeatherUnits
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import com.example.ui.screens.CompiledHourlyItem
import com.example.ui.screens.getHourlySafetyReport
import com.example.ui.util.MountaineeringHelper
import com.example.ui.util.SafetyReport
import com.example.ui.util.SafetyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SafetyCoreRegressionTest {

    private fun containsEmoji(text: String): Boolean = text.any { ch ->
        val code = ch.code
        code in 0x1F000..0x1FAFF || code in 0x2600..0x27BF || code == 0xFE0F || code == 0x200D
    }

    private fun hourlySeries(count: Int = 26, snowAt: Map<Int, Double> = emptyMap()): HourlyData {
        val times = (0 until count).map { i ->
            if (i < 24) "2026-08-15T${i.toString().padStart(2, '0')}:00"
            else "2026-08-16T${(i - 24).toString().padStart(2, '0')}:00"
        }
        return HourlyData(
            time = times,
            temperature2m = List(count) { -10.0 },
            relativeHumidity2m = List(count) { 70.0 },
            windSpeed10m = List(count) { 0.0 },
            windSpeed80m = List(count) { 0.0 },
            windGusts10m = List(count) { 0.0 },
            precipitation = List(count) { 0.0 },
            snowfall = List(count) { snowAt[it] ?: 0.0 },
            weatherCode = List(count) { 1 },
            surfacePressure = List(count) { 650.0 },
            freezingLevelHeight = List(count) { 2000.0 },
            visibility = List(count) { 20000.0 },
            cloudCover = List(count) { 10.0 },
            cape = List(count) { 0.0 },
            isDay = List(count) { 1 }
        )
    }

    private fun calmCurrent(
        time: String = "2026-08-15T12:00",
        temperature2m: Double = 5.0,
        windSpeed10m: Double = 0.0,
        windSpeed80m: Double? = 0.0,
        windGusts10m: Double? = 0.0,
        snowfall: Double = 0.0,
        surfacePressure: Double = 700.0,
        cloudCover: Double? = 10.0,
        isDay: Int = 1
    ) = CurrentWeather(
        time = time,
        temperature2m = temperature2m,
        relativeHumidity2m = 50.0,
        windSpeed10m = windSpeed10m,
        windSpeed80m = windSpeed80m,
        windGusts10m = windGusts10m,
        precipitation = 0.0,
        snowfall = snowfall,
        weatherCode = 1,
        surfacePressure = surfacePressure,
        pressureMsl = 1013.25,
        visibility = 20000.0,
        cloudCover = cloudCover,
        cape = 0.0,
        isDay = isDay
    )

    private fun calmHourly(
        times: List<String>,
        wind10: List<Double?> = List(times.size) { 0.0 },
        wind80: List<Double?>? = List(times.size) { 0.0 },
        gust: List<Double?>? = List(times.size) { 0.0 },
        pressure: List<Double?> = List(times.size) { 700.0 }
    ) = HourlyData(
        time = times,
        temperature2m = List(times.size) { 5.0 },
        relativeHumidity2m = List(times.size) { 50.0 },
        windSpeed10m = wind10,
        windSpeed80m = wind80,
        windGusts10m = gust,
        precipitation = List(times.size) { 0.0 },
        snowfall = List(times.size) { 0.0 },
        weatherCode = List(times.size) { 1 },
        surfacePressure = pressure,
        visibility = List(times.size) { 20000.0 },
        cloudCover = List(times.size) { 10.0 },
        cape = List(times.size) { 0.0 },
        isDay = List(times.size) { 1 }
    )

    private fun lightningOnlyReport(lp: Double): SafetyReport {
        val time = "2026-08-15T12:00"
        val current = calmCurrent(time = time)
        val hourly = calmHourly(listOf(time))
        val minutely = Minutely15Data(
            time = listOf(time),
            precipitation = listOf(0.0),
            lightningPotential = listOf(lp),
            cape = listOf(0.0),
            windSpeed10m = listOf(0.0),
            windGusts10m = listOf(0.0),
            weatherCode = listOf(1)
        )
        return MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourly,
            altitudeOverride = 2500,
            hourIndexOverride = 0,
            minutely15 = minutely,
            latitude = 35.7,
            longitude = 51.4
        )
    }

    @Test
    fun minutelyIndexUsesNearestActiveSlotAndVisibilityNeverFabricates() {
        val minutely = Minutely15Data(
            time = listOf("2026-08-15T12:00", "2026-08-15T12:15", "2026-08-15T12:30")
        )
        assertEquals(1, MountaineeringHelper.findActiveMinutelyIndex(minutely, "2026-08-15T12:20"))
        assertEquals(0, MountaineeringHelper.findActiveMinutelyIndex(minutely, "2026-08-15T11:00"))
        assertEquals(2, MountaineeringHelper.findActiveMinutelyIndex(minutely, "2026-08-15T13:00"))
        assertEquals(-1, MountaineeringHelper.findActiveMinutelyIndex(null, "2026-08-15T12:00"))

        assertEquals(4000.0, MountaineeringHelper.resolveVisibilityMeters(-1.0, 4000.0)!!, 0.001)
        assertEquals(500.0, MountaineeringHelper.resolveVisibilityMeters(500.0, 4000.0)!!, 0.001)
        assertEquals(null, MountaineeringHelper.resolveVisibilityMeters(Double.NaN, -1.0))
        assertEquals(null, MountaineeringHelper.resolveVisibilityMeters(null, null))
    }

    @Test
    fun wetBulbPhaseAndRelativeLayerWindFollowSharedContracts() {
        assertTrue(MountaineeringHelper.wetBulbTemp(10.0, 50.0) < 10.0)
        assertTrue(MountaineeringHelper.wetBulbTemp(-5.0, 60.0) < -1.0)

        assertEquals(71, MountaineeringHelper.adjustWeatherCodeForPhase(61, -5.0, 60.0))
        assertEquals(73, MountaineeringHelper.adjustWeatherCodeForPhase(63, -5.0, 60.0))
        assertEquals(61, MountaineeringHelper.adjustWeatherCodeForPhase(71, 10.0, 70.0))
        assertEquals(63, MountaineeringHelper.adjustWeatherCodeForPhase(73, 10.0, 70.0))
        assertEquals(65, MountaineeringHelper.adjustWeatherCodeForPhase(75, 10.0, 70.0))
        assertEquals(95, MountaineeringHelper.adjustWeatherCodeForPhase(95, 10.0, 70.0))
        // Missing/negative-sentinel humidity must keep the explicit WMO code
        // instead of fabricating ultra-dry air, while >100% still clamps.
        assertEquals(61, MountaineeringHelper.adjustWeatherCodeForPhase(61, -5.0, -999.0))
        assertEquals(71, MountaineeringHelper.adjustWeatherCodeForPhase(61, -5.0, 150.0))
        assertNull(MountaineeringHelper.sanitizeHumidityOrNull(-999.0))
        assertEquals(100.0, MountaineeringHelper.sanitizeHumidityOrNull(150.0)!!, 0.001)
        assertEquals(
            MountaineeringHelper.wetBulbTemp(10.0, 50.0),
            MountaineeringHelper.wetBulbTemp(10.0, -999.0),
            0.0001
        )

        assertEquals(30.0, MountaineeringHelper.adjustWindForAltitudeLayer(30.0, 3000.0, 3000.0, 80.0), 0.001)
        assertEquals(0.0, MountaineeringHelper.adjustWindForAltitudeLayer(0.0, 2000.0, 4000.0, 80.0), 0.001)
        val up = MountaineeringHelper.adjustWindForAltitudeLayer(30.0, 3000.0, 4000.0, 80.0)
        val down = MountaineeringHelper.adjustWindForAltitudeLayer(30.0, 4000.0, 3000.0, 80.0)
        assertTrue(up > 30.0)
        assertTrue(down < 30.0)
        assertTrue(up <= 30.0 * 1.8 + 0.001)
        assertTrue(down >= 30.0 * 0.6 - 0.001)

        // The same elevation delta is relative to the reference height (10 m vs 80 m).
        val up10 = MountaineeringHelper.adjustWindForAltitudeLayer(30.0, 3000.0, 3100.0, 10.0)
        val up80 = MountaineeringHelper.adjustWindForAltitudeLayer(30.0, 3000.0, 3100.0, 80.0)
        assertTrue(up10 > up80)
    }

    @Test
    fun confidenceAndLightningPotentialUseSourceBasedBands() {
        assertEquals(90, MountaineeringHelper.resolveMinutelyConfidence(40.0, -105.0).percent)
        assertEquals(80, MountaineeringHelper.resolveMinutelyConfidence(35.7, 51.4).percent)
        assertEquals(60, MountaineeringHelper.resolveMinutelyConfidence(35.7, 51.4, hasMinutelyData = false).percent)
        assertEquals(65, MountaineeringHelper.resolveHourlyFallbackConfidence().percent)
        assertEquals(65, MountaineeringHelper.resolveEnvironmentalConfidence(null, 35.7, 51.4).percent)

        val minutely = Minutely15Data(time = listOf("2026-08-15T12:00"))
        assertEquals(80, MountaineeringHelper.resolveEnvironmentalConfidence(minutely, 35.7, 51.4).percent)
        assertEquals(90, MountaineeringHelper.resolveEnvironmentalConfidence(minutely, 40.0, -105.0).percent)

        assertEquals(RiskLevel.SAFE, RiskPolicy.lightningPotential(Double.NaN))
        assertEquals(RiskLevel.SAFE, RiskPolicy.lightningPotential(9.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.lightningPotential(10.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.lightningPotential(149.9))
        assertEquals(RiskLevel.DANGER, RiskPolicy.lightningPotential(150.0))
    }

    @Test
    fun uvNightFallbackMatchesCurrentWhenHourlyIsDayIsMissing() {
        val daily = DailyData(
            time = listOf("2026-08-15"),
            uvIndexMax = listOf(8.0),
            sunrise = listOf("2026-08-15T05:30"),
            sunset = listOf("2026-08-15T19:30")
        )
        val hourlyMissing = HourlyData(
            time = listOf("2026-08-15T12:00"),
            isDay = listOf<Int?>(null)
        )
        val nightCurrent = CurrentWeather(time = "2026-08-15T12:00", isDay = 0)
        val dayCurrent = CurrentWeather(time = "2026-08-15T12:00", isDay = 1)

        assertEquals(
            0.0,
            MountaineeringHelper.calculateResolvedUvIndex(
                current = nightCurrent,
                hourly = hourlyMissing,
                altitude = 3000,
                daily = daily
            ),
            0.001
        )
        assertTrue(
            MountaineeringHelper.calculateResolvedUvIndex(
                current = dayCurrent,
                hourly = hourlyMissing,
                altitude = 3000,
                daily = daily
            ) > 5.0
        )

        val hourlyDay = HourlyData(time = listOf("2026-08-15T12:00"), isDay = listOf(1))
        assertTrue(
            MountaineeringHelper.calculateResolvedUvIndex(
                current = nightCurrent,
                hourly = hourlyDay,
                altitude = 3000,
                daily = daily
            ) > 5.0
        )
    }

    @Test
    fun nightReportCarriesExplicitNightContractAndFactorText() {
        val current = CurrentWeather(
            time = "2026-08-15T02:00",
            temperature2m = -5.0,
            relativeHumidity2m = 70.0,
            windSpeed10m = 10.0,
            windSpeed80m = 15.0,
            windGusts10m = 20.0,
            visibility = 20000.0,
            cloudCover = 20.0,
            surfacePressure = 680.0,
            isDay = 0
        )
        val hourly = HourlyData(
            time = listOf("2026-08-15T02:00"),
            temperature2m = listOf(-5.0),
            isDay = listOf<Int?>(null)
        )
        val report = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourly,
            altitudeOverride = 3000,
            hourIndexOverride = 0,
            latitude = 35.7,
            longitude = 51.4
        )

        assertTrue(report.isNight)
        assertEquals(0.0, report.uvIndexValue!!, 0.001)
        assertTrue(report.riskAssessmentBasics.any { it.contains("شب") && it.contains("بدون تابش") })
        assertFalse(report.riskAssessmentBasics.any { it.contains("شاخص تابش") })
        assertEquals(65, report.environmentalConfidencePercent)
    }

    @Test
    fun unknownDaytimeUvStaysUnknownInSafetyReport() {
        val current = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = 5.0,
            relativeHumidity2m = 60.0,
            windSpeed10m = 10.0,
            windSpeed80m = 15.0,
            windGusts10m = 20.0,
            surfacePressure = 700.0,
            visibility = 20000.0,
            cloudCover = 20.0,
            weatherCode = 1,
            isDay = 1
        )
        val report = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = null,
            altitudeOverride = 3000,
            hourIndexOverride = 0
        )
        assertFalse(report.isNight)
        assertNull(report.uvIndexValue)
        assertNull(report.capeJKg)
        assertTrue(report.riskAssessmentBasics.any { it.contains("فرابنفش") && it.contains("نامشخص") })
        assertFalse(report.riskAssessmentBasics.any { it.contains("شاخص تابش") })
    }

    @Test
    fun missingCapeStaysNullInsteadOfFabricatingZero() {
        val current = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = 5.0,
            relativeHumidity2m = 60.0,
            windSpeed10m = 10.0,
            windSpeed80m = 15.0,
            windGusts10m = 20.0,
            surfacePressure = 700.0,
            visibility = 20000.0,
            cloudCover = 20.0,
            weatherCode = 1,
            isDay = 1
        )
        val report = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = HourlyData(
                time = listOf("2026-08-15T12:00"),
                cape = listOf<Double?>(null)
            ),
            altitudeOverride = 3000,
            hourIndexOverride = 0
        )
        assertNull(report.capeJKg)
    }

    @Test
    fun apparentTemperatureFallbackSanitizesOutOfRangeHumidity() {
        val current = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = 30.0,
            relativeHumidity2m = 150.0,
            windSpeed10m = 10.0,
            windSpeed80m = 10.0,
            windGusts10m = 10.0,
            surfacePressure = 700.0,
            visibility = 20000.0,
            cloudCover = 10.0,
            weatherCode = 1,
            isDay = 1
        )
        val report = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = null,
            altitudeOverride = 3000,
            hourIndexOverride = 0
        )
        // 150% RH clamps to 100% => heat index ~38.0°C instead of ~45°C.
        assertTrue(
            report.riskAssessmentBasics.any {
                it.contains("حس دمایی بدن حدود") && it.contains("۳۸.۰")
            }
        )
    }

    @Test
    fun unknownVisibilityStaysUnknownAndFallsBackToHourlySlot() {
        val current = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = -2.0,
            relativeHumidity2m = 60.0,
            windSpeed10m = 5.0,
            windSpeed80m = 8.0,
            windGusts10m = 10.0,
            cloudCover = null,
            visibility = null,
            surfacePressure = 700.0,
            isDay = 1
        )
        val hourlyNoVisibility = HourlyData(
            time = listOf("2026-08-15T12:00"),
            temperature2m = listOf(-2.0),
            visibility = listOf(null),
            isDay = listOf(1)
        )
        val reportUnknown = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourlyNoVisibility,
            altitudeOverride = 2500,
            hourIndexOverride = 0
        )
        assertEquals(-1.0, reportUnknown.visibilityMeters, 0.001)
        assertTrue(reportUnknown.riskAssessmentBasics.any { it.contains("دید افقی") && it.contains("نامشخص") })

        val hourlyWithVisibility = hourlyNoVisibility.copy(visibility = listOf(4000.0))
        val reportFallback = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourlyWithVisibility,
            altitudeOverride = 2500,
            hourIndexOverride = 0
        )
        assertEquals(4000.0, reportFallback.visibilityMeters, 0.001)
    }

    @Test
    fun twentyFourHourSnowWindowIsInclusiveOfTargetHourAndExcludesOlderSlot() {
        val current = CurrentWeather(
            time = "2026-08-16T01:00",
            temperature2m = -10.0,
            relativeHumidity2m = 70.0,
            windSpeed10m = 0.0,
            windSpeed80m = 0.0,
            windGusts10m = 0.0,
            snowfall = 0.0,
            snowDepth = 0.0,
            weatherCode = 1,
            surfacePressure = 650.0,
            freezingLevelHeight = 2000.0,
            visibility = 20000.0,
            cloudCover = 10.0,
            cape = 0.0,
            isDay = 1
        )
        val inWindow = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourlySeries(snowAt = mapOf(2 to 10.0)),
            altitudeOverride = 3500,
            hourIndexOverride = 25,
            slopeAngle = 0.0,
            aspect = "N"
        )
        val outOfWindow = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourlySeries(snowAt = mapOf(1 to 10.0)),
            altitudeOverride = 3500,
            hourIndexOverride = 25,
            slopeAngle = 0.0,
            aspect = "N"
        )
        assertTrue(
            "Snow at targetIdx-23 must remain inside the 24h window",
            inWindow.avalancheRisk > outOfWindow.avalancheRisk
        )
    }

    @Test
    fun structuredLevelsMatchGeneratedHazardsAndRecommendationsWithoutEmoji() {
        val current = CurrentWeather(
            time = "2026-08-13T12:00",
            temperature2m = -4.0,
            relativeHumidity2m = 95.0,
            windSpeed10m = 32.0,
            windSpeed80m = 40.0,
            windGusts10m = 45.0,
            visibility = 250.0,
            weatherCode = 45,
            cloudCover = 100.0,
            cloudCoverLow = 95.0,
            surfacePressure = 680.0,
            isDay = 1
        )
        val hourly = HourlyData(
            time = listOf("2026-08-13T12:00", "2026-08-13T13:00", "2026-08-13T14:00"),
            temperature2m = listOf(-4.0, -4.0, -4.0),
            relativeHumidity2m = listOf(95.0, 95.0, 95.0),
            windSpeed10m = listOf(32.0, 32.0, 32.0),
            windSpeed80m = listOf(40.0, 40.0, 40.0),
            windGusts10m = listOf(45.0, 45.0, 45.0),
            visibility = listOf(250.0, 250.0, 250.0),
            cloudCover = listOf(100.0, 100.0, 100.0),
            cloudCoverLow = listOf(95.0, 95.0, 95.0),
            surfacePressure = listOf(680.0, 680.0, 680.0),
            weatherCode = listOf(45, 45, 45),
            precipitation = listOf(0.0, 0.0, 0.0),
            snowfall = listOf(0.0, 0.0, 0.0),
            cape = listOf(0.0, 0.0, 0.0),
            isDay = listOf(1, 1, 1)
        )
        val report = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourly,
            altitudeOverride = 3200,
            hourIndexOverride = 0
        )

        assertEquals(report.environmentalHazards.size, report.environmentalHazardLevels.size)
        assertEquals(report.climbingRecommendations.size, report.climbingRecommendationLevels.size)
        val synergyIndex = report.environmentalHazards.indexOfFirst { it.contains("ترکیب پرخطر باد و وایت‌اوت") }
        assertTrue(synergyIndex >= 0)
        assertEquals(RiskLevel.DANGER, report.environmentalHazardLevels[synergyIndex])
        assertTrue(report.escapeTacticalSteps.isNotEmpty())
        assertTrue(report.escapeScenarioTitle.isNotBlank())

        val visibleTexts = report.environmentalHazards +
            report.climbingRecommendations +
            report.riskAssessmentBasics +
            report.escapeTacticalSteps +
            listOf(
                report.escapeScenarioTitle,
                report.escapeReason,
                report.minutelyLightningTrend,
                report.minutelyPrecipitationIntensity,
                report.minutelySourceWarning ?: ""
            )
        assertTrue("Rendered safety text must not contain emoji markers", visibleTexts.none(::containsEmoji))
    }

    @Test
    fun stripMarkersAvalancheLevelsAndRimeWordingAreCentralized() {
        assertEquals("هشدار باد", MountaineeringHelper.stripLeadingEmojiMarkers("\u26A0\uFE0F هشدار باد"))
        assertEquals("شرایط پایدار", MountaineeringHelper.stripLeadingEmojiMarkers("\u2705 شرایط پایدار"))
        assertEquals("۱. گام اول", MountaineeringHelper.stripLeadingEmojiMarkers("۱. گام اول"))

        assertEquals(1, MountaineeringHelper.avalancheDangerLevel(0))
        assertEquals(1, MountaineeringHelper.avalancheDangerLevel(20))
        assertEquals(2, MountaineeringHelper.avalancheDangerLevel(21))
        assertEquals(3, MountaineeringHelper.avalancheDangerLevel(41))
        assertEquals(4, MountaineeringHelper.avalancheDangerLevel(61))
        assertEquals(5, MountaineeringHelper.avalancheDangerLevel(81))
        assertEquals(5, MountaineeringHelper.avalancheDangerLevel(100))

        val rime = MountaineeringHelper.getWeatherCodeDescriptionPersian(45)
        assertTrue(rime.contains("Rime"))
        assertTrue(rime.contains("یخ‌نشانی"))
        assertFalse(rime.contains("پدیده rime"))
    }

    @Test
    fun highAltitude4500mUsesAccurateHypoxiaWording() {
        val current = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = -10.0,
            relativeHumidity2m = 50.0,
            windSpeed10m = 5.0,
            windSpeed80m = 8.0,
            windGusts10m = 10.0,
            cloudCover = 10.0,
            visibility = 20000.0,
            isDay = 1
        )
        val report = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = null,
            altitudeOverride = 4500
        )
        assertTrue(report.environmentalHazards.any { it.contains("ارتفاع بسیار بالا") })
        assertFalse(report.environmentalHazards.any { it.contains("زون مرگ") })
    }

    @Test
    fun unitNormalizationMatchesMetricCompositeReport() {
        val imperialCurrent = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = 23.0, // -5°C
            relativeHumidity2m = 70.0,
            apparentTemperature = 14.0, // -10°C
            windSpeed10m = 62.1371, // 100 km/h
            windGusts10m = 74.5645, // 120 km/h
            precipitation = 0.2, // 5.08 mm
            snowfall = 1.0, // 2.54 cm
            weatherCode = 73,
            surfacePressure = 700.0,
            pressureMsl = 1013.25,
            freezingLevelHeight = 3000.0,
            visibility = 500.0,
            cloudCover = 90.0,
            snowDepth = 0.4, // 40 cm
            isDay = 1
        )
        val metricCurrent = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = -5.0,
            relativeHumidity2m = 70.0,
            apparentTemperature = -10.0,
            windSpeed10m = 100.0,
            windGusts10m = 120.0,
            precipitation = 5.08,
            snowfall = 2.54,
            weatherCode = 73,
            surfacePressure = 700.0,
            pressureMsl = 1013.25,
            freezingLevelHeight = 3000.0,
            visibility = 500.0,
            cloudCover = 90.0,
            snowDepth = 0.4,
            isDay = 1
        )
        val imperialUnits = WeatherUnits(
            temperature2m = "°F",
            apparentTemperature = "°F",
            windSpeed10m = "mph",
            windGusts10m = "mph",
            precipitation = "inch",
            snowfall = "inch"
        )
        val imperial = MountaineeringHelper.evaluateSafety(
            current = imperialCurrent,
            hourly = null,
            altitudeOverride = 3000,
            units = imperialUnits
        )
        val metric = MountaineeringHelper.evaluateSafety(
            current = metricCurrent,
            hourly = null,
            altitudeOverride = 3000,
            units = WeatherUnits()
        )

        assertEquals(metric.status, imperial.status)
        assertEquals(metric.riskScore.toDouble(), imperial.riskScore.toDouble(), 2.0)
        assertEquals(metric.windSpeedKmH, imperial.windSpeedKmH, 0.2)
        assertEquals(metric.windChillC, imperial.windChillC, 0.2)
        assertEquals(metric.visibilityMeters, imperial.visibilityMeters, 0.001)
        assertEquals(SafetyStatus.RED, imperial.status)
    }

    @Test
    fun temperatureConversionAndCloudSanitizationFollowContracts() {
        assertEquals(26.67, MountaineeringHelper.normalizeTemperature(80.0, "°F"), 0.02)
        // 212°F converts to 100°C before the shared -90..60°C clamp.
        assertEquals(60.0, MountaineeringHelper.normalizeTemperature(212.0, "°F"), 0.02)
        assertEquals(-40.0, MountaineeringHelper.normalizeTemperature(-40.0, "°F"), 0.02)
        assertEquals(-7.0, MountaineeringHelper.normalizeTemperature(null, "°F", -7.0), 0.001)
        assertEquals(-8.0, MountaineeringHelper.normalizeTemperature(Double.NaN, "°F", -8.0), 0.001)
        assertEquals(
            -9.0,
            MountaineeringHelper.normalizeTemperature(Double.POSITIVE_INFINITY, "°F", -9.0),
            0.001
        )
        assertEquals(60.0, MountaineeringHelper.normalizeTemperature(300.0, "°F"), 0.001)
        assertEquals(-90.0, MountaineeringHelper.normalizeTemperature(-500.0, "°C"), 0.001)

        assertNull(MountaineeringHelper.sanitizeCloudCover(null))
        assertNull(MountaineeringHelper.sanitizeCloudCover(Double.NaN))
        assertNull(MountaineeringHelper.sanitizeCloudCover(Double.POSITIVE_INFINITY))
        assertNull(MountaineeringHelper.sanitizeCloudCover(-0.1))
        assertNull(MountaineeringHelper.sanitizeCloudCover(-1.0))
        assertEquals(0.0, MountaineeringHelper.sanitizeCloudCover(0.0)!!, 0.001)
        assertEquals(42.5, MountaineeringHelper.sanitizeCloudCover(42.5)!!, 0.001)
        assertEquals(100.0, MountaineeringHelper.sanitizeCloudCover(140.0)!!, 0.001)

        val unknownCloud = MountaineeringHelper.evaluateSafety(
            current = calmCurrent(cloudCover = -1.0),
            hourly = null,
            altitudeOverride = 3000
        )
        assertTrue(
            unknownCloud.riskAssessmentBasics.any { it.contains("پوشش ابر اتمسفر نامشخص") }
        )
    }

    @Test
    fun lightningPotentialUsesCentralBandsAndCarriesValueInCopy() {
        val danger = lightningOnlyReport(160.0)
        assertEquals(75, danger.lightningRisk)
        assertTrue(
            danger.environmentalHazards.any {
                it.contains("ناپایداری همرفتی یا پتانسیل بالای تخلیه الکتریکی") &&
                    it.contains("پتانسیل صاعقه ۱۶۰ J/kg")
            }
        )

        val caution = lightningOnlyReport(25.0)
        assertEquals(35, caution.lightningRisk)
        assertTrue(
            caution.environmentalHazards.any {
                it.contains("پتانسیل صاعقه موضعی") && it.contains("پتانسیل صاعقه ۲۵ J/kg")
            }
        )

        val safe = lightningOnlyReport(5.0)
        assertEquals(0, safe.lightningRisk)
        assertFalse(safe.environmentalHazards.any { it.contains("پتانسیل صاعقه") })
    }

    @Test
    fun windRiskScoreAnchorsAndDelegationMatchCentralPolicy() {
        assertEquals(0, RiskPolicy.windRiskScore(25.0, 0.0, 3800))
        assertEquals(0, RiskPolicy.windRiskScore(25.0, 35.0, 3800))
        assertEquals(60, RiskPolicy.windRiskScore(35.0, 0.0, 3800))
        assertTrue(RiskPolicy.windRiskScore(60.0, 80.0, 3800) >= 70)
        assertTrue(RiskPolicy.windRiskScore(60.0, 80.0, 3800) >= 90)
        assertEquals(100, RiskPolicy.windRiskScore(200.0, 250.0, 3800))
        assertEquals(0, RiskPolicy.windRiskScore(0.0, 0.0, 3800))
        assertEquals(0, RiskPolicy.windRiskScore(Double.NaN, Double.NaN, 3800))
        assertEquals(0, RiskPolicy.windRiskScore(30.0, 0.0, 3000))
        assertEquals(60, RiskPolicy.windRiskScore(45.0, 0.0, 3000))

        val samples = listOf(
            Triple(25.0, 35.0, 3800),
            Triple(60.0, 80.0, 3800),
            Triple(45.0, 20.0, 3000),
            Triple(15.0, 70.0, 1500)
        )
        for ((speed, gust, altitude) in samples) {
            assertEquals(
                RiskPolicy.windRiskScore(speed, gust, altitude),
                MountaineeringHelper.calculateWindRisk(speed, gust, altitude)
            )
        }
    }

    @Test
    fun adjustedCurrentWeatherIsUnitInvariantAcrossAltitudeConversion() {
        val metricCurrent = CurrentWeather(
            time = "2026-08-15T12:00",
            temperature2m = 5.0,
            relativeHumidity2m = 60.0,
            apparentTemperature = null,
            precipitation = 2.4,
            weatherCode = 61,
            windSpeed10m = 30.0,
            windDirection10m = 270.0,
            surfacePressure = 700.0,
            pressureMsl = 1013.25,
            freezingLevelHeight = 3000.0,
            windGusts10m = null,
            visibility = 5000.0,
            cloudCover = 45.0,
            cape = 150.0,
            isDay = 1
        )
        val imperialUnits = WeatherUnits(
            temperature2m = "°F",
            apparentTemperature = "°F",
            windSpeed10m = "mph",
            windSpeed80m = "mph",
            windGusts10m = "mph",
            precipitation = "inch",
            snowfall = "inch"
        )
        val imperialCurrent = metricCurrent.copy(
            temperature2m = 5.0 * 9.0 / 5.0 + 32.0,
            precipitation = 2.4 / 25.4,
            windSpeed10m = 30.0 / 1.60934
        )

        fun adjust(cur: CurrentWeather, units: WeatherUnits) =
            MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
                cur = cur,
                hourly = null,
                mountainAltitude = 3000,
                targetAltitude = 4000,
                mountainName = "Test Peak",
                lat = 35.7,
                lon = 51.4,
                apiUtcOffsetSeconds = 12600,
                units = units
            )

        val metric = adjust(metricCurrent, WeatherUnits())
        val imperial = adjust(imperialCurrent, imperialUnits)
        fun fToC(f: Double) = (f - 32.0) * 5.0 / 9.0
        fun mphToKmh(v: Double) = v * 1.60934

        assertEquals(metric.temperature2m, fToC(imperial.temperature2m), 0.01)
        assertEquals(
            metric.apparentTemperature!!,
            fToC(imperial.apparentTemperature!!),
            0.01
        )
        assertEquals(metric.dewPoint2m!!, fToC(imperial.dewPoint2m!!), 0.01)
        assertEquals(metric.windSpeed10m, mphToKmh(imperial.windSpeed10m), 0.01)
        assertEquals(metric.windSpeed80m!!, mphToKmh(imperial.windSpeed80m!!), 0.01)
        assertEquals(metric.windGusts10m!!, mphToKmh(imperial.windGusts10m!!), 0.01)
        assertEquals(metric.surfacePressure!!, imperial.surfacePressure!!, 0.01)
        assertEquals(metric.visibility!!, imperial.visibility!!, 0.001)
        assertEquals(metric.cloudCover!!, imperial.cloudCover!!, 0.001)
        assertEquals(metric.weatherCode, imperial.weatherCode)
        assertEquals(71, metric.weatherCode)
    }

    @Test
    fun inverseUnitHelpersRoundTripSourceAndMetricValues() {
        assertEquals(5.0, MountaineeringHelper.temperatureFromC(5.0, "°C"), 1e-9)
        assertEquals(41.0, MountaineeringHelper.temperatureFromC(5.0, "°F"), 1e-9)
        assertEquals(
            5.0,
            MountaineeringHelper.normalizeTemperature(
                MountaineeringHelper.temperatureFromC(5.0, "°F"),
                "°F"
            ),
            1e-6
        )

        val windUnits = listOf("km/h", "m/s", "mph", "kn")
        for (unit in windUnits) {
            assertEquals(
                45.0,
                MountaineeringHelper.normalizeWindSpeed(
                    MountaineeringHelper.windSpeedFromKmh(45.0, unit),
                    unit
                ),
                1e-6
            )
        }

        assertEquals(2.0, MountaineeringHelper.precipitationFromMm(50.8, "inch"), 1e-6)
        assertEquals(
            50.8,
            MountaineeringHelper.normalizePrecipitation(
                MountaineeringHelper.precipitationFromMm(50.8, "inch"),
                "inch"
            ),
            1e-6
        )
        for (unit in listOf("cm", "mm", "m", "inch")) {
            assertEquals(
                2.5,
                MountaineeringHelper.normalizeSnowfallCm(
                    MountaineeringHelper.snowfallFromCm(2.5, unit),
                    unit
                ),
                1e-6
            )
        }
    }

    @Test
    fun adjustedHourlyCurrentIsUnitInvariantAcrossAltitudeConversion() {
        val times = listOf("2026-08-15T12:00", "2026-08-15T13:00", "2026-08-15T14:00")
        val metricHourly = HourlyData(
            time = times,
            temperature2m = listOf(2.0, -3.0, -5.0),
            relativeHumidity2m = listOf(60.0, 72.0, 80.0),
            precipitation = listOf(0.0, 4.2, 1.0),
            snowfall = listOf(0.0, 2.5, 0.8),
            weatherCode = listOf(3, 73, 71),
            windSpeed10m = listOf(15.0, 32.0, 20.0),
            windDirection10m = listOf(250.0, 260.0, 270.0),
            windSpeed80m = listOf(22.0, 46.0, 28.0),
            windDirection80m = listOf(255.0, 265.0, 275.0),
            surfacePressure = listOf(690.0, 686.0, 684.0),
            pressureMsl = listOf(1013.25, 1012.8, 1012.5),
            freezingLevelHeight = listOf(2400.0, 2200.0, 2100.0),
            windGusts10m = listOf(25.0, 58.0, 34.0),
            visibility = listOf(8000.0, 1200.0, 3000.0),
            cloudCover = listOf(50.0, 85.0, 70.0),
            isDay = listOf(1, 1, 0),
            cape = listOf(0.0, 120.0, 20.0),
            soilTemperature0cm = listOf(1.0, -2.0, -4.0),
            cloudCoverLow = listOf(20.0, 60.0, 40.0),
            cloudCoverMid = listOf(30.0, 70.0, 50.0),
            cloudCoverHigh = listOf(40.0, 80.0, 60.0)
        )
        val imperialUnits = WeatherUnits(
            temperature2m = "°F",
            apparentTemperature = "°F",
            windSpeed10m = "mph",
            windSpeed80m = "mph",
            windGusts10m = "mph",
            precipitation = "inch",
            snowfall = "inch"
        )
        fun cToF(c: Double) = c * 9.0 / 5.0 + 32.0
        fun kmhToMph(v: Double) = v / 1.60934
        val imperialHourly = metricHourly.copy(
            temperature2m = metricHourly.temperature2m.map { it?.let(::cToF) },
            precipitation = metricHourly.precipitation?.map { it?.div(25.4) },
            snowfall = metricHourly.snowfall?.map { it?.div(2.54) },
            windSpeed10m = metricHourly.windSpeed10m?.map { it?.let(::kmhToMph) },
            windSpeed80m = metricHourly.windSpeed80m?.map { it?.let(::kmhToMph) },
            windGusts10m = metricHourly.windGusts10m?.map { it?.let(::kmhToMph) },
            soilTemperature0cm = metricHourly.soilTemperature0cm?.map { it?.let(::cToF) }
        )

        val mountain = MountainEntity(
            name = "Test Peak",
            persianName = "قله آزمون",
            province = "Tehran",
            persianProvince = "تهران",
            latitude = 35.7,
            longitude = 51.4,
            altitude = 3000
        )
        fun adjusted(hourly: HourlyData, units: WeatherUnits) =
            MountaineeringHelper.createAdjustedHourlyCurrentForAltitude(
                hourly = hourly,
                hourIdx = 1,
                fallbackTime = times[1],
                mountainAltitude = mountain.altitude,
                targetAltitude = 3600,
                mountainName = mountain.name,
                lat = mountain.latitude,
                lon = mountain.longitude,
                apiUtcOffsetSeconds = 12600,
                units = units
            )

        val metric = adjusted(metricHourly, WeatherUnits())
        val imperial = adjusted(imperialHourly, imperialUnits)

        assertEquals(
            metric.temperature2m,
            MountaineeringHelper.normalizeTemperature(imperial.temperature2m, "°F"),
            0.05
        )
        assertEquals(
            metric.apparentTemperature!!,
            MountaineeringHelper.normalizeTemperature(imperial.apparentTemperature!!, "°F"),
            0.05
        )
        assertEquals(
            metric.windSpeed10m,
            MountaineeringHelper.normalizeWindSpeed(imperial.windSpeed10m, "mph"),
            0.05
        )
        assertEquals(
            metric.windSpeed80m!!,
            MountaineeringHelper.normalizeWindSpeed(imperial.windSpeed80m!!, "mph"),
            0.05
        )
        assertEquals(
            metric.windGusts10m!!,
            MountaineeringHelper.normalizeWindSpeed(imperial.windGusts10m!!, "mph"),
            0.05
        )
        assertEquals(
            metric.precipitation!!,
            MountaineeringHelper.normalizePrecipitation(imperial.precipitation!!, "inch"),
            0.01
        )
        assertEquals(
            metric.snowfall!!,
            MountaineeringHelper.normalizeSnowfallCm(imperial.snowfall!!, "inch"),
            0.01
        )
        assertEquals(metric.surfacePressure!!, imperial.surfacePressure!!, 0.05)
        assertEquals(metric.weatherCode, imperial.weatherCode)
        assertEquals(metric.snowDepth, imperial.snowDepth)
        assertEquals(
            MountaineeringHelper.normalizeTemperature(metric.soilTemperature0cm!!, "°C"),
            MountaineeringHelper.normalizeTemperature(imperial.soilTemperature0cm!!, "°F"),
            0.05
        )

        val metricReport = MountaineeringHelper.evaluateSafety(
            current = metric,
            hourly = metricHourly,
            altitudeOverride = 3600,
            hourIndexOverride = 1,
            units = WeatherUnits()
        )
        val imperialReport = MountaineeringHelper.evaluateSafety(
            current = imperial,
            hourly = imperialHourly,
            altitudeOverride = 3600,
            hourIndexOverride = 1,
            units = imperialUnits
        )
        assertEquals(metricReport.status, imperialReport.status)
        assertTrue(kotlin.math.abs(metricReport.riskScore - imperialReport.riskScore) <= 2)
        assertEquals(metricReport.windSpeedKmH, imperialReport.windSpeedKmH, 0.3)
        assertEquals(metricReport.visibilityMeters, imperialReport.visibilityMeters, 0.001)
    }

    @Test
    fun adjustedHourlyCurrentUsesItsOwnHourForVisibilityAndCloudFallbacks() {
        val offsetSeconds = 12600
        val baseLocal = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC)
            .plusSeconds(offsetSeconds.toLong())
            .withMinute(0)
            .withSecond(0)
            .withNano(0)
        val times = (0..3).map { offset ->
            baseLocal.plusHours(offset.toLong()).format(
                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
            )
        }
        // Index 0 is the real-time current slot (matched by findHourlyIndexForCurrent);
        // target slot 2 has unknown visibility/cloud cover and must not borrow index 0.
        val hourly = HourlyData(
            time = times,
            temperature2m = listOf(5.0, 4.0, -2.0, -3.0),
            visibility = listOf(1000.0, null, null, 4000.0),
            cloudCover = listOf(10.0, 20.0, null, 60.0)
        )
        val future = MountaineeringHelper.createAdjustedHourlyCurrentForAltitude(
            hourly = hourly,
            hourIdx = 2,
            fallbackTime = times[2],
            mountainAltitude = 3000,
            targetAltitude = 3600,
            mountainName = "Test Peak",
            lat = 35.7,
            lon = 51.4,
            apiUtcOffsetSeconds = offsetSeconds,
            units = WeatherUnits()
        )
        assertNull(future.visibility)
        assertNull(future.cloudCover)
        assertEquals(times[2], future.time)
    }

    @Test
    fun hourlySafetyReportIsUnitInvariantForImperialResponses() {
        val times = listOf("2026-08-15T12:00", "2026-08-15T13:00", "2026-08-15T14:00")
        val metricHourly = HourlyData(
            time = times,
            temperature2m = listOf(2.0, -2.0, -4.0),
            relativeHumidity2m = listOf(65.0, 75.0, 80.0),
            precipitation = listOf(0.0, 5.0, 0.5),
            snowfall = listOf(0.0, 3.0, 0.4),
            weatherCode = listOf(3, 73, 71),
            windSpeed10m = listOf(20.0, 38.0, 24.0),
            windSpeed80m = listOf(30.0, 58.0, 36.0),
            windGusts10m = listOf(35.0, 72.0, 42.0),
            surfacePressure = listOf(680.0, 676.0, 674.0),
            pressureMsl = listOf(1013.25, 1012.5, 1012.0),
            freezingLevelHeight = listOf(2300.0, 2100.0, 2000.0),
            visibility = listOf(6000.0, 800.0, 2500.0),
            cloudCover = listOf(60.0, 90.0, 80.0),
            cape = listOf(0.0, 300.0, 50.0),
            isDay = listOf(1, 1, 0)
        )
        val imperialUnits = WeatherUnits(
            temperature2m = "°F",
            apparentTemperature = "°F",
            windSpeed10m = "mph",
            windSpeed80m = "mph",
            windGusts10m = "mph",
            precipitation = "inch",
            snowfall = "inch"
        )
        fun cToF(c: Double) = c * 9.0 / 5.0 + 32.0
        fun kmhToMph(v: Double) = v / 1.60934
        val imperialHourly = metricHourly.copy(
            temperature2m = metricHourly.temperature2m.map { it?.let(::cToF) },
            precipitation = metricHourly.precipitation?.map { it?.div(25.4) },
            snowfall = metricHourly.snowfall?.map { it?.div(2.54) },
            windSpeed10m = metricHourly.windSpeed10m?.map { it?.let(::kmhToMph) },
            windSpeed80m = metricHourly.windSpeed80m?.map { it?.let(::kmhToMph) },
            windGusts10m = metricHourly.windGusts10m?.map { it?.let(::kmhToMph) }
        )
        val mountain = MountainEntity(
            name = "Test Peak",
            persianName = "قله آزمون",
            province = "Tehran",
            persianProvince = "تهران",
            latitude = 35.7,
            longitude = 51.4,
            altitude = 3000
        )
        // CompiledHourlyItem values are always metric (altitude/lapse adjusted)
        // regardless of the API response units.
        val item = CompiledHourlyItem(
            id = times[1],
            index = 1,
            hourPersian = "۱۳:۰۰",
            weatherCode = 73,
            tempVal = -5.6,
            tempPersian = "-۵.۶",
            apparentTempVal = -13.0,
            apparentTempPersian = "-۱۳.۰",
            relativeHumidityVal = 75,
            relativeHumidityPersian = "۷۵",
            windSpeedVal = 74.0,
            windSpeedPersian = "۷۴",
            windSpeed10mVal = 44.0,
            windGustsVal = 92.0,
            windGustsPersian = "۹۲",
            prob = 80,
            probPersian = "۸۰",
            precipitationMm = 5.0,
            precipitationPersian = "۵.۰",
            cloudCoverVal = 90,
            cloudCoverPersian = "۹۰",
            visibilityMeters = 800.0,
            visibilityPersian = "۰.۸",
            freezingLevelMeters = 2100.0,
            freezingLevelPersian = "۲۱۰۰",
            uvIndexVal = 1.5,
            uvIndexPersian = "۱.۵",
            pressureVal = 640.0,
            pressurePersian = "۶۴۰",
            isDay = 1
        )

        val metricReport = getHourlySafetyReport(
            item = item,
            hourly = metricHourly,
            altitude = 3600,
            mountain = mountain,
            offsetHours = 3.5,
            units = WeatherUnits()
        )
        val imperialReport = getHourlySafetyReport(
            item = item,
            hourly = imperialHourly,
            altitude = 3600,
            mountain = mountain,
            offsetHours = 3.5,
            units = imperialUnits
        )

        assertEquals(metricReport.status, imperialReport.status)
        assertEquals(metricReport.advice, imperialReport.advice)
        assertEquals(metricReport.riskLevel, imperialReport.riskLevel)
        assertEquals(metricReport.risks, imperialReport.risks)
        assertEquals(metricReport.message, imperialReport.message)
        assertEquals(RiskLevel.DANGER, metricReport.riskLevel)
    }

    @Test
    fun minutelySustainedWindUses80mThresholdAndEscapeStepZeroIs15Min() {
        val time = "2026-08-15T12:00"
        val minutely = Minutely15Data(
            time = listOf(time),
            precipitation = listOf(0.0),
            cape = listOf(0.0),
            windSpeed10m = listOf(40.0),
            windGusts10m = listOf(40.0),
            weatherCode = listOf(1)
        )
        val hourly = calmHourly(listOf(time))
        val current = calmCurrent(time = time)

        val minutelyRisk = MountaineeringHelper.analyzeMinutely15Risk(
            minutely15 = minutely,
            altitude = 3000,
            currentTime = time,
            hourly = hourly,
            hourlyIndex = 0,
            overallStatus = SafetyStatus.GREEN,
            maxIndividualRisk = 0
        )
        assertEquals("بسیار بالا", minutelyRisk.immediateRiskLevel)

        val escape = MountaineeringHelper.calculateEscapeStrategy(
            current = current,
            hourly = hourly,
            hourlyIndex = 0,
            minutely15 = minutely,
            currentElevation = 3000.0,
            summitElevation = 3000.0,
            baseElevation = 1500.0
        )
        assertEquals("GALE_WIND", escape.primaryScenario)
        assertEquals(15, escape.timeToImpactMinutes)
    }

    @Test
    fun hourlyWindAndGustFallbacksUseVerticalPowerProfile() {
        val times = listOf(
            "2026-08-15T12:00",
            "2026-08-15T13:00",
            "2026-08-15T14:00",
            "2026-08-15T15:00"
        )
        val current = calmCurrent(time = times.first())
        val wind80From10 = MountaineeringHelper.adjustWindWithAltitude(40.0, 10.0, 80.0)
        assertTrue(wind80From10 > 45.0)

        val hourly10Only = calmHourly(
            times = times,
            wind10 = listOf(40.0, 0.0, 0.0, 0.0),
            wind80 = listOf(null, null, null, null),
            gust = listOf(40.0, 0.0, 0.0, 0.0)
        )
        val hourly80Only = calmHourly(
            times = times,
            wind10 = listOf(null, null, null, null),
            wind80 = listOf(wind80From10, 0.0, 0.0, 0.0),
            gust = listOf(40.0, 0.0, 0.0, 0.0)
        )
        val escape10 = MountaineeringHelper.calculateEscapeStrategy(
            current, hourly10Only, 0, null, 3000.0, 3000.0, 1500.0
        )
        val escape80 = MountaineeringHelper.calculateEscapeStrategy(
            current, hourly80Only, 0, null, 3000.0, 3000.0, 1500.0
        )
        assertEquals("GALE_WIND", escape10.primaryScenario)
        assertEquals(15, escape10.timeToImpactMinutes)
        assertEquals(escape10.primaryScenario, escape80.primaryScenario)
        assertEquals(escape10.timeToImpactMinutes, escape80.timeToImpactMinutes)

        // 10m-only current wind is lifted to 80m for the report.
        val lifted = MountaineeringHelper.evaluateSafety(
            current = calmCurrent(
                windSpeed10m = 40.0,
                windSpeed80m = null,
                windGusts10m = 40.0
            ),
            hourly = null,
            altitudeOverride = 3000
        )
        assertEquals(wind80From10, lifted.windSpeedKmH, 0.01)

        // 80m-only current wind with missing gust derives 10m wind vertically,
        // then applies the CAPE gust factor (40 * 1.35 = 54), not 80m * 1.35.
        val gustFallback = MountaineeringHelper.evaluateSafety(
            current = calmCurrent(
                windSpeed10m = 0.0,
                windSpeed80m = wind80From10,
                windGusts10m = null
            ),
            hourly = null,
            altitudeOverride = 3000
        )
        assertEquals(wind80From10, gustFallback.windSpeedKmH, 0.01)
        assertTrue(
            gustFallback.riskAssessmentBasics.any { it.contains("تندبادهای لحظه‌ای: ۵۴") }
        )
    }

    @Test
    fun escapeWindowIncludesThirdHourAndPressureDropUsesFullWindow() {
        val times = listOf(
            "2026-08-15T12:00",
            "2026-08-15T13:00",
            "2026-08-15T14:00",
            "2026-08-15T15:00"
        )
        val current = calmCurrent(time = times.first())
        val base = calmHourly(times)

        val lateWind = base.copy(
            windSpeed10m = listOf(0.0, 0.0, 0.0, 40.0),
            windSpeed80m = listOf(null, null, null, null),
            windGusts10m = listOf(0.0, 0.0, 0.0, 40.0)
        )
        val lateEscape = MountaineeringHelper.calculateEscapeStrategy(
            current, lateWind, 0, null, 3000.0, 3000.0, 1500.0
        )
        assertEquals("GALE_WIND", lateEscape.primaryScenario)
        assertEquals(180, lateEscape.timeToImpactMinutes)

        val pressureDrop = base.copy(
            surfacePressure = listOf(700.0, 700.0, 700.0, 697.0)
        )
        val pressureEscape = MountaineeringHelper.calculateEscapeStrategy(
            current, pressureDrop, 0, null, 3000.0, 3000.0, 1500.0
        )
        assertEquals("DESCEND_IMMEDIATELY", pressureEscape.action)
        assertEquals(180, pressureEscape.timeToImpactMinutes)
        assertTrue(pressureEscape.reason.contains("افت شدید فشار بارومتریک"))
    }

    @Test
    fun lowPressureAtLowAltitudeUsesCurrentLevelHypoxiaCopy() {
        val report = MountaineeringHelper.evaluateSafety(
            current = calmCurrent(temperature2m = 2.0, surfacePressure = 500.0),
            hourly = null,
            altitudeOverride = 2000
        )
        assertTrue(
            report.environmentalHazards.any { it.contains("ریسک حیاتی هیپوکسی در تراز فعلی") }
        )
        assertFalse(report.environmentalHazards.any { it.contains("در ارتفاع بسیار بالا") })
        assertTrue(
            report.riskAssessmentBasics.any {
                it.contains("کاهش بحرانی اکسیژن موثر به دلیل فشار جوی پایین")
            }
        )
    }

    @Test
    fun explicitSnowfallWinsOverWarmWetBulbPhase() {
        val time = "2026-08-15T02:00"
        val warmDry = CurrentWeather(
            time = time,
            temperature2m = 20.0,
            relativeHumidity2m = 20.0,
            windSpeed10m = 0.0,
            windSpeed80m = 0.0,
            windGusts10m = 0.0,
            precipitation = 0.0,
            snowfall = 0.0,
            weatherCode = 1,
            surfacePressure = 700.0,
            visibility = 20000.0,
            cloudCover = 10.0,
            isDay = 0
        )
        val noSnow = MountaineeringHelper.evaluateSafety(
            current = warmDry,
            hourly = null,
            altitudeOverride = 3000
        )
        val explicitSnow = MountaineeringHelper.evaluateSafety(
            current = warmDry.copy(snowfall = 3.0),
            hourly = null,
            altitudeOverride = 3000
        )
        assertFalse(noSnow.status == SafetyStatus.RED)
        assertEquals(SafetyStatus.RED, explicitSnow.status)
    }

    @Test
    fun futureHourReportsIgnoreNowcastUnlessSlotIsCurrent() {
        val times = listOf("2026-08-15T12:00", "2026-08-15T13:00")
        val current = calmCurrent(time = times[0])
        val hourly = calmHourly(times)
        val minutely = Minutely15Data(
            time = times,
            precipitation = listOf(0.0, 20.0),
            lightningPotential = listOf(0.0, 500.0),
            cape = listOf(0.0, 2000.0),
            windSpeed10m = listOf(0.0, 80.0),
            windGusts10m = listOf(0.0, 120.0),
            weatherCode = listOf(1, 99)
        )
        val futureCurrent = calmCurrent(time = times[1])
        val futureWithout = MountaineeringHelper.evaluateSafety(
            current = futureCurrent,
            hourly = hourly,
            altitudeOverride = 3000,
            hourIndexOverride = 1,
            minutely15 = null
        )
        val futureGated = MountaineeringHelper.evaluateSafety(
            current = futureCurrent,
            hourly = hourly,
            altitudeOverride = 3000,
            hourIndexOverride = 1,
            minutely15 = minutely,
            useMinutely15 = false
        )
        val futureUngated = MountaineeringHelper.evaluateSafety(
            current = futureCurrent,
            hourly = hourly,
            altitudeOverride = 3000,
            hourIndexOverride = 1,
            minutely15 = minutely,
            useMinutely15 = true
        )
        assertEquals(futureWithout.status, futureGated.status)
        assertEquals(futureWithout.escapeAction, futureGated.escapeAction)
        assertEquals(futureWithout.immediateRiskLevel, futureGated.immediateRiskLevel)
        assertEquals(futureWithout.lightningRisk, futureGated.lightningRisk)
        assertTrue(futureUngated.lightningRisk > futureGated.lightningRisk)
    }

    @Test
    fun missingOrInvalidHourlyDataForcesYellowAndUnknownEscape() {
        val current = calmCurrent()
        val hourly = calmHourly(listOf("2026-08-15T12:00"))
        val noHourly = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = null,
            altitudeOverride = 3000
        )
        val invalidIndex = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourly,
            altitudeOverride = 3000,
            hourIndexOverride = 5
        )
        listOf(noHourly, invalidIndex).forEach { report ->
            assertEquals(SafetyStatus.YELLOW, report.status)
            assertEquals("CAUTION", report.escapeAction)
            assertEquals("UNKNOWN", report.escapePrimaryScenario)
            assertEquals("داده‌های جوی ناکافی", report.escapeScenarioTitle)
            assertTrue(report.escapeTacticalSteps.size >= 3)
            assertTrue(report.environmentalHazards.isNotEmpty())
        }
    }

    @Test
    fun shortEscapeWindowDoesNotClampRequiredDescentRate() {
        val time = "2026-08-15T12:00"
        val minutely = Minutely15Data(
            time = listOf(time),
            precipitation = listOf(0.0),
            cape = listOf(0.0),
            windSpeed10m = listOf(40.0),
            windGusts10m = listOf(40.0),
            weatherCode = listOf(1)
        )
        val escape = MountaineeringHelper.calculateEscapeStrategy(
            current = calmCurrent(time = time),
            hourly = calmHourly(listOf(time)),
            hourlyIndex = 0,
            minutely15 = minutely,
            currentElevation = 3500.0,
            summitElevation = 3500.0,
            baseElevation = 500.0
        )
        assertEquals("DESCEND_IMMEDIATELY", escape.action)
        assertEquals(15, escape.timeToImpactMinutes)
        // 3000 m descent in 15 min = 12000 m/h; the old 1200 m/h cap was wrong.
        assertTrue((escape.requiredDescentRateMh ?: 0) > 1200)
    }

    @Test
    fun missingHumidityAndDewPointDoNotFabricateSpreadOrHumidex() {
        val time = "2026-08-15T12:00"
        val current = calmCurrent(time = time, temperature2m = 18.0).copy(
            relativeHumidity2m = null,
            dewPoint2m = null
        )
        val hourly = calmHourly(listOf(time)).copy(
            temperature2m = listOf(18.0),
            relativeHumidity2m = listOf<Double?>(null)
        )
        val report = MountaineeringHelper.evaluateSafety(
            current = current,
            hourly = hourly,
            altitudeOverride = 2500,
            hourIndexOverride = 0
        )
        assertNull(report.humidex)
        assertTrue(
            report.riskAssessmentBasics.any {
                it.contains("شاخص اشباع مه") && it.contains("در دسترس نیست")
            }
        )
        assertFalse(
            report.riskAssessmentBasics.any {
                it.contains("اختلاف دمایی محیط و نقطه شبنم")
            }
        )
    }

    @Test
    fun hourlySafetyReportAppliesNowcastOnlyToCurrentHourSlot() {
        val times = listOf("2026-08-15T12:00", "2026-08-15T13:00")
        val hourly = calmHourly(times).copy(
            precipitationProbability = listOf(10, 20),
            windDirection10m = listOf(200.0, 210.0),
            windDirection80m = listOf(210.0, 220.0)
        )
        val mountain = MountainEntity(
            name = "Test Peak",
            persianName = "قله آزمون",
            province = "Tehran",
            persianProvince = "تهران",
            latitude = 35.7,
            longitude = 51.4,
            altitude = 3000
        )
        val item = CompiledHourlyItem(
            id = times[1],
            index = 1,
            hourPersian = "۱۳:۰۰",
            weatherCode = 1,
            tempVal = 5.0,
            tempPersian = "۵.۰",
            apparentTempVal = 5.0,
            apparentTempPersian = "۵.۰",
            relativeHumidityVal = 50,
            relativeHumidityPersian = "۵۰",
            windSpeedVal = 10.0,
            windSpeedPersian = "۱۰",
            windSpeed10mVal = 10.0,
            windGustsVal = 20.0,
            windGustsPersian = "۲۰",
            prob = 20,
            probPersian = "۲۰",
            precipitationMm = 0.0,
            precipitationPersian = "۰.۰",
            cloudCoverVal = 10,
            cloudCoverPersian = "۱۰",
            visibilityMeters = 20000.0,
            visibilityPersian = "۲۰",
            freezingLevelMeters = 5000.0,
            freezingLevelPersian = "۵۰۰۰",
            uvIndexVal = 1.0,
            uvIndexPersian = "۱.۰",
            windDirectionVal = 210.0,
            pressureVal = 700.0,
            pressurePersian = "۷۰۰",
            isDay = 1
        )
        val minutely = Minutely15Data(
            time = times,
            precipitation = listOf(0.0, 20.0),
            lightningPotential = listOf(0.0, 500.0),
            cape = listOf(0.0, 2000.0),
            windSpeed10m = listOf(0.0, 80.0),
            windGusts10m = listOf(0.0, 120.0),
            weatherCode = listOf(1, 99)
        )
        val futureSlot = getHourlySafetyReport(
            item = item,
            hourly = hourly,
            altitude = 3000,
            mountain = mountain,
            offsetHours = 3.5,
            minutely15 = minutely,
            isCurrentHour = false
        )
        val currentSlot = getHourlySafetyReport(
            item = item,
            hourly = hourly,
            altitude = 3000,
            mountain = mountain,
            offsetHours = 3.5,
            minutely15 = minutely,
            isCurrentHour = true
        )
        assertTrue(currentSlot.riskLevel.severity > futureSlot.riskLevel.severity)
        assertEquals(RiskLevel.DANGER, currentSlot.riskLevel)
    }

    @Test
    fun hourlySafetyReportKeepsNullableItemFieldsUnknown() {
        val time = "2026-08-15T12:00"
        val hourly = calmHourly(listOf(time)).copy(
            relativeHumidity2m = listOf<Double?>(null),
            precipitationProbability = listOf<Int?>(null),
            surfacePressure = listOf<Double?>(null),
            pressureMsl = listOf<Double?>(null),
            visibility = listOf<Double?>(null),
            cloudCover = listOf<Double?>(null)
        )
        val mountain = MountainEntity(
            name = "Test Peak",
            persianName = "قله آزمون",
            province = "Tehran",
            persianProvince = "تهران",
            latitude = 35.7,
            longitude = 51.4,
            altitude = 3000
        )
        val item = CompiledHourlyItem(
            id = time,
            index = 0,
            hourPersian = "۱۲:۰۰",
            weatherCode = 1,
            tempVal = 5.0,
            tempPersian = "۵.۰",
            apparentTempVal = 5.0,
            apparentTempPersian = "۵.۰",
            relativeHumidityVal = null,
            relativeHumidityPersian = "نامشخص",
            windSpeedVal = 10.0,
            windSpeedPersian = "۱۰",
            windSpeed10mVal = 10.0,
            windGustsVal = 20.0,
            windGustsPersian = "۲۰",
            prob = null,
            probPersian = "—",
            precipitationMm = 0.0,
            precipitationPersian = "۰.۰",
            cloudCoverVal = -1,
            cloudCoverPersian = "نامشخص",
            visibilityMeters = -1.0,
            visibilityPersian = "نامشخص",
            freezingLevelMeters = -1.0,
            freezingLevelPersian = "نامشخص",
            uvIndexVal = 1.0,
            uvIndexPersian = "۱.۰",
            windDirectionVal = null,
            pressureVal = null,
            pressurePersian = "نامشخص",
            isDay = null
        )
        val report = getHourlySafetyReport(
            item = item,
            hourly = hourly,
            altitude = 3000,
            mountain = mountain,
            offsetHours = 3.5
        )
        assertNull(report.risks.pressure)
        assertNull(report.risks.visibility)
        assertNull(report.risks.freezing)
        assertFalse(report.riskLevel == RiskLevel.DANGER)
    }

    @Test
    fun hourlySafetyReportRejectsCorruptPressureAndKeepsUnknownUvCape() {
        val time = "2026-08-15T12:00"
        val hourly = calmHourly(listOf(time)).copy(
            surfacePressure = listOf<Double?>(5.0),
            pressureMsl = listOf<Double?>(2000.0),
            cape = listOf<Double?>(-1.0),
            windDirection10m = listOf<Double?>(Double.NaN),
            windDirection80m = listOf<Double?>(null)
        )
        val mountain = MountainEntity(
            name = "Test Peak",
            persianName = "قله آزمون",
            province = "Tehran",
            persianProvince = "تهران",
            latitude = 35.7,
            longitude = 51.4,
            altitude = 3000
        )
        val item = CompiledHourlyItem(
            id = time,
            index = 0,
            hourPersian = "۱۲:۰۰",
            weatherCode = 1,
            tempVal = 5.0,
            tempPersian = "۵.۰",
            apparentTempVal = 5.0,
            apparentTempPersian = "۵.۰",
            relativeHumidityVal = 50,
            relativeHumidityPersian = "۵۰",
            windSpeedVal = 10.0,
            windSpeedPersian = "۱۰",
            windSpeed10mVal = 10.0,
            windGustsVal = 20.0,
            windGustsPersian = "۲۰",
            prob = 20,
            probPersian = "۲۰",
            precipitationMm = 0.0,
            precipitationPersian = "۰.۰",
            cloudCoverVal = 10,
            cloudCoverPersian = "۱۰",
            visibilityMeters = 20000.0,
            visibilityPersian = "۲۰",
            freezingLevelMeters = 5000.0,
            freezingLevelPersian = "۵۰۰۰",
            uvIndexVal = null,
            uvIndexPersian = "-",
            windDirectionVal = null,
            windDirectionPersian = "نامشخص",
            pressureVal = 5.0,
            pressurePersian = "نامشخص",
            isDay = 1
        )
        val report = getHourlySafetyReport(
            item = item,
            hourly = hourly,
            altitude = 3000,
            mountain = mountain,
            offsetHours = 3.5
        )
        assertNull(report.risks.pressure)
        assertNull(report.risks.uv)
        assertNull(report.risks.cape)
        assertFalse(report.riskLevel == RiskLevel.DANGER)
    }

    @Test
    fun escapeStrategyIgnoresCorruptPressureLookback() {
        val times = listOf(
            "2026-08-15T12:00",
            "2026-08-15T13:00",
            "2026-08-15T14:00",
            "2026-08-15T15:00"
        )
        val current = calmCurrent(time = times.first())
        val corrupt = calmHourly(times).copy(
            surfacePressure = listOf<Double?>(5.0, 0.0, Double.NaN, 1100.1),
            pressureMsl = listOf<Double?>(2000.0, 2000.0, 2000.0, 2000.0)
        )
        val escape = MountaineeringHelper.calculateEscapeStrategy(
            current, corrupt, 0, null, 3000.0, 3000.0, 1500.0
        )
        assertFalse(escape.reason.contains("افت شدید فشار بارومتریک"))
        assertFalse(escape.action == "DESCEND_IMMEDIATELY")
    }

    @Test
    fun snowDepthOnGroundBoostsResolvedUvEvenWithoutFreshSnowfall() {
        val daily = DailyData(
            time = listOf("2026-08-15"),
            uvIndexMax = listOf(8.0),
            sunrise = listOf("2026-08-15T05:30"),
            sunset = listOf("2026-08-15T19:30")
        )
        val base = calmCurrent(cloudCover = 0.0)
        val bare = MountaineeringHelper.calculateResolvedUvIndex(
            current = base.copy(snowDepth = 0.0),
            hourly = null,
            altitude = 3000,
            daily = daily
        )
        val snowy = MountaineeringHelper.calculateResolvedUvIndex(
            current = base.copy(snowDepth = 1.0),
            hourly = null,
            altitude = 3000,
            daily = daily
        )
        assertTrue(snowy > bare)
        assertTrue(snowy >= bare * 1.35)
    }
}
