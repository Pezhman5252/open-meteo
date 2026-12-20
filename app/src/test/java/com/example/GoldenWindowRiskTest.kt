package com.example

import com.example.data.local.MountainEntity
import com.example.data.remote.HourlyData
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import com.example.ui.screens.findGoldenWindows
import java.util.Locale
import org.junit.Assert.assertEquals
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
}
