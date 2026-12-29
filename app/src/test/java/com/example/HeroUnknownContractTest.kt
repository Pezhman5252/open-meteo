package com.example

import com.example.data.remote.CurrentWeather
import com.example.data.remote.HourlyData
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskMetric
import com.example.ui.risk.RiskPolicy
import com.example.ui.screens.HeroAlertLevel
import com.example.ui.screens.HeroObservationFreshness
import com.example.ui.screens.evaluateHeroAlert
import com.example.ui.screens.evaluateHeroConditions
import com.example.ui.screens.resolveHeroHumidityPct
import com.example.ui.screens.resolveHeroObservationFreshness
import com.example.ui.screens.resolveHeroPressureHpa
import com.example.ui.screens.resolvePrecipitationOutlook
import com.example.ui.util.MountaineeringHelper
import com.example.ui.util.WeatherCodeHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroUnknownContractTest {

    @Test
    fun precipitationOutlookKeepsUnknownAndCorruptValuesNeutral() {
        val unknown = resolvePrecipitationOutlook(
            hourly = null,
            index = -1,
            fallbackWeatherCode = WeatherCodeHelper.UNKNOWN_CODE,
            fallbackTemperatureC = null,
            fallbackSnowfallCm = null,
            snowfallUnit = "cm"
        )
        assertFalse(unknown.probabilityAvailable)
        assertEquals(0, unknown.probability)
        assertEquals(WeatherCodeHelper.UNKNOWN_CODE, unknown.weatherCode)
        assertNull(unknown.temperatureC)
        assertNull(unknown.snowAmountCm)
        assertFalse(unknown.phaseKnown)
        assertFalse(unknown.isSnow)

        val corruptHourly = HourlyData(
            time = listOf("t0", "t1", "t2"),
            temperature2m = listOf(Double.NaN, 2.0, null),
            precipitationProbability = listOf(null, 150, -1),
            weatherCode = listOf(999, 61, 71),
            snowfall = listOf(-1.0, 0.0, null)
        )
        val corrupt = resolvePrecipitationOutlook(
            hourly = corruptHourly,
            index = 0,
            fallbackWeatherCode = 999,
            fallbackTemperatureC = Double.NaN,
            fallbackSnowfallCm = -1.0,
            hours = 3,
            currentHourWeatherCode = 999,
            currentHourTemperatureC = Double.NaN,
            snowfallUnit = "cm"
        )
        assertFalse(corrupt.probabilityAvailable)
        assertEquals(WeatherCodeHelper.UNKNOWN_CODE, corrupt.weatherCode)
        assertNull(corrupt.temperatureC)
        assertNull(corrupt.snowAmountCm)
        assertFalse(corrupt.phaseKnown)
        assertFalse(corrupt.isSnow)

        val validHourly = HourlyData(
            time = listOf("t0", "t1", "t2"),
            temperature2m = listOf(5.0, -2.0, 1.0),
            precipitationProbability = listOf(10, 60, 20),
            weatherCode = listOf(61, 61, 71),
            snowfall = listOf(0.0, 0.0, 0.0)
        )
        val valid = resolvePrecipitationOutlook(
            hourly = validHourly,
            index = 0,
            fallbackWeatherCode = 0,
            fallbackTemperatureC = 5.0,
            fallbackSnowfallCm = 0.0,
            hours = 3,
            currentHourWeatherCode = 61,
            currentHourTemperatureC = 5.0,
            snowfallUnit = "cm"
        )
        assertTrue(valid.probabilityAvailable)
        assertEquals(60, valid.probability)
        assertEquals(71, valid.weatherCode)
        assertEquals(-2.0, valid.temperatureC!!, 0.001)
        assertEquals(0.0, valid.snowAmountCm!!, 0.001)
        assertTrue(valid.phaseKnown)
        assertTrue(valid.isSnow)

        val phaseUnknown = resolvePrecipitationOutlook(
            hourly = HourlyData(
                time = listOf("t0"),
                temperature2m = listOf(5.0),
                precipitationProbability = listOf(30),
                weatherCode = listOf(3),
                snowfall = listOf(0.0)
            ),
            index = 0,
            fallbackWeatherCode = 3,
            fallbackTemperatureC = 5.0,
            fallbackSnowfallCm = 0.0,
            hours = 1,
            currentHourWeatherCode = 3,
            currentHourTemperatureC = 5.0,
            snowfallUnit = "cm"
        )
        assertTrue(phaseUnknown.probabilityAvailable)
        assertEquals(30, phaseUnknown.probability)
        assertEquals(3, phaseUnknown.weatherCode)
        assertFalse(phaseUnknown.phaseKnown)
        assertFalse(phaseUnknown.isSnow)

        val snowOnly = resolvePrecipitationOutlook(
            hourly = null,
            index = -1,
            fallbackWeatherCode = WeatherCodeHelper.UNKNOWN_CODE,
            fallbackTemperatureC = null,
            fallbackSnowfallCm = 100.0,
            snowfallUnit = "mm"
        )
        assertFalse(snowOnly.probabilityAvailable)
        assertEquals(WeatherCodeHelper.UNKNOWN_CODE, snowOnly.weatherCode)
        assertEquals(10.0, snowOnly.snowAmountCm!!, 0.001)
        assertTrue(snowOnly.phaseKnown)
        assertTrue(snowOnly.isSnow)
    }

    @Test
    fun heroObservationFreshnessDistinguishesLiveDelayedAndUnknown() {
        val now = java.time.Instant.parse("2026-12-25T10:00:00Z").toEpochMilli()
        val offset = 12600 // +03:30

        assertEquals(
            HeroObservationFreshness.LIVE,
            resolveHeroObservationFreshness("2026-12-25T13:30", offset, now)
        )
        assertEquals(
            HeroObservationFreshness.LIVE,
            resolveHeroObservationFreshness("2026-12-25T13:10", offset, now)
        )
        assertEquals(
            HeroObservationFreshness.DELAYED,
            resolveHeroObservationFreshness("2026-12-25T12:00", offset, now)
        )
        assertEquals(
            HeroObservationFreshness.UNKNOWN,
            resolveHeroObservationFreshness(null, offset, now)
        )
        assertEquals(
            HeroObservationFreshness.UNKNOWN,
            resolveHeroObservationFreshness("", offset, now)
        )
        assertEquals(
            HeroObservationFreshness.UNKNOWN,
            resolveHeroObservationFreshness("not-a-time", offset, now)
        )
        assertEquals(
            HeroObservationFreshness.UNKNOWN,
            resolveHeroObservationFreshness("2026-12-25T13:30", null, now)
        )
        assertEquals(
            HeroObservationFreshness.UNKNOWN,
            resolveHeroObservationFreshness("2026-12-25T13:30", 999_999, now)
        )
    }

    @Test
    fun heroPressureResolverRejectsCorruptAndFallsBackSafely() {
        val current = CurrentWeather(
            time = "2026-12-25T10:00",
            temperature2m = 5.0,
            surfacePressure = 900.0,
            pressureMsl = 1013.25,
            weatherCode = 1
        )

        assertEquals(
            700.0,
            resolveHeroPressureHpa(
                adjustedPressureHpa = 700.0,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5
            )!!,
            0.001
        )

        assertEquals(
            900.0,
            resolveHeroPressureHpa(
                adjustedPressureHpa = 50.0,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 3000,
                baseTempC = 5.0,
                targetTempC = 5.0
            )!!,
            0.001
        )

        val expectedHypso = MountaineeringHelper.calculateBarometricPressure(
            basePressure = 900.0,
            baseTemp = 5.0,
            baseAltitude = 3000.0,
            targetAltitude = 4000.0,
            targetTemp = -1.5,
            qnh = 1013.25
        )
        assertEquals(
            expectedHypso,
            resolveHeroPressureHpa(
                adjustedPressureHpa = null,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5
            )!!,
            0.001
        )

        val expectedQnhFallback = MountaineeringHelper.calculateBarometricPressure(
            basePressure = null,
            baseTemp = 15.0,
            baseAltitude = 3000.0,
            targetAltitude = 4000.0,
            targetTemp = -1.5,
            qnh = 1013.25
        )
        assertEquals(
            expectedQnhFallback,
            resolveHeroPressureHpa(
                adjustedPressureHpa = null,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = null,
                targetTempC = -1.5
            )!!,
            0.001
        )

        assertNull(
            resolveHeroPressureHpa(
                adjustedPressureHpa = null,
                current = current.copy(surfacePressure = 50.0, pressureMsl = 9999.0),
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5
            )
        )
        assertNull(
            resolveHeroPressureHpa(
                adjustedPressureHpa = null,
                current = null,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5
            )
        )
        assertNull(
            resolveHeroPressureHpa(
                adjustedPressureHpa = 1200.0,
                current = null,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5
            )
        )
    }

    @Test
    fun heroHumidityResolverRequiresCompleteObservations() {
        val current = CurrentWeather(
            time = "2026-12-25T10:00",
            temperature2m = 5.0,
            relativeHumidity2m = 60.0,
            surfacePressure = 900.0,
            pressureMsl = 1013.25,
            weatherCode = 1
        )

        assertEquals(
            55.0,
            resolveHeroHumidityPct(
                adjustedHumidityPct = 55.0,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5,
                targetPressureHpa = 700.0
            )!!,
            0.001
        )
        assertNull(
            resolveHeroHumidityPct(
                adjustedHumidityPct = null,
                current = current.copy(relativeHumidity2m = null),
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5,
                targetPressureHpa = 700.0
            )
        )
        assertEquals(
            60.0,
            resolveHeroHumidityPct(
                adjustedHumidityPct = null,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 3000,
                baseTempC = 5.0,
                targetTempC = 5.0,
                targetPressureHpa = 900.0
            )!!,
            0.001
        )

        val expected = MountaineeringHelper.adjustHumidityWithAltitude(
            baseHumidity = 60.0,
            baseTemp = 5.0,
            basePressure = 900.0,
            targetTemp = -1.5,
            targetPressure = 700.0
        )
        assertEquals(
            expected,
            resolveHeroHumidityPct(
                adjustedHumidityPct = null,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5,
                targetPressureHpa = 700.0
            )!!,
            0.001
        )

        assertNull(
            resolveHeroHumidityPct(
                adjustedHumidityPct = null,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = null,
                targetTempC = -1.5,
                targetPressureHpa = 700.0
            )
        )
        assertNull(
            resolveHeroHumidityPct(
                adjustedHumidityPct = null,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = null,
                targetPressureHpa = 700.0
            )
        )
        assertNull(
            resolveHeroHumidityPct(
                adjustedHumidityPct = null,
                current = current,
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5,
                targetPressureHpa = null
            )
        )
        assertNull(
            resolveHeroHumidityPct(
                adjustedHumidityPct = null,
                current = current.copy(surfacePressure = 50.0, pressureMsl = 9999.0),
                mountainAltitudeM = 3000,
                targetAltitudeM = 4000,
                baseTempC = 5.0,
                targetTempC = -1.5,
                targetPressureHpa = 700.0
            )
        )
    }

    @Test
    fun heroConditionsAssessmentNeverCertifiesSafeFromIncompleteCriticalData() {
        val calm = evaluateHeroConditions(
            windSpeed = 10.0,
            windGusts = 15.0,
            apparentTemp = 5.0,
            airTemp = 8.0,
            oxygenPct = 90.0,
            precipitationProbability = 10,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertEquals(RiskLevel.SAFE, calm.riskLevel)
        assertEquals(HeroAlertLevel.SAFE, calm.level)
        assertTrue(calm.missingCriticalMetrics.isEmpty())

        val missingWind = evaluateHeroConditions(
            windSpeed = null,
            windGusts = 15.0,
            apparentTemp = 5.0,
            airTemp = 8.0,
            oxygenPct = 90.0,
            precipitationProbability = 10,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertNull(missingWind.wind)
        assertNull(missingWind.riskLevel)
        assertNull(missingWind.level)
        assertTrue(RiskMetric.WIND in missingWind.missingCriticalMetrics)

        val missingGust = evaluateHeroConditions(
            windSpeed = 10.0,
            windGusts = null,
            apparentTemp = 5.0,
            airTemp = 8.0,
            oxygenPct = 90.0,
            precipitationProbability = 10,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertNull(missingGust.riskLevel)
        assertTrue(RiskMetric.WIND in missingGust.missingCriticalMetrics)

        val missingTemperature = evaluateHeroConditions(
            windSpeed = 10.0,
            windGusts = 15.0,
            apparentTemp = null,
            airTemp = 8.0,
            oxygenPct = 90.0,
            precipitationProbability = 10,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertNull(missingTemperature.riskLevel)
        assertTrue(RiskMetric.TEMPERATURE in missingTemperature.missingCriticalMetrics)

        val missingOxygen = evaluateHeroConditions(
            windSpeed = 10.0,
            windGusts = 15.0,
            apparentTemp = 5.0,
            airTemp = 8.0,
            oxygenPct = null,
            precipitationProbability = 10,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertNull(missingOxygen.riskLevel)
        assertTrue(RiskMetric.OXYGEN in missingOxygen.missingCriticalMetrics)

        val missingPrecipitation = evaluateHeroConditions(
            windSpeed = 10.0,
            windGusts = 15.0,
            apparentTemp = 5.0,
            airTemp = 8.0,
            oxygenPct = 90.0,
            precipitationProbability = null,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertNull(missingPrecipitation.riskLevel)
        assertTrue(RiskMetric.PRECIPITATION in missingPrecipitation.missingCriticalMetrics)

        val unknownWeatherCode = evaluateHeroConditions(
            windSpeed = 10.0,
            windGusts = 15.0,
            apparentTemp = 5.0,
            airTemp = 8.0,
            oxygenPct = 90.0,
            precipitationProbability = 10,
            weatherCode = WeatherCodeHelper.UNKNOWN_CODE,
            altitudeM = 4000
        )
        assertNull(unknownWeatherCode.thunder)
        assertNull(unknownWeatherCode.riskLevel)
        assertTrue(RiskMetric.THUNDER in unknownWeatherCode.missingCriticalMetrics)

        val corrupt = evaluateHeroConditions(
            windSpeed = Double.NaN,
            windGusts = -5.0,
            apparentTemp = 999.0,
            airTemp = Double.NaN,
            oxygenPct = -1.0,
            precipitationProbability = 150,
            weatherCode = 999,
            altitudeM = 4000
        )
        assertNull(corrupt.wind)
        assertNull(corrupt.gusts)
        assertNull(corrupt.cold)
        assertNull(corrupt.heat)
        assertNull(corrupt.oxygen)
        assertNull(corrupt.precipitation)
        assertNull(corrupt.thunder)
        assertNull(corrupt.riskLevel)
        assertTrue(
            corrupt.missingCriticalMetrics.containsAll(
                listOf(
                    RiskMetric.WIND,
                    RiskMetric.TEMPERATURE,
                    RiskMetric.OXYGEN,
                    RiskMetric.PRECIPITATION,
                    RiskMetric.THUNDER
                )
            )
        )

        val knownDangerOverridesMissing = evaluateHeroConditions(
            windSpeed = 40.0,
            windGusts = 15.0,
            apparentTemp = null,
            airTemp = null,
            oxygenPct = 90.0,
            precipitationProbability = 10,
            weatherCode = WeatherCodeHelper.UNKNOWN_CODE,
            altitudeM = 4000
        )
        assertEquals(RiskLevel.DANGER, knownDangerOverridesMissing.riskLevel)
        assertEquals(HeroAlertLevel.DANGER, knownDangerOverridesMissing.level)
        assertTrue(RiskMetric.TEMPERATURE in knownDangerOverridesMissing.missingCriticalMetrics)
        assertTrue(RiskMetric.THUNDER in knownDangerOverridesMissing.missingCriticalMetrics)

        val knownCautionOverridesMissing = evaluateHeroConditions(
            windSpeed = 25.0,
            windGusts = 15.0,
            apparentTemp = null,
            airTemp = null,
            oxygenPct = 90.0,
            precipitationProbability = 10,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertEquals(RiskLevel.CAUTION, knownCautionOverridesMissing.riskLevel)
        assertEquals(HeroAlertLevel.CAUTION, knownCautionOverridesMissing.level)

        // Legacy non-null hero contract stays intact for existing callers/tests.
        val legacy = evaluateHeroAlert(
            windSpeed = 10.0,
            windGusts = 15.0,
            apparentTemp = 5.0,
            airTemp = 8.0,
            oxygenPct = 90.0,
            precipitationProbability = null,
            weatherCode = 0,
            altitudeM = 4000
        )
        assertEquals(HeroAlertLevel.SAFE, legacy.level)
    }

    @Test
    fun riskPolicyNullableContractsRejectUnknownAndOutOfRange() {
        assertNull(RiskPolicy.windSpeedOrNull(null, 4000))
        assertNull(RiskPolicy.windSpeedOrNull(Double.NaN, 4000))
        assertNull(RiskPolicy.windSpeedOrNull(-1.0, 4000))
        assertNull(RiskPolicy.windSpeedOrNull(400.0, 4000))
        assertEquals(RiskLevel.SAFE, RiskPolicy.windSpeedOrNull(0.0, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.windSpeedOrNull(25.0, 4000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.windSpeedOrNull(35.0, 4000))

        assertNull(RiskPolicy.windGustOrNull(null, 4000))
        assertNull(RiskPolicy.windGustOrNull(Double.POSITIVE_INFINITY, 4000))
        assertNull(RiskPolicy.windGustOrNull(-1.0, 4000))
        assertNull(RiskPolicy.windGustOrNull(400.0, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.windGustOrNull(38.0, 4000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.windGustOrNull(50.0, 4000))

        assertNull(RiskPolicy.windOrNull(null, null, 4000))
        assertEquals(RiskLevel.SAFE, RiskPolicy.windOrNull(10.0, null, 4000))
        assertEquals(RiskLevel.DANGER, RiskPolicy.windOrNull(null, 50.0, 4000))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.windOrNull(25.0, 10.0, 4000))

        assertNull(RiskPolicy.coldAirOrNull(null))
        assertNull(RiskPolicy.coldAirOrNull(Double.NaN))
        assertNull(RiskPolicy.coldAirOrNull(-91.0))
        assertNull(RiskPolicy.coldAirOrNull(61.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.coldAirOrNull(0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.coldAirOrNull(-5.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.coldAirOrNull(-20.0))

        assertNull(RiskPolicy.coldApparentOrNull(null))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.coldApparentOrNull(-8.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.coldApparentOrNull(-18.0))

        assertNull(RiskPolicy.coldOrNull(null, null))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.coldOrNull(0.0, -8.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.coldOrNull(-20.0, null))

        assertNull(RiskPolicy.heatAirOrNull(null))
        assertNull(RiskPolicy.heatAirOrNull(61.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.heatAirOrNull(30.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.heatAirOrNull(35.0))

        assertNull(RiskPolicy.heatApparentOrNull(null))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.heatApparentOrNull(33.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.heatApparentOrNull(40.0))

        assertNull(RiskPolicy.heatOrNull(null, null))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.heatOrNull(30.0, null))
        assertEquals(RiskLevel.DANGER, RiskPolicy.heatOrNull(null, 40.0))

        assertNull(RiskPolicy.apparentOrNull(null))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.apparentOrNull(-8.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.apparentOrNull(-18.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.apparentOrNull(33.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.apparentOrNull(40.0))

        assertNull(RiskPolicy.temperatureOrNull(null, null))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.temperatureOrNull(30.0, 20.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.temperatureOrNull(-20.0, 0.0))

        assertNull(RiskPolicy.oxygenOrNull(null))
        assertNull(RiskPolicy.oxygenOrNull(Double.NaN))
        assertNull(RiskPolicy.oxygenOrNull(-1.0))
        assertNull(RiskPolicy.oxygenOrNull(121.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.oxygenOrNull(59.9))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.oxygenOrNull(60.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.oxygenOrNull(74.9))
        assertEquals(RiskLevel.SAFE, RiskPolicy.oxygenOrNull(75.0))

        assertNull(RiskPolicy.precipitationOrNull(null, null))
        assertNull(RiskPolicy.precipitationOrNull(0, null))
        assertNull(RiskPolicy.precipitationOrNull(null, 0.0))
        assertNull(RiskPolicy.precipitationOrNull(150, 0.0))
        assertNull(RiskPolicy.precipitationOrNull(0, -1.0))
        assertNull(RiskPolicy.precipitationOrNull(0, 0.0, humidityPct = 150.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.precipitationOrNull(0, 0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitationOrNull(40, 0.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitationOrNull(80, 0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitationOrNull(0, 1.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitationOrNull(0, 5.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.precipitationOrNull(0, 0.0, humidityPct = 96.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitationOrNull(0, 3.0, humidityPct = 96.0))
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.precipitationOrNull(null, null, isFreezingRain = true)
        )
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.precipitationOrNull(0, 5.0, period = RiskPolicy.Period.DAILY)
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.precipitationOrNull(0, 15.0, period = RiskPolicy.Period.DAILY)
        )

        assertNull(RiskPolicy.precipitationProbabilityOrNull(null))
        assertNull(RiskPolicy.precipitationProbabilityOrNull(-1))
        assertNull(RiskPolicy.precipitationProbabilityOrNull(101))
        assertEquals(RiskLevel.SAFE, RiskPolicy.precipitationProbabilityOrNull(0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.precipitationProbabilityOrNull(40))
        assertEquals(RiskLevel.DANGER, RiskPolicy.precipitationProbabilityOrNull(80))

        assertNull(RiskPolicy.snowfallOrNull(null))
        assertNull(RiskPolicy.snowfallOrNull(Double.NaN))
        assertNull(RiskPolicy.snowfallOrNull(-1.0))
        assertNull(RiskPolicy.snowfallOrNull(501.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.snowfallOrNull(0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.snowfallOrNull(1.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.snowfallOrNull(3.0))
        assertEquals(
            RiskLevel.CAUTION,
            RiskPolicy.snowfallOrNull(5.0, RiskPolicy.Period.DAILY)
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskPolicy.snowfallOrNull(25.0, RiskPolicy.Period.DAILY)
        )

        assertNull(RiskPolicy.dewPointSpreadOrNull(null, 0.0))
        assertNull(RiskPolicy.dewPointSpreadOrNull(1.0, null))
        assertNull(RiskPolicy.dewPointSpreadOrNull(Double.NaN, 0.0))
        assertNull(RiskPolicy.dewPointSpreadOrNull(-21.0, 0.0))
        assertNull(RiskPolicy.dewPointSpreadOrNull(151.0, 0.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.dewPointSpreadOrNull(1.0, 0.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.dewPointSpreadOrNull(1.5, 0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.dewPointSpreadOrNull(1.5, 5.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.dewPointSpreadOrNull(3.0, 5.0))

        assertNull(RiskPolicy.capeOrNull(null))
        assertNull(RiskPolicy.capeOrNull(Double.NaN))
        assertNull(RiskPolicy.capeOrNull(-1.0))
        assertNull(RiskPolicy.capeOrNull(8001.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.capeOrNull(0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.capeOrNull(400.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.capeOrNull(1000.0))

        assertNull(RiskPolicy.thunderOrNull(null))
        assertNull(RiskPolicy.thunderOrNull(-1))
        assertNull(RiskPolicy.thunderOrNull(100))
        assertEquals(RiskLevel.SAFE, RiskPolicy.thunderOrNull(0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.thunderOrNull(95))
        assertEquals(RiskLevel.DANGER, RiskPolicy.thunderOrNull(99))

        assertNull(RiskPolicy.lightningPotentialOrNull(null))
        assertNull(RiskPolicy.lightningPotentialOrNull(Double.NaN))
        assertNull(RiskPolicy.lightningPotentialOrNull(-1.0))
        assertEquals(RiskLevel.SAFE, RiskPolicy.lightningPotentialOrNull(0.0))
        assertEquals(RiskLevel.CAUTION, RiskPolicy.lightningPotentialOrNull(10.0))
        assertEquals(RiskLevel.DANGER, RiskPolicy.lightningPotentialOrNull(150.0))
    }

    @Test
    fun strictAdjustedCurrentPreservesUnknownObservations() {
        val corrupt = CurrentWeather(
            time = "2026-12-25T10:00",
            temperature2m = Double.NaN,
            relativeHumidity2m = -5.0,
            apparentTemperature = Double.NaN,
            weatherCode = 999,
            windSpeed10m = Double.NaN,
            windSpeed80m = Double.NaN,
            windGusts10m = Double.NaN,
            surfacePressure = 5.0,
            pressureMsl = 2000.0,
            freezingLevelHeight = -1.0
        )
        val adjusted = MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
            cur = corrupt,
            hourly = null,
            mountainAltitude = 3000,
            targetAltitude = 4000,
            mountainName = "Test Peak",
            lat = 35.7,
            lon = 51.4,
            apiUtcOffsetSeconds = 12600
        )
        assertTrue(adjusted.temperature2m.isNaN())
        assertNull(adjusted.apparentTemperature)
        assertNull(adjusted.relativeHumidity2m)
        assertNull(adjusted.dewPoint2m)
        assertTrue(adjusted.windSpeed10m.isNaN())
        assertNull(adjusted.windSpeed80m)
        assertNull(adjusted.windGusts10m)
        assertNull(adjusted.surfacePressure)
        assertEquals(WeatherCodeHelper.UNKNOWN_CODE, adjusted.weatherCode)

        val validWind = CurrentWeather(
            time = "2026-12-25T10:00",
            temperature2m = 5.0,
            relativeHumidity2m = 60.0,
            weatherCode = 61,
            windSpeed10m = 30.0,
            windGusts10m = Double.NaN,
            surfacePressure = 900.0,
            pressureMsl = 1013.25
        )
        val corruptGust = MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
            cur = validWind,
            hourly = null,
            mountainAltitude = 3000,
            targetAltitude = 3000,
            mountainName = "Test Peak",
            lat = 35.7,
            lon = 51.4,
            apiUtcOffsetSeconds = 12600
        )
        assertNull(corruptGust.windGusts10m)
        assertEquals(30.0, corruptGust.windSpeed10m, 0.001)
        assertEquals(61, corruptGust.weatherCode)

        val missingGust = MountaineeringHelper.createAdjustedCurrentWeatherForAltitude(
            cur = validWind.copy(windGusts10m = null),
            hourly = null,
            mountainAltitude = 3000,
            targetAltitude = 3000,
            mountainName = "Test Peak",
            lat = 35.7,
            lon = 51.4,
            apiUtcOffsetSeconds = 12600
        )
        assertNotNull(missingGust.windGusts10m)
        assertEquals(40.5, missingGust.windGusts10m!!, 0.001)

        assertNull(MountaineeringHelper.validFreezingLevelMeters(null))
        assertNull(MountaineeringHelper.validFreezingLevelMeters(Double.NaN))
        assertNull(MountaineeringHelper.validFreezingLevelMeters(-1.0))
        assertNull(MountaineeringHelper.validFreezingLevelMeters(12001.0))
        assertEquals(0.0, MountaineeringHelper.validFreezingLevelMeters(0.0)!!, 0.001)
        assertEquals(4500.0, MountaineeringHelper.validFreezingLevelMeters(4500.0)!!, 0.001)

        assertNull(MountaineeringHelper.estimateFreezingLevelOrNull(null, 3000))
        assertNull(MountaineeringHelper.estimateFreezingLevelOrNull(Double.NaN, 3000))
        assertNull(MountaineeringHelper.estimateFreezingLevelOrNull(61.0, 3000))
        assertNull(MountaineeringHelper.estimateFreezingLevelOrNull(-91.0, 3000))
        assertEquals(3000, MountaineeringHelper.estimateFreezingLevelOrNull(0.0, 3000))
        assertEquals(4540, MountaineeringHelper.estimateFreezingLevelOrNull(10.0, 3000))

        assertEquals(WeatherCodeHelper.UNKNOWN_CODE, WeatherCodeHelper.normalizeWeatherCode(null))
        assertEquals(WeatherCodeHelper.UNKNOWN_CODE, WeatherCodeHelper.normalizeWeatherCode(-1))
        assertEquals(WeatherCodeHelper.UNKNOWN_CODE, WeatherCodeHelper.normalizeWeatherCode(999))
        assertEquals(0, WeatherCodeHelper.normalizeWeatherCode(0))
        assertEquals(99, WeatherCodeHelper.normalizeWeatherCode(99))
        assertFalse(WeatherCodeHelper.isPrecipitationCode(0))
        assertFalse(WeatherCodeHelper.isPrecipitationCode(WeatherCodeHelper.UNKNOWN_CODE))
        assertTrue(WeatherCodeHelper.isPrecipitationCode(61))
        assertTrue(WeatherCodeHelper.isPrecipitationCode(71))
        assertTrue(WeatherCodeHelper.isPrecipitationCode(95))
    }
}
