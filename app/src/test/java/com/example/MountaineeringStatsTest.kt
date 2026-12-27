package com.example

import com.example.data.remote.CurrentWeather
import com.example.data.remote.HourlyData
import com.example.data.remote.WeatherUnits
import com.example.ui.screens.isHourLocked
import com.example.ui.screens.resolveAlpineHazardInputs
import com.example.ui.screens.resolveAlpineWindowGeometry
import com.example.ui.screens.resolveCurrentDaylight
import com.example.ui.screens.resolveObservedIsDay
import com.example.ui.screens.splitRoundedHoursMinutes
import com.example.ui.util.AstronomicalCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MountaineeringStatsTest {

    private val imperialUnits = WeatherUnits(
        temperature2m = "°F",
        windSpeed10m = "mph",
        windGusts10m = "mph"
    )

    @Test
    fun alpineHazardInputsNormalizeImperialUnitsBeforeThresholds() {
        // 25 mph = 40.2 km/h crosses the shared high-altitude (4500 m) danger
        // threshold of 35 km/h only after unit normalization; 50°F is a safe 10°C.
        val windHazard = resolveAlpineHazardInputs(
            current = CurrentWeather(
                time = "2026-08-15T12:00",
                temperature2m = 50.0,
                windSpeed10m = 25.0,
                windGusts10m = 20.0,
                weatherCode = 1
            ),
            hourly = null,
            units = imperialUnits,
            altitudeM = 4500
        )
        assertEquals(10.0, windHazard.tempC!!, 0.01)
        assertEquals(25.0 * 1.60934, windHazard.windSpeedKmh!!, 0.01)
        assertEquals(20.0 * 1.60934, windHazard.windGustKmh!!, 0.01)
        assertTrue(windHazard.isWindHazard)
        assertTrue(windHazard.isWeatherHazard)

        // Same 40.2 km/h wind is below the <=2000 m danger threshold (60 km/h).
        val lowAltitudeWind = resolveAlpineHazardInputs(
            current = CurrentWeather(
                time = "2026-08-15T12:00",
                temperature2m = 50.0,
                windSpeed10m = 25.0,
                windGusts10m = 20.0,
                weatherCode = 1
            ),
            hourly = null,
            units = imperialUnits,
            altitudeM = 1500
        )
        assertFalse(lowAltitudeWind.isWindHazard)
        assertFalse(lowAltitudeWind.isWeatherHazard)

        // 35 mph gust = 56.3 km/h (crosses the 50 km/h high-altitude gust danger
        // threshold only after conversion).
        val gustHazard = resolveAlpineHazardInputs(
            current = CurrentWeather(
                time = "2026-08-15T12:00",
                temperature2m = 50.0,
                windSpeed10m = 10.0,
                windGusts10m = 35.0,
                weatherCode = 1
            ),
            hourly = null,
            units = imperialUnits,
            altitudeM = 4500
        )
        assertTrue(gustHazard.isWindHazard)
        assertTrue(gustHazard.isWeatherHazard)

        // -10°F = -23.3°C crosses the shared -20°C cold danger threshold.
        val coldHazard = resolveAlpineHazardInputs(
            current = CurrentWeather(
                time = "2026-08-15T12:00",
                temperature2m = -10.0,
                windSpeed10m = 5.0,
                windGusts10m = null,
                weatherCode = 1
            ),
            hourly = null,
            units = imperialUnits,
            altitudeM = 4500
        )
        assertEquals(-23.333, coldHazard.tempC!!, 0.01)
        assertTrue(coldHazard.isColdHazard)
        assertTrue(coldHazard.isWeatherHazard)

        val safe = resolveAlpineHazardInputs(
            current = CurrentWeather(
                time = "2026-08-15T12:00",
                temperature2m = 50.0,
                windSpeed10m = 10.0,
                windGusts10m = 20.0,
                weatherCode = 1
            ),
            hourly = null,
            units = imperialUnits,
            altitudeM = 4500
        )
        assertFalse(safe.isWeatherHazard)
        assertFalse(safe.isConvectiveHazard)
    }

    @Test
    fun alpineHazardInputsUseMatchingHourlyCapeAndNeverFallbackToIndexZero() {
        val current = CurrentWeather(
            time = "2026-08-15T13:00",
            temperature2m = 10.0,
            windSpeed10m = 5.0,
            weatherCode = 1
        )
        val hourly = HourlyData(
            time = listOf("2026-08-15T12:00", "2026-08-15T13:00", "2026-08-15T14:00"),
            cape = listOf(900.0, 450.0, 0.0)
        )
        val matched = resolveAlpineHazardInputs(current, hourly, WeatherUnits())
        assertEquals(450.0, matched.capeJkg!!, 0.001)
        assertTrue(matched.isConvectiveHazard)
        assertTrue(matched.isWeatherHazard)

        val mismatched = resolveAlpineHazardInputs(
            current.copy(time = "2026-08-15T18:00"),
            hourly,
            WeatherUnits()
        )
        assertNull(mismatched.capeJkg)
        assertFalse(mismatched.isConvectiveHazard)
        assertFalse(mismatched.isWeatherHazard)
    }

    @Test
    fun roundedDurationCarriesSixtyMinutesIntoNextHour() {
        assertEquals(1 to 0, splitRoundedHoursMinutes(0.999))
        assertEquals(2 to 0, splitRoundedHoursMinutes(1.999))
        assertEquals(1 to 30, splitRoundedHoursMinutes(1.5))
        assertEquals(0 to 0, splitRoundedHoursMinutes(-2.0))
        assertEquals(0 to 0, splitRoundedHoursMinutes(Double.NaN))
    }

    @Test
    fun alpineWindowGeometryRejectsShortDaysAndHandlesUtcWrap() {
        val normal = resolveAlpineWindowGeometry(riseUTC = 2.0, setUTC = 14.0)!!
        assertEquals(0.0, normal.startUTC, 0.001)
        assertEquals(10.0, normal.endUTC, 0.001)
        assertEquals(10.0, normal.durationHours, 0.001)

        // Sunrise 18:00 UTC and sunset 05:00 UTC cross UTC midnight.
        val wrapped = resolveAlpineWindowGeometry(riseUTC = 18.0, setUTC = 5.0)!!
        assertEquals(16.0, wrapped.startUTC, 0.001)
        assertEquals(1.0, wrapped.endUTC, 0.001)
        assertEquals(9.0, wrapped.durationHours, 0.001)

        // A 90-minute day cannot produce a positive alpine window (must not wrap
        // into a bogus ~22.5h safe window).
        assertNull(resolveAlpineWindowGeometry(riseUTC = 10.0, setUTC = 11.5))
        assertNull(resolveAlpineWindowGeometry(riseUTC = null, setUTC = 18.0))
        assertNull(resolveAlpineWindowGeometry(riseUTC = Double.NaN, setUTC = 18.0))
    }

    @Test
    fun hourlyLockPolicySharesBoundaryAcrossCardsAndCockpit() {
        assertTrue(isHourLocked(index = 11, currentHourIdx = 12, isPremium = false))
        assertFalse(isHourLocked(index = 12, currentHourIdx = 12, isPremium = false))
        assertFalse(isHourLocked(index = 17, currentHourIdx = 12, isPremium = false))
        assertTrue(isHourLocked(index = 18, currentHourIdx = 12, isPremium = false))
        assertFalse(isHourLocked(index = 11, currentHourIdx = 12, isPremium = true))
        assertFalse(isHourLocked(index = 18, currentHourIdx = 12, isPremium = true))
        // Without a valid current-hour index the lock cannot be trusted.
        assertFalse(isHourLocked(index = 0, currentHourIdx = -1, isPremium = false))
    }

    @Test
    fun daylightResolutionRespectsAstronomyPolarAndObservedFallback() {
        assertEquals(true, resolveCurrentDaylight(true, 6.0, 18.0, 12.0, false, false, false))
        assertEquals(false, resolveCurrentDaylight(true, 6.0, 18.0, 18.0, false, false, true))
        // Wrapped UTC daylight window (sunset before sunrise in UTC).
        assertEquals(true, resolveCurrentDaylight(true, 18.0, 5.0, 20.0, false, false, false))
        assertEquals(true, resolveCurrentDaylight(true, 18.0, 5.0, 3.0, false, false, false))
        assertEquals(false, resolveCurrentDaylight(true, 18.0, 5.0, 6.0, false, false, true))
        // Without astronomical times, polar flags win, then observed is_day, else unknown.
        assertEquals(true, resolveCurrentDaylight(false, null, null, 12.0, true, false, false))
        assertEquals(false, resolveCurrentDaylight(false, null, null, 12.0, false, true, true))
        assertEquals(true, resolveCurrentDaylight(false, null, null, 12.0, false, false, true))
        assertEquals(false, resolveCurrentDaylight(false, null, null, 12.0, false, false, false))
        assertNull(resolveCurrentDaylight(false, null, null, 12.0, false, false, null))
    }

    @Test
    fun observedDaylightFallbackUsesCurrentThenMatchingHourlySlot() {
        val current = CurrentWeather(time = "2026-08-15T12:00", isDay = 1)
        val hourly = HourlyData(
            time = listOf("2026-08-15T12:00", "2026-08-15T13:00"),
            isDay = listOf(0, 1)
        )
        assertEquals(true, resolveObservedIsDay(current, hourly, 0.0))
        assertEquals(false, resolveObservedIsDay(current.copy(isDay = null), hourly, 0.0))
        assertEquals(
            true,
            resolveObservedIsDay(
                current.copy(time = "2026-08-15T13:00", isDay = null),
                hourly,
                0.0
            )
        )
        assertNull(
            resolveObservedIsDay(
                current.copy(isDay = null),
                hourly.copy(isDay = listOf(null, 1)),
                0.0
            )
        )
        // Invalid is_day values are ignored instead of coerced to a boolean.
        assertEquals(
            true,
            resolveObservedIsDay(
                current.copy(time = "2026-08-15T13:00", isDay = 7),
                hourly,
                0.0
            )
        )
        assertNull(
            resolveObservedIsDay(
                current.copy(time = "2026-08-15T18:00", isDay = 7),
                hourly,
                0.0
            )
        )
    }

    @Test
    fun formatFractionalHourRejectsMissingAndNonFiniteValues() {
        assertEquals("--:--", AstronomicalCalculator.formatFractionalHour(null))
        assertEquals("--:--", AstronomicalCalculator.formatFractionalHour(Double.NaN))
        assertEquals("--:--", AstronomicalCalculator.formatFractionalHour(Double.POSITIVE_INFINITY))
        assertEquals("--:--", AstronomicalCalculator.formatFractionalHour(Double.NEGATIVE_INFINITY))
        // Valid fractional hours still format and carry rounding across midnight.
        assertEquals("00:00", AstronomicalCalculator.formatFractionalHour(23.999))
        assertEquals("13:30", AstronomicalCalculator.formatFractionalHour(13.5))
    }

    @Test
    fun daylightResolutionRejectsNonFiniteAstronomicalInputs() {
        assertNull(resolveCurrentDaylight(true, Double.NaN, 18.0, 12.0, false, false, true))
        assertNull(resolveCurrentDaylight(true, 6.0, Double.NaN, 12.0, false, false, true))
        assertNull(resolveCurrentDaylight(true, 6.0, 18.0, Double.NaN, false, false, true))
        assertNull(
            resolveCurrentDaylight(
                true,
                Double.POSITIVE_INFINITY,
                18.0,
                12.0,
                false,
                false,
                true
            )
        )
    }

    @Test
    fun alpineHazardInputsCorruptCurrentCapeIsNotMaskedByHourlyFallback() {
        val current = CurrentWeather(
            time = "2026-08-15T13:00",
            temperature2m = 10.0,
            windSpeed10m = 5.0,
            weatherCode = 1,
            cape = -5.0
        )
        val hourly = HourlyData(
            time = listOf("2026-08-15T13:00"),
            cape = listOf(900.0)
        )
        val corrupt = resolveAlpineHazardInputs(current, hourly, WeatherUnits())
        assertNull(corrupt.capeJkg)
        assertFalse(corrupt.isConvectiveHazard)
        assertFalse(corrupt.isWeatherHazard)

        val nonFinite = resolveAlpineHazardInputs(
            current.copy(cape = Double.NaN),
            hourly,
            WeatherUnits()
        )
        assertNull(nonFinite.capeJkg)
        assertFalse(nonFinite.isConvectiveHazard)

        val missingCurrent = resolveAlpineHazardInputs(
            current.copy(cape = null),
            hourly,
            WeatherUnits()
        )
        assertEquals(900.0, missingCurrent.capeJkg!!, 0.001)
        assertTrue(missingCurrent.isConvectiveHazard)
    }

    @Test
    fun moonriseAndMoonsetUttHoursStayNormalizedAcrossTimezone() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.set(2026, Calendar.JANUARY, 1, 12, 0, 0)
        cal.set(Calendar.MILLISECOND, 0)
        for (day in 0 until 31) {
            cal.set(2026, Calendar.JANUARY, 1 + day, 12, 0, 0)
            val times = AstronomicalCalculator.calculateMoonriseSunsetUTC(
                latitude = 35.9551,
                longitude = 52.1097,
                elevation = 5610.0,
                date = cal.time,
                tzOffset = 3.5
            )
            if (!times.isAlwaysAbove && !times.isAlwaysBelow) {
                times.moonriseUTC?.let {
                    assertNotNull(it)
                    assertTrue("moonrise out of range: $it", it >= 0.0 && it < 24.0)
                }
                times.moonsetUTC?.let {
                    assertTrue("moonset out of range: $it", it >= 0.0 && it < 24.0)
                }
            }
        }
    }
}
