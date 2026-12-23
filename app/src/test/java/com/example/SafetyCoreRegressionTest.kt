package com.example

import com.example.data.remote.CurrentWeather
import com.example.data.remote.DailyData
import com.example.data.remote.HourlyData
import com.example.data.remote.Minutely15Data
import com.example.data.remote.WeatherUnits
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import com.example.ui.util.MountaineeringHelper
import com.example.ui.util.SafetyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertEquals(0.0, report.uvIndexValue, 0.001)
        assertTrue(report.riskAssessmentBasics.any { it.contains("شب") && it.contains("بدون تابش") })
        assertFalse(report.riskAssessmentBasics.any { it.contains("شاخص تابش") })
        assertEquals(65, report.environmentalConfidencePercent)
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
}
