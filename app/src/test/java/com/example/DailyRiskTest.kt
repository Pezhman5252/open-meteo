package com.example

import com.example.ui.risk.RiskAggregation
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import com.example.ui.screens.evaluateDailyRisks
import com.example.ui.screens.evaluateHourlyRisks
import com.example.ui.screens.mergeDailyRisk
import com.example.ui.screens.mergeDailyRisks
import com.example.ui.util.SafetyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRiskTest {

    private fun daily(
        tempMax: Double? = 15.0,
        tempMin: Double? = 5.0,
        appMin: Double? = 5.0,
        appMax: Double? = 15.0,
        wind: Double? = 10.0,
        gust: Double? = 20.0,
        altitude: Int = 4000,
        prob: Int? = 0,
        precipSum: Double? = 0.0,
        snowfall: Double? = 0.0,
        weatherCode: Int? = 0,
        uv: Double? = 1.0,
        humidityPct: Double? = null
    ) = evaluateDailyRisks(
        tempMaxC = tempMax,
        tempMinC = tempMin,
        apparentMinC = appMin,
        apparentMaxC = appMax,
        windSpeedMaxKmh = wind,
        windGustMaxKmh = gust,
        altitudeM = altitude,
        precipitationProbabilityMaxPct = prob,
        precipitationSumMm = precipSum,
        snowfallSumCm = snowfall,
        weatherCode = weatherCode,
        uvIndex = uv,
        humidityPct = humidityPct
    )

    private fun hourly(
        tempC: Double = 10.0,
        apparentC: Double = 10.0,
        wind: Double = 10.0,
        gust: Double = 20.0,
        altitude: Int = 4000,
        humidity: Double = 50.0,
        precipMm: Double = 0.0,
        prob: Int = 0,
        snowfallCm: Double = 0.0,
        visibility: Double? = 10000.0,
        cloud: Double? = 20.0,
        freezing: Double? = 5000.0,
        uv: Double = 1.0,
        cape: Double = 100.0,
        weatherCode: Int = 0,
        pressure: Double = RiskPolicy.standardPressureAt(altitude)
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
        isNight = false,
        capeJKg = cape,
        weatherCode = weatherCode,
        pressureHpa = pressure
    )

    @Test
    fun calmDayIsSafeAndUnknownHourlyMetricsStayNull() {
        val r = daily()
        assertEquals(RiskLevel.SAFE, r.wind)
        assertEquals(RiskLevel.SAFE, r.gust)
        assertEquals(RiskLevel.SAFE, r.temperature)
        assertEquals(RiskLevel.SAFE, r.apparent)
        assertEquals(RiskLevel.SAFE, r.precipitation)
        assertEquals(RiskLevel.SAFE, r.snowfall)
        assertEquals(RiskLevel.SAFE, r.uv)
        assertEquals(RiskLevel.SAFE, r.thunder)
        assertNull(r.visibility)
        assertNull(r.humidity)
        assertNull(r.freezing)
        assertNull(r.cape)
        assertNull(r.pressure)
        assertEquals(RiskLevel.SAFE, r.overall)
    }

    @Test
    fun windAndThunderAndUvUseCentralBands() {
        // 4000 m: caution 25 / gust 38, danger 35 / gust 50.
        assertEquals(RiskLevel.SAFE, daily(wind = 24.9, gust = 37.9).wind)
        assertEquals(RiskLevel.CAUTION, daily(wind = 25.0, gust = 20.0).wind)
        assertEquals(RiskLevel.DANGER, daily(wind = 10.0, gust = 50.0).wind)
        assertEquals(RiskLevel.CAUTION, daily(wind = 10.0, gust = 38.0).gust)
        assertEquals(RiskLevel.DANGER, daily(wind = 10.0, gust = 50.0).gust)

        // 1500 m: caution 40 / gust 55, danger 60 / gust 80.
        assertEquals(RiskLevel.SAFE, daily(wind = 35.0, gust = 50.0, altitude = 1500).wind)
        assertEquals(RiskLevel.CAUTION, daily(wind = 40.0, gust = 20.0, altitude = 1500).wind)
        assertEquals(RiskLevel.DANGER, daily(wind = 10.0, gust = 80.0, altitude = 1500).wind)

        assertEquals(RiskLevel.SAFE, daily(weatherCode = 61).thunder)
        assertEquals(RiskLevel.DANGER, daily(weatherCode = 95).thunder)
        assertEquals(RiskLevel.SAFE, daily(uv = 2.9).uv)
        assertEquals(RiskLevel.CAUTION, daily(uv = 3.0).uv)
        assertEquals(RiskLevel.DANGER, daily(uv = 8.0).uv)
    }

    @Test
    fun temperatureCoversColdAndHeatAcrossDailyRange() {
        // Air temperature alone.
        assertEquals(RiskLevel.CAUTION, daily(tempMin = -5.0, appMin = -5.0).temperature)
        assertEquals(RiskLevel.DANGER, daily(tempMin = -20.0, appMin = -20.0).temperature)
        assertEquals(RiskLevel.CAUTION, daily(tempMax = 30.0, appMax = 30.0).temperature)
        assertEquals(RiskLevel.DANGER, daily(tempMax = 35.0, appMax = 35.0).temperature)

        // Apparent temperature thresholds: cold -8 / -18, heat 33 / 40.
        val coldApparent = daily(tempMin = 0.0, appMin = -18.0, tempMax = 5.0, appMax = 5.0)
        assertEquals(RiskLevel.DANGER, coldApparent.temperature)
        assertEquals(RiskLevel.DANGER, coldApparent.apparent)

        val heatApparent = daily(tempMin = 20.0, appMin = 20.0, tempMax = 20.0, appMax = 40.0)
        assertEquals(RiskLevel.DANGER, heatApparent.temperature)
        assertEquals(RiskLevel.DANGER, heatApparent.apparent)

        val warmCaution = daily(tempMin = 20.0, appMin = 20.0, tempMax = 20.0, appMax = 33.0)
        assertEquals(RiskLevel.CAUTION, warmCaution.temperature)
        assertEquals(RiskLevel.CAUTION, warmCaution.apparent)
    }

    @Test
    fun precipitationUsesDailyBandsAndFreezingRainRule() {
        assertEquals(RiskLevel.SAFE, daily(prob = 39, precipSum = 4.9).precipitation)
        assertEquals(RiskLevel.CAUTION, daily(prob = 40, precipSum = 0.0).precipitation)
        assertEquals(RiskLevel.DANGER, daily(prob = 80, precipSum = 0.0).precipitation)
        assertEquals(RiskLevel.SAFE, daily(prob = 0, precipSum = 4.9).precipitation)
        assertEquals(RiskLevel.CAUTION, daily(prob = 0, precipSum = 5.0).precipitation)
        assertEquals(RiskLevel.DANGER, daily(prob = 0, precipSum = 15.0).precipitation)
        assertEquals(RiskLevel.DANGER, daily(weatherCode = 56, prob = 0, precipSum = 0.1).precipitation)

        // A 5 mm day is only caution; hourly 5 mm is danger. Daily uses daily bands.
        assertEquals(RiskLevel.CAUTION, daily(precipSum = 5.0).precipitation)
        assertEquals(RiskLevel.DANGER, hourly(precipMm = 5.0).precipitation)
    }

    @Test
    fun snowfallUsesDailyBandsAndEffectiveSnowFallback() {
        assertEquals(RiskLevel.SAFE, daily(snowfall = 4.9).snowfall)
        assertEquals(RiskLevel.CAUTION, daily(snowfall = 5.0).snowfall)
        assertEquals(RiskLevel.DANGER, daily(snowfall = 25.0).snowfall)

        // 7 mm of precipitation at -1°C becomes 5.6 cm of fresh snow -> caution.
        assertEquals(RiskLevel.CAUTION, daily(snowfall = 0.0, tempMin = -1.0, precipSum = 7.0).snowfall)
        // Above freezing, missing snowfall is not invented.
        assertEquals(RiskLevel.SAFE, daily(snowfall = 0.0, tempMin = 5.0, precipSum = 20.0).snowfall)
    }

    @Test
    fun dailySnowPhaseUsesWetBulbWhenHumidityIsProvided() {
        // Dry air temperature 1°C is above the old 0.5°C cutoff, but at 90%
        // humidity the wet-bulb temperature (~0.1°C) confirms snow.
        val wetBulbSnow = daily(
            snowfall = 0.0,
            tempMin = 1.0,
            precipSum = 7.0,
            humidityPct = 90.0
        )
        assertEquals(RiskLevel.CAUTION, wetBulbSnow.snowfall)

        // Saturated air at 1°C has wet-bulb above 0.5°C, so no snow is invented.
        val saturatedRain = daily(
            snowfall = 0.0,
            tempMin = 1.0,
            precipSum = 7.0,
            humidityPct = 100.0
        )
        assertEquals(RiskLevel.SAFE, saturatedRain.snowfall)

        // An explicit API snowfall observation always wins over phase derivation.
        val explicitSnow = daily(
            snowfall = 30.0,
            tempMin = 20.0,
            precipSum = 0.0,
            humidityPct = 20.0
        )
        assertEquals(RiskLevel.DANGER, explicitSnow.snowfall)

        // Without humidity the legacy dry-bulb fallback remains compatible.
        val legacy = daily(snowfall = 0.0, tempMin = 1.0, precipSum = 7.0)
        assertEquals(RiskLevel.SAFE, legacy.snowfall)
    }

    @Test
    fun worstHourWithinDayPromotesDailyOverallAndFeedsAllMetrics() {
        val calmDay = daily()
        assertEquals(RiskLevel.SAFE, calmDay.overall)

        val withStormHour = mergeDailyRisk(calmDay, hourly(weatherCode = 99))
        assertEquals(RiskLevel.DANGER, withStormHour.thunder)
        assertEquals(RiskLevel.DANGER, withStormHour.overall)

        val withDangerousHour = mergeDailyRisk(
            calmDay,
            hourly(
                wind = 35.0,
                humidity = 90.0,
                visibility = 900.0,
                cape = 1000.0,
                pressure = RiskPolicy.standardPressureAt(4000) - 25.0
            )
        )
        assertEquals(RiskLevel.DANGER, withDangerousHour.wind)
        assertEquals(RiskLevel.DANGER, withDangerousHour.humidity)
        assertEquals(RiskLevel.DANGER, withDangerousHour.visibility)
        assertEquals(RiskLevel.DANGER, withDangerousHour.cape)
        assertEquals(RiskLevel.DANGER, withDangerousHour.pressure)
        assertEquals(RiskLevel.DANGER, withDangerousHour.overall)
    }

    @Test
    fun mergeKeepsWorstOfEachMetricAndPreservesUnknowns() {
        val a = daily(wind = 25.0, tempMin = -5.0, appMin = -5.0).copy(
            visibility = RiskLevel.CAUTION,
            pressure = null
        )
        val b = daily(tempMax = 35.0, appMax = 35.0, uv = 8.0).copy(
            visibility = RiskLevel.SAFE,
            humidity = RiskLevel.DANGER,
            pressure = RiskLevel.CAUTION
        )
        val merged = mergeDailyRisks(a, b)
        assertEquals(RiskLevel.CAUTION, merged.wind)
        assertEquals(RiskLevel.DANGER, merged.temperature)
        assertEquals(RiskLevel.CAUTION, merged.apparent)
        assertEquals(RiskLevel.SAFE, merged.precipitation)
        assertEquals(RiskLevel.DANGER, merged.uv)
        assertEquals(RiskLevel.CAUTION, merged.visibility)
        assertEquals(RiskLevel.DANGER, merged.humidity)
        assertEquals(RiskLevel.CAUTION, merged.pressure)
        assertNull(merged.freezing)
        assertNull(merged.cape)
        assertEquals(RiskLevel.DANGER, merged.overall)
    }

    @Test
    fun hourlyFreezingRainMarksDailyRiskAsDangerousAndFlagged() {
        val calmDay = daily()
        assertFalse(calmDay.isFreezingRain)

        val freezingHour = hourly(tempC = 0.5, precipMm = 0.2, weatherCode = 66)
        assertTrue(freezingHour.isFreezingRain)
        assertEquals(RiskLevel.DANGER, freezingHour.precipitation)
        val merged = mergeDailyRisk(calmDay, freezingHour)
        assertTrue(merged.isFreezingRain)
        assertEquals(RiskLevel.DANGER, merged.precipitation)
        assertEquals(RiskLevel.DANGER, merged.overall)
    }

    @Test
    fun missingCriticalDailyObservationsStayUnknown() {
        val missing = daily(
            tempMax = null,
            tempMin = null,
            appMin = null,
            appMax = null,
            wind = null,
            gust = null,
            prob = null,
            precipSum = null,
            snowfall = null,
            weatherCode = null,
            uv = null
        )
        assertNull(missing.wind)
        assertNull(missing.gust)
        assertNull(missing.temperature)
        assertNull(missing.apparent)
        assertNull(missing.precipitation)
        assertNull(missing.snowfall)
        assertNull(missing.uv)
        assertNull(missing.thunder)
        assertNull(missing.overall)
    }

    @Test
    fun partialPrecipitationCannotBeCertifiedSafe() {
        // Probability alone can warn, but a low probability with unknown amount
        // cannot certify a dry/safe day.
        assertEquals(RiskLevel.CAUTION, daily(prob = 40, precipSum = null).precipitation)
        assertEquals(RiskLevel.DANGER, daily(prob = 80, precipSum = null).precipitation)
        assertNull(daily(prob = 0, precipSum = null).precipitation)
        assertNull(daily(prob = 39, precipSum = null).precipitation)

        // Amount alone can warn, but an amount below the caution threshold with
        // unknown probability cannot certify safe.
        assertEquals(RiskLevel.CAUTION, daily(prob = null, precipSum = 5.0).precipitation)
        assertEquals(RiskLevel.DANGER, daily(prob = null, precipSum = 15.0).precipitation)
        assertNull(daily(prob = null, precipSum = 0.0).precipitation)

        // Both observations present: safe remains safe.
        assertEquals(RiskLevel.SAFE, daily(prob = 0, precipSum = 0.0).precipitation)
    }

    @Test
    fun missingUvWeatherCodeAndSnowPhaseStayUnknown() {
        val r = daily(uv = null, weatherCode = null)
        assertNull(r.uv)
        assertNull(r.thunder)

        val missingSnowInputs = daily(
            snowfall = null,
            precipSum = null,
            tempMin = -1.0,
            humidityPct = null
        )
        assertNull(missingSnowInputs.snowfall)

        val missingPhase = daily(
            snowfall = null,
            precipSum = 7.0,
            tempMin = null,
            humidityPct = null
        )
        assertNull(missingPhase.snowfall)
    }

    @Test
    fun corruptDailyObservationsStayUnknownAndNeverCertifySafe() {
        val corrupt = daily(
            tempMax = 999.0,
            tempMin = -999.0,
            appMin = Double.NaN,
            appMax = 999.0,
            wind = -5.0,
            gust = Double.NaN,
            prob = 150,
            precipSum = -3.0,
            snowfall = 700.0,
            weatherCode = 150,
            uv = 99.0
        )
        assertNull(corrupt.wind)
        assertNull(corrupt.gust)
        assertNull(corrupt.temperature)
        assertNull(corrupt.apparent)
        assertNull(corrupt.precipitation)
        assertNull(corrupt.snowfall)
        assertNull(corrupt.uv)
        assertNull(corrupt.thunder)
        assertNull(corrupt.overall)
        assertFalse(corrupt.criticalObservationsComplete)

        // Present-but-corrupt probability/amount must not be clamped into a
        // hazard or silently dropped to certify the remaining observation.
        assertNull(daily(prob = 150, precipSum = 10.0).precipitation)
        assertNull(daily(prob = 0, precipSum = -1.0).precipitation)
        assertNull(daily(prob = 101, precipSum = null).precipitation)
    }

    @Test
    fun partialOrIncompleteDaysCannotCertifyOverallSafe() {
        val partialProb = daily(prob = 39, precipSum = null)
        assertNull(partialProb.precipitation)
        assertNull(partialProb.overall)
        assertFalse(partialProb.criticalObservationsComplete)

        val partialAmount = daily(prob = null, precipSum = 0.0)
        assertNull(partialAmount.precipitation)
        assertNull(partialAmount.overall)
        assertFalse(partialAmount.criticalObservationsComplete)

        // Known hazards stay visible even when other critical observations are missing.
        val dangerousPartial = daily(prob = 80, precipSum = null)
        assertEquals(RiskLevel.DANGER, dangerousPartial.precipitation)
        assertEquals(RiskLevel.DANGER, dangerousPartial.overall)

        // Merging an incomplete day into a complete day keeps the overall unknown
        // when the worst known metric would otherwise be SAFE.
        val mergedIncomplete = mergeDailyRisks(daily(), partialProb)
        assertFalse(mergedIncomplete.criticalObservationsComplete)
        assertNull(mergedIncomplete.overall)
    }

    @Test
    fun centralDailyRiskOverridesGreenEngineStatus() {
        val dailyRisk = daily(precipSum = 20.0)
        assertEquals(
            RiskLevel.DANGER,
            RiskAggregation.combine(SafetyStatus.GREEN, listOf(dailyRisk.overall))
        )
        val cautionDay = daily(wind = 25.0)
        assertEquals(
            RiskLevel.CAUTION,
            RiskAggregation.combine(SafetyStatus.GREEN, listOf(cautionDay.overall))
        )
        // Engine danger is never downgraded by a calm central evaluation.
        assertEquals(
            RiskLevel.DANGER,
            RiskAggregation.combine(SafetyStatus.RED, listOf(daily().overall))
        )
    }
}
