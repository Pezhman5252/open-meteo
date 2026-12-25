package com.example

import com.example.ui.screens.parseIsoDateUtc
import com.example.ui.screens.resolveDailyPressureHpa
import com.example.ui.screens.resolveDailyWeatherCode
import com.example.ui.screens.resolveEffectiveDailyForecastDays
import com.example.ui.util.MountaineeringHelper
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DailyUnknownContractTest {

    @Test
    fun effectiveDailyDaysMatchesGoldenWindowFreePremiumContract() {
        assertEquals(3, resolveEffectiveDailyForecastDays(3, isPremium = false))
        assertEquals(3, resolveEffectiveDailyForecastDays(7, isPremium = false))
        assertEquals(3, resolveEffectiveDailyForecastDays(16, isPremium = false))
        assertEquals(7, resolveEffectiveDailyForecastDays(7, isPremium = true))
        assertEquals(16, resolveEffectiveDailyForecastDays(16, isPremium = true))
        assertEquals(3, resolveEffectiveDailyForecastDays(5, isPremium = true))
        assertEquals(3, resolveEffectiveDailyForecastDays(0, isPremium = true))
    }

    @Test
    fun strictTemperatureNormalizerKeepsUnknownNull() {
        assertNull(MountaineeringHelper.normalizeTemperatureOrNull(null))
        assertNull(MountaineeringHelper.normalizeTemperatureOrNull(Double.NaN))
        assertNull(MountaineeringHelper.normalizeTemperatureOrNull(Double.POSITIVE_INFINITY))
        assertNull(MountaineeringHelper.normalizeTemperatureOrNull(120.0))
        assertNull(MountaineeringHelper.normalizeTemperatureOrNull(-120.0))

        assertEquals(26.67, MountaineeringHelper.normalizeTemperatureOrNull(80.0, "°F")!!, 0.02)
        assertEquals(-40.0, MountaineeringHelper.normalizeTemperatureOrNull(-40.0, "°F")!!, 0.001)
        assertEquals(-90.0, MountaineeringHelper.normalizeTemperatureOrNull(-90.0)!!, 0.001)
    }

    @Test
    fun strictWindNormalizerKeepsUnknownNullAndConvertsUnits() {
        assertNull(MountaineeringHelper.normalizeWindSpeedOrNull(null))
        assertNull(MountaineeringHelper.normalizeWindSpeedOrNull(Double.NaN))
        assertNull(MountaineeringHelper.normalizeWindSpeedOrNull(-1.0))

        assertEquals(36.0, MountaineeringHelper.normalizeWindSpeedOrNull(10.0, "m/s")!!, 0.001)
        assertEquals(160.934, MountaineeringHelper.normalizeWindSpeedOrNull(100.0, "mph")!!, 0.01)
        assertEquals(0.0, MountaineeringHelper.normalizeWindSpeedOrNull(0.0)!!, 0.001)
    }

    @Test
    fun probabilityAndAccumulationHelpersPreserveInvalidValues() {
        assertNull(MountaineeringHelper.sanitizeProbabilityPercentOrNull(null))
        assertNull(MountaineeringHelper.sanitizeProbabilityPercentOrNull(-1))
        assertNull(MountaineeringHelper.sanitizeProbabilityPercentOrNull(101))
        assertEquals(0, MountaineeringHelper.sanitizeProbabilityPercentOrNull(0))
        assertEquals(100, MountaineeringHelper.sanitizeProbabilityPercentOrNull(100))

        assertNull(MountaineeringHelper.normalizePrecipitationOrNull(null))
        assertNull(MountaineeringHelper.normalizePrecipitationOrNull(Double.NaN))
        assertNull(MountaineeringHelper.normalizePrecipitationOrNull(-0.1))
        assertEquals(25.4, MountaineeringHelper.normalizePrecipitationOrNull(1.0, "inch")!!, 0.001)
        assertEquals(0.0, MountaineeringHelper.normalizePrecipitationOrNull(0.0)!!, 0.001)

        assertNull(MountaineeringHelper.normalizeSnowfallCmOrNull(null))
        assertNull(MountaineeringHelper.normalizeSnowfallCmOrNull(Double.POSITIVE_INFINITY))
        assertNull(MountaineeringHelper.normalizeSnowfallCmOrNull(-0.1))
        assertEquals(10.0, MountaineeringHelper.normalizeSnowfallCmOrNull(100.0, "mm")!!, 0.001)
        assertEquals(254.0, MountaineeringHelper.normalizeSnowfallCmOrNull(100.0, "inch")!!, 0.001)
    }

    @Test
    fun parseIsoDateRejectsInvalidCalendarDates() {
        assertNull(parseIsoDateUtc(""))
        assertNull(parseIsoDateUtc("not-a-date"))
        assertNull(parseIsoDateUtc("2026-13-01"))
        assertNull(parseIsoDateUtc("2026-02-30"))
        assertNull(parseIsoDateUtc("1800-01-01"))
        assertNull(parseIsoDateUtc("2026-06-14", hour = 25))

        val parsed = parseIsoDateUtc("2026-06-14", 12, 30, 0)
            ?: error("expected valid UTC date")
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = parsed
        }
        assertEquals(2026, calendar.get(Calendar.YEAR))
        assertEquals(Calendar.JUNE, calendar.get(Calendar.MONTH))
        assertEquals(14, calendar.get(Calendar.DAY_OF_MONTH))
        assertEquals(12, calendar.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, calendar.get(Calendar.MINUTE))
    }

    @Test
    fun dailyWeatherCodeUsesUnknownSentinelAndNeverInventsClearSky() {
        assertEquals(-1, resolveDailyWeatherCode(null, -2.0, 90.0))
        assertEquals(-1, resolveDailyWeatherCode(150, -2.0, 90.0))
        assertEquals(71, resolveDailyWeatherCode(61, -2.0, 90.0))
        assertEquals(0, resolveDailyWeatherCode(0, null, 90.0))
        assertEquals(0, resolveDailyWeatherCode(0, Double.NaN, null))
    }

    @Test
    fun dailyPressureResolutionRejectsCorruptObservations() {
        val expectedHypso = MountaineeringHelper.calculateBarometricPressure(
            basePressure = 900.0,
            baseTemp = 5.0,
            baseAltitude = 3000.0,
            targetAltitude = 4000.0,
            targetTemp = 2.0,
            qnh = 1013.25
        )
        assertEquals(
            expectedHypso,
            resolveDailyPressureHpa(
                basePressure = 900.0,
                qnh = 1013.25,
                baseTempC = 5.0,
                baseAltitudeM = 3000,
                targetAltitudeM = 4000,
                targetTempC = 2.0
            )!!,
            0.001
        )

        // Valid QNH is the only allowed fallback when base pressure or its
        // temperature is missing.
        val qnhFallback = resolveDailyPressureHpa(
            basePressure = null,
            qnh = 1013.25,
            baseTempC = null,
            baseAltitudeM = 3000,
            targetAltitudeM = 4000,
            targetTempC = 2.0
        )
        assertNotNull(qnhFallback)
        assertEquals(
            MountaineeringHelper.calculateBarometricPressure(
                basePressure = null,
                baseTemp = 15.0,
                baseAltitude = 3000.0,
                targetAltitude = 4000.0,
                targetTemp = 2.0,
                qnh = 1013.25
            ),
            qnhFallback!!,
            0.001
        )

        assertNull(
            resolveDailyPressureHpa(
                basePressure = 900.0,
                qnh = null,
                baseTempC = null,
                baseAltitudeM = 3000,
                targetAltitudeM = 4000,
                targetTempC = 2.0
            )
        )
        assertNull(
            resolveDailyPressureHpa(
                basePressure = null,
                qnh = null,
                baseTempC = 5.0,
                baseAltitudeM = 3000,
                targetAltitudeM = 4000,
                targetTempC = 2.0
            )
        )
        assertNull(
            resolveDailyPressureHpa(
                basePressure = 50.0,
                qnh = 9999.0,
                baseTempC = 5.0,
                baseAltitudeM = 3000,
                targetAltitudeM = 4000,
                targetTempC = 2.0
            )
        )
        assertNull(
            resolveDailyPressureHpa(
                basePressure = 900.0,
                qnh = null,
                baseTempC = Double.NaN,
                baseAltitudeM = 3000,
                targetAltitudeM = 4000,
                targetTempC = 2.0
            )
        )
        assertNull(
            resolveDailyPressureHpa(
                basePressure = 900.0,
                qnh = null,
                baseTempC = 999.0,
                baseAltitudeM = 3000,
                targetAltitudeM = 4000,
                targetTempC = 2.0
            )
        )
        assertEquals(
            qnhFallback!!,
            resolveDailyPressureHpa(
                basePressure = 900.0,
                qnh = 1013.25,
                baseTempC = 999.0,
                baseAltitudeM = 3000,
                targetAltitudeM = 4000,
                targetTempC = 2.0
            )!!,
            0.001
        )
    }

    @Test
    fun strictApparentTemperatureRequiresValidInputs() {
        assertNull(MountaineeringHelper.calculateApparentTemperatureOrNull(null, 10.0, 50.0))
        assertNull(MountaineeringHelper.calculateApparentTemperatureOrNull(10.0, null, 50.0))
        assertNull(MountaineeringHelper.calculateApparentTemperatureOrNull(10.0, -1.0, 50.0))
        assertNull(MountaineeringHelper.calculateApparentTemperatureOrNull(10.0, Double.NaN, 50.0))
        assertNull(MountaineeringHelper.calculateApparentTemperatureOrNull(30.0, 10.0, null))

        // Wind chill does not require humidity; moderate temperatures below the
        // heat-index band return the air temperature directly.
        assertNotNull(MountaineeringHelper.calculateApparentTemperatureOrNull(0.0, 20.0, null))
        assertEquals(
            20.0,
            MountaineeringHelper.calculateApparentTemperatureOrNull(20.0, 10.0, null)!!,
            0.001
        )
        assertNotNull(MountaineeringHelper.calculateApparentTemperatureOrNull(30.0, 10.0, 60.0))
    }
}
