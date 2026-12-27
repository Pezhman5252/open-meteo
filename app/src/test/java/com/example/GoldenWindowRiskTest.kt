package com.example

import com.example.data.local.MountainEntity
import com.example.data.remote.HourlyData
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import com.example.ui.screens.findGoldenWindows
import com.example.ui.screens.hasRequiredGoldenWindowObservations
import com.example.ui.screens.hasUsableGoldenWindowData
import com.example.ui.screens.resolveEffectiveGoldenWindowDays
import com.example.ui.screens.resolveFallbackGoldenDayRange
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoldenWindowRiskTest {

    private val mountain = MountainEntity(
        name = "Test Peak",
        persianName = "قله آزمون",
        province = "Tehran",
        persianProvince = "تهران",
        latitude = 35.0,
        longitude = 51.0,
        altitude = 4000
    )

    private fun hourly(
        hours: Int = 24,
        weatherCodes: List<Int> = List(hours) { 0 },
        windSpeedKmh: Double = 0.0
    ): HourlyData {
        val times = List(hours) { String.format(Locale.US, "2026-01-01T%02d:00", it) }
        return HourlyData(
            time = times,
            temperature2m = List<Double?>(hours) { 0.0 },
            relativeHumidity2m = List<Double?>(hours) { 40.0 },
            apparentTemperature = List<Double?>(hours) { 0.0 },
            precipitationProbability = List<Int?>(hours) { 0 },
            precipitation = List<Double?>(hours) { 0.0 },
            snowfall = List<Double?>(hours) { 0.0 },
            weatherCode = List<Int?>(hours) { weatherCodes[it] },
            windSpeed10m = List<Double?>(hours) { windSpeedKmh },
            windSpeed80m = List<Double?>(hours) { windSpeedKmh },
            freezingLevelHeight = List<Double?>(hours) { 5000.0 },
            windGusts10m = List<Double?>(hours) { windSpeedKmh * 1.4 },
            visibility = List<Double?>(hours) { 10000.0 },
            cloudCover = List<Double?>(hours) { 10.0 },
            isDay = List<Int?>(hours) { 1 },
            cape = List<Double?>(hours) { 0.0 }
        )
    }

    // ---------- Daily golden-window status ----------

    @Test
    fun goldenWindowStatusBoundariesMatchSafeHours() {
        assertEquals(RiskLevel.DANGER, RiskPolicy.goldenWindow(0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.goldenWindow(3))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.goldenWindow(4))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.goldenWindow(7))
        assertEquals(RiskLevel.SAFE, RiskPolicy.goldenWindow(8))
        assertEquals(RiskLevel.SAFE, RiskPolicy.goldenWindow(24))
    }

    // ---------- Window-finding regression (ideal criteria stay unchanged) ----------

    @Test
    fun calmDayProducesOneFullDayWindow() {
        val windows = findGoldenWindows(
            hourly = hourly(),
            altitude = mountain.altitude,
            mountain = mountain
        )
        assertEquals(1, windows.size)
        assertEquals(0, windows[0].startHour)
        assertEquals(23, windows[0].endHour)
        assertEquals(24, windows[0].durationHours)
    }

    @Test
    fun unsafeHourSplitsWindowIntoContiguousSafeBlocks() {
        val windows = findGoldenWindows(
            hourly = hourly(hours = 6, weatherCodes = listOf(0, 0, 61, 0, 0, 0)),
            altitude = mountain.altitude,
            mountain = mountain
        )
        assertEquals(2, windows.size)
        assertEquals(0, windows[0].startHour)
        assertEquals(1, windows[0].endHour)
        assertEquals(2, windows[0].durationHours)
        assertEquals(3, windows[1].startHour)
        assertEquals(5, windows[1].endHour)
        assertEquals(3, windows[1].durationHours)
    }

    @Test
    fun goldenWindowKeepsItsOwnStrictAltitudeWindLimit() {
        // 27 km/h at 4000 m is caution in the general risk core but still inside
        // the golden-window ideal limit (28 km/h); the ideal-window calculation
        // must not be replaced by the general risk bands.
        val windows = findGoldenWindows(
            hourly = hourly(windSpeedKmh = 27.0),
            altitude = mountain.altitude,
            mountain = mountain
        )
        assertEquals(1, windows.size)
        assertEquals(24, windows[0].durationHours)
    }

    @Test
    fun missingHourlyForecastProducesNoWindows() {
        assertTrue(
            findGoldenWindows(
                hourly = null,
                altitude = mountain.altitude,
                mountain = mountain
            ).isEmpty()
        )
    }

    @Test
    fun fullyMissingObservationsNeverProduceGoldenWindows() {
        val hours = 6
        val missing = HourlyData(
            time = List(hours) { String.format(Locale.US, "2026-01-01T%02d:00", it) },
            temperature2m = List<Double?>(hours) { null },
            relativeHumidity2m = List<Double?>(hours) { null },
            precipitationProbability = List<Int?>(hours) { null },
            precipitation = List<Double?>(hours) { null },
            snowfall = List<Double?>(hours) { null },
            weatherCode = List<Int?>(hours) { null },
            windSpeed10m = List<Double?>(hours) { null },
            windGusts10m = List<Double?>(hours) { null },
            visibility = List<Double?>(hours) { null },
            cloudCover = List<Double?>(hours) { null },
            cape = List<Double?>(hours) { null }
        )

        assertTrue(
            findGoldenWindows(
                hourly = missing,
                altitude = mountain.altitude,
                mountain = mountain
            ).isEmpty()
        )
        assertFalse(hasRequiredGoldenWindowObservations(missing, 0))
        assertFalse(hasUsableGoldenWindowData(missing, 0, hours))
    }

    @Test
    fun negativeSentinelsAreUnknownNotCalmAndDry() {
        val valid = hourly(hours = 4)
        val negativeWind = valid.copy(
            windSpeed10m = List<Double?>(4) { -999.0 }
        )
        val negativePrecip = valid.copy(
            precipitation = List<Double?>(4) { -999.0 }
        )
        val corruptTemp = valid.copy(
            temperature2m = List<Double?>(4) { 999.0 }
        )

        assertTrue(findGoldenWindows(negativeWind, mountain.altitude, mountain).isEmpty())
        assertTrue(findGoldenWindows(negativePrecip, mountain.altitude, mountain).isEmpty())
        assertTrue(findGoldenWindows(corruptTemp, mountain.altitude, mountain).isEmpty())
        assertFalse(hasRequiredGoldenWindowObservations(negativeWind, 0))
        assertFalse(hasRequiredGoldenWindowObservations(negativePrecip, 0))
        assertFalse(hasRequiredGoldenWindowObservations(corruptTemp, 0))
    }

    @Test
    fun missingVisibilityFallsBackToCloudOnlyWhenCloudIsKnown() {
        val base = hourly(hours = 4)
        val withCloudOnly = base.copy(visibility = List<Double?>(4) { null })
        val withoutBoth = base.copy(
            visibility = List<Double?>(4) { null },
            cloudCover = List<Double?>(4) { null }
        )

        val cloudOnlyWindows = findGoldenWindows(withCloudOnly, mountain.altitude, mountain)
        assertEquals(1, cloudOnlyWindows.size)
        assertEquals(4, cloudOnlyWindows[0].durationHours)

        assertTrue(findGoldenWindows(withoutBoth, mountain.altitude, mountain).isEmpty())
        assertFalse(hasRequiredGoldenWindowObservations(withoutBoth, 0))
    }

    @Test
    fun missingPrecipitationProbabilityIsUnknownNotZero() {
        val missingProb = hourly(hours = 4).copy(
            precipitationProbability = List<Int?>(4) { null }
        )
        assertTrue(findGoldenWindows(missingProb, mountain.altitude, mountain).isEmpty())
        assertFalse(hasRequiredGoldenWindowObservations(missingProb, 0))
    }

    @Test
    fun missingCloudFreezingLevelOrCapeNeverCertifiesGoldenWindow() {
        val base = hourly(hours = 4)
        val missingCloud = base.copy(cloudCover = List<Double?>(4) { null })
        val missingFreezing = base.copy(freezingLevelHeight = List<Double?>(4) { null })
        val missingCape = base.copy(cape = List<Double?>(4) { null })
        val corruptCape = base.copy(cape = List<Double?>(4) { -50.0 })

        listOf(missingCloud, missingFreezing, missingCape, corruptCape).forEach { candidate ->
            assertTrue(findGoldenWindows(candidate, mountain.altitude, mountain).isEmpty())
            assertFalse(hasRequiredGoldenWindowObservations(candidate, 0))
        }
        assertFalse(
            hasUsableGoldenWindowData(
                missingCloud.copy(visibility = List<Double?>(4) { 10000.0 }),
                0,
                4
            )
        )
    }

    @Test
    fun malformedOrMissingNextHourNeverFabricatesClockLabel() {
        val malformedNext = hourly(hours = 2).copy(
            time = listOf("2026-01-01T12:00", "not-a-time")
        )
        val malformedWindows = findGoldenWindows(
            hourly = malformedNext,
            altitude = mountain.altitude,
            mountain = mountain
        )
        assertEquals(1, malformedWindows.size)
        assertEquals("نامشخص", malformedWindows[0].endTime)

        val singleHour = hourly(hours = 1)
        val singleWindow = findGoldenWindows(
            hourly = singleHour,
            altitude = mountain.altitude,
            mountain = mountain
        ).single()
        assertEquals("نامشخص", singleWindow.endTime)
    }

    @Test
    fun usableRangeRequiresAtLeastOneCompleteHourInsideIt() {
        val partial = hourly(hours = 6).copy(
            temperature2m = listOf(null, null, 0.0, 0.0, 0.0, 0.0)
        )
        assertTrue(hasUsableGoldenWindowData(partial, 2, 6))
        assertFalse(hasUsableGoldenWindowData(partial, 0, 2))
        assertFalse(hasUsableGoldenWindowData(partial, 5, 2))
        assertEquals(4, findGoldenWindows(partial, mountain.altitude, mountain, 2, 6)
            .single().durationHours)
    }

    @Test
    fun effectiveGoldenWindowDaysRespectsPremiumAndValidOptions() {
        assertEquals(3, resolveEffectiveGoldenWindowDays(3, isPremium = false))
        assertEquals(3, resolveEffectiveGoldenWindowDays(7, isPremium = false))
        assertEquals(3, resolveEffectiveGoldenWindowDays(16, isPremium = false))
        assertEquals(7, resolveEffectiveGoldenWindowDays(7, isPremium = true))
        assertEquals(16, resolveEffectiveGoldenWindowDays(16, isPremium = true))
        assertEquals(3, resolveEffectiveGoldenWindowDays(5, isPremium = true))
        assertEquals(3, resolveEffectiveGoldenWindowDays(0, isPremium = true))
    }

    @Test
    fun fallbackDayRangeHandlesUnknownCurrentHourWithoutDroppingAnHour() {
        assertEquals(Pair(0, 24), resolveFallbackGoldenDayRange(currentHourIdx = -1, dayIndex = 0))
        assertEquals(Pair(24, 48), resolveFallbackGoldenDayRange(currentHourIdx = -1, dayIndex = 1))
        assertEquals(Pair(10, 24), resolveFallbackGoldenDayRange(currentHourIdx = 10, dayIndex = 0))
        assertEquals(Pair(24, 48), resolveFallbackGoldenDayRange(currentHourIdx = 10, dayIndex = 1))
        assertEquals(Pair(34, 48), resolveFallbackGoldenDayRange(currentHourIdx = 34, dayIndex = 0))
        assertEquals(Pair(48, 72), resolveFallbackGoldenDayRange(currentHourIdx = 34, dayIndex = 1))
    }
}
