package com.example.ui.risk

import kotlin.math.pow

/**
 * Central threshold policy: turns a raw measurement into a [RiskLevel].
 *
 * Rules:
 * - One metric has exactly one threshold definition for the whole app.
 * - Wind thresholds are altitude-aware because thin air and exposure make the
 *   same speed far more dangerous on a high summit than on a low ridge.
 * - Methods that can receive missing data return `null` ("unknown") instead of
 *   [RiskLevel.SAFE], so the UI can render a neutral tone.
 * - Boundaries are inclusive by default: a value exactly on a threshold belongs
 *   to the more severe level. Deliberate strict exceptions (documented next to
 *   each rule) use `>` or `<` where the physical hazard starts only above/below
 *   the limit: oxygen (<60 / <75), humidity (>85 / >95 / >80), saturation
 *   (>95% and >2 mm), visibility cloud rules (>65 and cloud>85 && vis<1500),
 *   dew-point spread (<), freezing level (< altitude / <300 m), absolute
 *   pressure drop vs ISA (>10 / >20 hPa), daylight (<3 h), and alpine window
 *   (<12 h). Pressure-trend bands (3 h >=1/>=2, 12 h >=2.5/>=5 hPa) stay
 *   inclusive.
 */
object RiskPolicy {

    /** Forecast aggregation window for precipitation/snowfall totals. */
    enum class Period { HOURLY, DAILY }

    // ---------- Wind ----------
    private const val HIGH_ALTITUDE_M = 3500
    private const val MID_ALTITUDE_M = 2000

    // Low band (< 2000 m) and mid band (2000..3500 m) converge toward the
    // high band (> 3500 m) thresholds below.
    private data class WindThresholds(
        val cautionSpeed: Double,
        val dangerSpeed: Double,
        val cautionGust: Double,
        val dangerGust: Double
    )

    // ---------- Temperature ----------
    private const val COLD_CAUTION_AIR_C = -5.0
    private const val COLD_DANGER_AIR_C = -20.0
    private const val COLD_CAUTION_APPARENT_C = -8.0
    private const val COLD_DANGER_APPARENT_C = -18.0
    private const val HEAT_CAUTION_AIR_C = 30.0
    private const val HEAT_DANGER_AIR_C = 35.0
    private const val HEAT_CAUTION_APPARENT_C = 33.0
    private const val HEAT_DANGER_APPARENT_C = 40.0

    // ---------- Oxygen ----------
    private const val OXYGEN_DANGER_PCT = 60.0
    private const val OXYGEN_CAUTION_PCT = 75.0

    // ---------- Precipitation ----------
    private const val PROB_CAUTION_PCT = 40
    private const val PROB_DANGER_PCT = 80
    private const val PRECIP_HOURLY_CAUTION_MM = 1.0
    private const val PRECIP_HOURLY_DANGER_MM = 5.0
    private const val PRECIP_DAILY_CAUTION_MM = 5.0
    private const val PRECIP_DAILY_DANGER_MM = 15.0
    private const val SATURATED_HUMIDITY_PCT = 95.0
    private const val SATURATED_PRECIP_MM = 2.0

    // ---------- Snowfall (fresh snow depth) ----------
    private const val SNOW_HOURLY_CAUTION_CM = 1.0
    private const val SNOW_HOURLY_DANGER_CM = 3.0
    private const val SNOW_DAILY_CAUTION_CM = 5.0
    private const val SNOW_DAILY_DANGER_CM = 25.0

    // ---------- UV (WHO / WMO scale) ----------
    private const val UV_CAUTION = 3.0
    private const val UV_DANGER = 8.0

    // ---------- Visibility / cloud ----------
    private const val VIS_DANGER_M = 1000.0
    private const val VIS_DANGER_WITH_HEAVY_CLOUD_M = 1500.0
    private const val VIS_CAUTION_M = 4000.0
    private const val CLOUD_CAUTION_PCT = 65.0
    private const val CLOUD_DANGER_PCT = 85.0

    // ---------- Humidity ----------
    private const val HUMIDITY_CAUTION_PCT = 85.0
    private const val HUMIDITY_FOG_PCT = 95.0
    private const val HUMIDITY_FOG_CLOUD_PCT = 80.0

    // ---------- Dew point spread ----------
    private const val SPREAD_DANGER_C = 1.0
    private const val SPREAD_DANGER_FREEZING_C = 2.0
    private const val SPREAD_CAUTION_C = 3.0

    // ---------- CAPE / thunder ----------
    private const val CAPE_CAUTION_JKG = 400.0
    private const val CAPE_DANGER_JKG = 1000.0
    private const val LIGHTNING_POTENTIAL_CAUTION_JKG = 10.0
    private const val LIGHTNING_POTENTIAL_DANGER_JKG = 150.0
    private val THUNDER_CODES = 95..99

    // ---------- Freezing level ----------
    private const val FREEZING_CAUTION_BUFFER_M = 300.0

    // ---------- Pressure ----------
    private const val PRESSURE_CAUTION_DROP_HPA = 10.0
    private const val PRESSURE_DANGER_DROP_HPA = 20.0
    private const val PRESSURE_TREND_3H_CAUTION_DROP_HPA = 1.0
    private const val PRESSURE_TREND_3H_DANGER_DROP_HPA = 2.0
    private const val PRESSURE_TREND_12H_CAUTION_DROP_HPA = 2.5
    private const val PRESSURE_TREND_12H_DANGER_DROP_HPA = 5.0
    private const val ISA_BASE_PRESSURE_HPA = 1013.25
    private const val ISA_LAPSE_FACTOR = 0.0000225577
    private const val ISA_EXPONENT = 5.25588
    private const val MAX_ALTITUDE_FOR_ISA_M = 44_000

    // ---------- Hazard indices (0..100) ----------
    private const val HAZARD_CAUTION = 30
    private const val HAZARD_DANGER = 60

    // ---------- Golden climbing window (safe hours per day) ----------
    private const val GOLDEN_WINDOW_SAFE_HOURS = 8
    private const val GOLDEN_WINDOW_CAUTION_HOURS = 4

    // ---------- Daylight / alpine dispatch ----------
    private const val DAYLIGHT_CAUTION_REMAINING_HOURS = 3.0
    private const val ALPINE_PRE_WINDOW_CAUTION_HOURS = 12.0

    // ---------- Moonlight navigation ----------
    private const val MOONLIGHT_SAFE_PCT = 45.0
    private const val MOONLIGHT_CAUTION_PCT = 15.0

    /**
     * Combined wind risk from sustained speed and gusts at the climb altitude.
     * Bands:
     * - > 3500 m : caution 25 / gusts 38, danger 35 / gusts 50
     * - 2000..3500 m : caution 30 / gusts 45, danger 45 / gusts 65
     * - <= 2000 m : caution 40 / gusts 55, danger 60 / gusts 80
     */
    fun wind(speedKmh: Double, gustsKmh: Double, altitudeM: Int): RiskLevel =
        mostSevere(windSpeed(speedKmh, altitudeM), windGust(gustsKmh, altitudeM))

    /** Wind risk from the sustained wind speed alone at [altitudeM]. */
    fun windSpeed(speedKmh: Double, altitudeM: Int): RiskLevel {
        val t = windThresholds(altitudeM)
        return when {
            speedKmh >= t.dangerSpeed -> RiskLevel.DANGER
            speedKmh >= t.cautionSpeed -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /** Wind risk from gusts alone at [altitudeM]. */
    fun windGust(gustsKmh: Double, altitudeM: Int): RiskLevel {
        val t = windThresholds(altitudeM)
        return when {
            gustsKmh >= t.dangerGust -> RiskLevel.DANGER
            gustsKmh >= t.cautionGust -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /**
     * Continuous 0..100 wind severity score anchored to the same altitude-aware
     * thresholds as [wind]/[windSpeed]/[windGust]. The score starts at zero at
     * the caution threshold, reaches the hazard danger band (60) exactly at the
     * policy danger threshold, and rises toward 100 beyond it.
     */
    fun windRiskScore(speedKmh: Double, gustsKmh: Double, altitudeM: Int): Int {
        val t = windThresholds(altitudeM)
        val speed = if (speedKmh.isFinite()) speedKmh.coerceAtLeast(0.0) else 0.0
        val gusts = if (gustsKmh.isFinite()) gustsKmh.coerceAtLeast(0.0) else 0.0
        val effectiveGusts = maxOf(gusts, speed * 1.30)

        fun score(value: Double, caution: Double, danger: Double): Int {
            val gap = (danger - caution).coerceAtLeast(1.0)
            return when {
                value <= caution -> 0
                value < danger -> (60.0 * (value - caution) / gap).toInt()
                value < danger + gap -> (60.0 + 25.0 * (value - danger) / gap).toInt()
                else -> minOf(100, (85.0 + 15.0 * (value - danger - gap) / (2.0 * gap)).toInt())
            }
        }

        val speedRisk = score(speed, t.cautionSpeed, t.dangerSpeed)
        val gustRisk = score(effectiveGusts, t.cautionGust, t.dangerGust)
        return maxOf(speedRisk, gustRisk).coerceIn(0, 100)
    }

    /** Cold risk from the actual air temperature alone. */
    fun coldAir(airC: Double): RiskLevel = when {
        airC <= COLD_DANGER_AIR_C -> RiskLevel.DANGER
        airC <= COLD_CAUTION_AIR_C -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /** Cold risk from the apparent (wind-chill) temperature alone. */
    fun coldApparent(apparentC: Double): RiskLevel = when {
        apparentC <= COLD_DANGER_APPARENT_C -> RiskLevel.DANGER
        apparentC <= COLD_CAUTION_APPARENT_C -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /** Cold risk alone (air temperature and wind-chill / apparent temperature). */
    fun cold(airC: Double, apparentC: Double): RiskLevel =
        mostSevere(coldAir(airC), coldApparent(apparentC))

    /** Heat risk from the actual air temperature alone. */
    fun heatAir(airC: Double): RiskLevel = when {
        airC >= HEAT_DANGER_AIR_C -> RiskLevel.DANGER
        airC >= HEAT_CAUTION_AIR_C -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /** Heat risk from the apparent (heat-index) temperature alone. */
    fun heatApparent(apparentC: Double): RiskLevel = when {
        apparentC >= HEAT_DANGER_APPARENT_C -> RiskLevel.DANGER
        apparentC >= HEAT_CAUTION_APPARENT_C -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /** Heat risk alone (air temperature and apparent / heat-index temperature). */
    fun heat(airC: Double, apparentC: Double): RiskLevel =
        mostSevere(heatAir(airC), heatApparent(apparentC))

    /**
     * Apparent (feels-like) temperature risk covering both wind-chill cold and
     * heat-index heat, independent of the actual air temperature.
     */
    fun apparent(apparentC: Double): RiskLevel =
        mostSevere(coldApparent(apparentC), heatApparent(apparentC))

    /** Air + apparent (wind-chill) temperature risk, covering both cold and heat. */
    fun temperature(airC: Double, apparentC: Double): RiskLevel =
        mostSevere(cold(airC, apparentC), heat(airC, apparentC))

    /** Effective oxygen percentage relative to sea level. */
    fun oxygen(percent: Double): RiskLevel = when {
        percent < OXYGEN_DANGER_PCT -> RiskLevel.DANGER
        percent < OXYGEN_CAUTION_PCT -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /**
     * Rain/precipitation risk.
     *
     * @param probabilityPct precipitation probability (0..100) when available.
     * @param amountMm accumulated amount for [period].
     * @param isFreezingRain freezing rain / verglas is always [RiskLevel.DANGER].
     * @param humidityPct saturated air (RH > 95%) with > 2 mm is [RiskLevel.DANGER].
     */
    fun precipitation(
        probabilityPct: Int?,
        amountMm: Double,
        isFreezingRain: Boolean = false,
        period: Period = Period.HOURLY,
        humidityPct: Double? = null
    ): RiskLevel {
        val amount = if (amountMm.isFinite()) amountMm.coerceAtLeast(0.0) else 0.0
        val probability = probabilityPct?.coerceIn(0, 100)
        val dangerMm = if (period == Period.DAILY) PRECIP_DAILY_DANGER_MM else PRECIP_HOURLY_DANGER_MM
        val cautionMm = if (period == Period.DAILY) PRECIP_DAILY_CAUTION_MM else PRECIP_HOURLY_CAUTION_MM

        return when {
            isFreezingRain -> RiskLevel.DANGER
            humidityPct != null && humidityPct.isFinite() &&
                humidityPct > SATURATED_HUMIDITY_PCT && amount > SATURATED_PRECIP_MM -> RiskLevel.DANGER
            probability != null && probability >= PROB_DANGER_PCT -> RiskLevel.DANGER
            amount >= dangerMm -> RiskLevel.DANGER
            probability != null && probability >= PROB_CAUTION_PCT -> RiskLevel.CAUTION
            amount >= cautionMm -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /** Fresh snowfall depth risk for [period]. */
    fun snowfall(amountCm: Double, period: Period = Period.HOURLY): RiskLevel {
        val amount = if (amountCm.isFinite()) amountCm.coerceAtLeast(0.0) else 0.0
        val danger = if (period == Period.DAILY) SNOW_DAILY_DANGER_CM else SNOW_HOURLY_DANGER_CM
        val caution = if (period == Period.DAILY) SNOW_DAILY_CAUTION_CM else SNOW_HOURLY_CAUTION_CM
        return when {
            amount >= danger -> RiskLevel.DANGER
            amount >= caution -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /** UV index risk; at night or with zero radiation the level is always safe. */
    fun uv(index: Double, isNight: Boolean = false): RiskLevel {
        if (isNight || !index.isFinite() || index <= 0.0) return RiskLevel.SAFE
        return when {
            index >= UV_DANGER -> RiskLevel.DANGER
            index >= UV_CAUTION -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /**
     * Visibility / cloud risk. Returns `null` when both inputs are unavailable
     * so unknown data is shown neutral rather than green.
     */
    fun visibility(meters: Double?, cloudCoverPct: Double? = null): RiskLevel? {
        val vis = meters?.takeIf { it.isFinite() && it >= 0.0 }
        val cloud = cloudCoverPct?.takeIf { it.isFinite() && it >= 0.0 }

        if (vis == null && cloud == null) return null

        if (vis != null) {
            return when {
                vis <= VIS_DANGER_M -> RiskLevel.DANGER
                cloud != null && cloud > CLOUD_DANGER_PCT && vis < VIS_DANGER_WITH_HEAVY_CLOUD_M -> RiskLevel.DANGER
                vis <= VIS_CAUTION_M -> RiskLevel.CAUTION
                cloud != null && cloud > CLOUD_CAUTION_PCT -> RiskLevel.CAUTION
                else -> RiskLevel.SAFE
            }
        }

        return if (cloud!! > CLOUD_CAUTION_PCT) RiskLevel.CAUTION else RiskLevel.SAFE
    }

    /**
     * Relative humidity risk, including whiteout/fog detection when visibility
     * and cloud cover are available.
     */
    fun humidity(
        relativeHumidityPct: Double?,
        visibilityMeters: Double? = null,
        cloudCoverPct: Double? = null
    ): RiskLevel {
        val rh = relativeHumidityPct?.takeIf { it.isFinite() }
        val vis = visibilityMeters?.takeIf { it.isFinite() && it >= 0.0 }
        val cloud = cloudCoverPct?.takeIf { it.isFinite() && it >= 0.0 }

        return when {
            vis != null && vis <= VIS_DANGER_M -> RiskLevel.DANGER
            rh != null && rh > HUMIDITY_FOG_PCT && cloud != null && cloud > HUMIDITY_FOG_CLOUD_PCT -> RiskLevel.DANGER
            rh != null && rh > HUMIDITY_CAUTION_PCT -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /**
     * Dew-point spread (air temperature minus dew point): a small spread means
     * saturation, fog and ice accumulation; at/below freezing a spread < 2°C is
     * already dangerous.
     */
    fun dewPointSpread(spreadC: Double, airC: Double): RiskLevel = when {
        spreadC < SPREAD_DANGER_C -> RiskLevel.DANGER
        spreadC < SPREAD_DANGER_FREEZING_C && airC <= 0.0 -> RiskLevel.DANGER
        spreadC < SPREAD_CAUTION_C -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /** Convective available potential energy (J/kg). */
    fun cape(capeJKg: Double): RiskLevel = when {
        capeJKg >= CAPE_DANGER_JKG -> RiskLevel.DANGER
        capeJKg >= CAPE_CAUTION_JKG -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /** WMO weather code thunderstorm risk. */
    fun thunder(weatherCode: Int): RiskLevel =
        if (weatherCode in THUNDER_CODES) RiskLevel.DANGER else RiskLevel.SAFE

    /**
     * Open-Meteo `lightning_potential` (J/kg). 10 J/kg marks the onset of
     * significant charge separation and 150 J/kg severe convective potential.
     */
    fun lightningPotential(lightningPotentialJKg: Double): RiskLevel = when {
        !lightningPotentialJKg.isFinite() -> RiskLevel.SAFE
        lightningPotentialJKg >= LIGHTNING_POTENTIAL_DANGER_JKG -> RiskLevel.DANGER
        lightningPotentialJKg >= LIGHTNING_POTENTIAL_CAUTION_JKG -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /**
     * Freezing level risk at the climb altitude.
     * Returns `null` when the freezing level is unknown.
     */
    fun freezingLevel(levelMeters: Double?, altitudeM: Int): RiskLevel? {
        if (levelMeters == null || !levelMeters.isFinite() || levelMeters < 0.0) return null
        return when {
            levelMeters < altitudeM -> RiskLevel.DANGER
            levelMeters - altitudeM < FREEZING_CAUTION_BUFFER_M -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /**
     * Surface pressure risk against the expected pressure for that altitude.
     * A deep pressure drop signals an approaching storm.
     * Returns `null` when either value is unknown.
     */
    fun pressure(surfaceHpa: Double?, expectedHpa: Double?): RiskLevel? {
        if (surfaceHpa == null || expectedHpa == null) return null
        if (!surfaceHpa.isFinite() || !expectedHpa.isFinite()) return null
        val drop = expectedHpa - surfaceHpa
        return when {
            drop > PRESSURE_DANGER_DROP_HPA -> RiskLevel.DANGER
            drop > PRESSURE_CAUTION_DROP_HPA -> RiskLevel.CAUTION
            else -> RiskLevel.SAFE
        }
    }

    /** International Standard Atmosphere pressure at [altitudeM]. */
    fun standardPressureAt(altitudeM: Int): Double {
        val h = altitudeM.coerceIn(0, MAX_ALTITUDE_FOR_ISA_M).toDouble()
        return ISA_BASE_PRESSURE_HPA * (1.0 - ISA_LAPSE_FACTOR * h).pow(ISA_EXPONENT)
    }

    /** Convenience overload comparing surface pressure with ISA at [altitudeM]. */
    fun pressureAtAltitude(surfaceHpa: Double?, altitudeM: Int): RiskLevel? =
        pressure(surfaceHpa, standardPressureAt(altitudeM))

    /**
     * 3-hour barometric pressure drop risk. [dropHpa] is positive when the
     * pressure is falling; a rise is always safe.
     */
    fun pressureTrend3h(dropHpa: Double): RiskLevel = when {
        dropHpa >= PRESSURE_TREND_3H_DANGER_DROP_HPA -> RiskLevel.DANGER
        dropHpa >= PRESSURE_TREND_3H_CAUTION_DROP_HPA -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /**
     * 12-hour barometric pressure drop risk. [dropHpa] is positive when the
     * pressure is falling; a rise is always safe.
     */
    fun pressureTrend12h(dropHpa: Double): RiskLevel = when {
        dropHpa >= PRESSURE_TREND_12H_DANGER_DROP_HPA -> RiskLevel.DANGER
        dropHpa >= PRESSURE_TREND_12H_CAUTION_DROP_HPA -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /**
     * Normalized 0..100 hazard index (lightning, avalanche, whiteout, wind,
     * frostbite, UV) mapped onto the shared 30/60 bands used by the composite
     * risk score.
     */
    fun hazardIndex(risk0to100: Int): RiskLevel = when {
        risk0to100 >= HAZARD_DANGER -> RiskLevel.DANGER
        risk0to100 >= HAZARD_CAUTION -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /**
     * Golden climbing window length for a day, in safe window hours:
     * 8+ hours is favorable, 4..7 needs caution, fewer than 4 is danger.
     */
    fun goldenWindow(safeHours: Int): RiskLevel = when {
        safeHours >= GOLDEN_WINDOW_SAFE_HOURS -> RiskLevel.SAFE
        safeHours >= GOLDEN_WINDOW_CAUTION_HOURS -> RiskLevel.CAUTION
        else -> RiskLevel.DANGER
    }

    /**
     * Daylight monitoring status:
     * - unavailable astronomical calculation -> [RiskLevel.DANGER] (error state)
     * - polar day -> [RiskLevel.SAFE]
     * - polar night -> [RiskLevel.DANGER]
     * - daylight with less than 3 hours remaining -> [RiskLevel.CAUTION]
     * - daylight with 3+ hours remaining -> [RiskLevel.SAFE]
     * - darkness while waiting for sunrise -> [RiskLevel.CAUTION]
     */
    fun daylight(
        isAvailable: Boolean,
        isPolarDay: Boolean = false,
        isPolarNight: Boolean = false,
        isCurrentlyDaylight: Boolean = false,
        remainingDaylightHours: Double = 0.0
    ): RiskLevel = when {
        !isAvailable -> RiskLevel.DANGER
        isPolarDay -> RiskLevel.SAFE
        isPolarNight -> RiskLevel.DANGER
        isCurrentlyDaylight ->
            if (remainingDaylightHours < DAYLIGHT_CAUTION_REMAINING_HOURS) RiskLevel.CAUTION else RiskLevel.SAFE
        else -> RiskLevel.CAUTION
    }

    /**
     * Alpine golden-window status for the current moment:
     * - unavailable / polar calculation -> [RiskLevel.DANGER] (error state)
     * - inside the window with hazardous weather -> [RiskLevel.DANGER]
     * - inside the window in safe weather -> [RiskLevel.SAFE]
     * - before the window start within 12 hours -> [RiskLevel.CAUTION]
     * - otherwise (after the turnaround deadline) -> [RiskLevel.DANGER]
     */
    fun alpineWindow(
        isAvailable: Boolean,
        isInside: Boolean = false,
        hasWeatherHazard: Boolean = false,
        hoursUntilStart: Double = 0.0
    ): RiskLevel = when {
        !isAvailable -> RiskLevel.DANGER
        isInside -> if (hasWeatherHazard) RiskLevel.DANGER else RiskLevel.SAFE
        hoursUntilStart < ALPINE_PRE_WINDOW_CAUTION_HOURS -> RiskLevel.CAUTION
        else -> RiskLevel.DANGER
    }

    /**
     * Nighttime lunar illumination risk for climbing navigation.
     * Daylight (`isCurrentlyDaylight = true`) is not applicable and maps to
     * `null` (neutral). Invalid / non-finite data maps to [RiskLevel.DANGER].
     * At night: moon below the horizon is [RiskLevel.DANGER]; effective summit
     * illumination >= 45% is [RiskLevel.SAFE] (favorable), >= 15% requires a
     * headlamp ([RiskLevel.CAUTION]), and below 15% is [RiskLevel.DANGER].
     */
    fun moonlight(
        effectiveIlluminationPercent: Double,
        isMoonInSky: Boolean,
        isCurrentlyDaylight: Boolean,
        isValid: Boolean = true
    ): RiskLevel? = when {
        isCurrentlyDaylight -> null
        !isValid || !effectiveIlluminationPercent.isFinite() -> RiskLevel.DANGER
        !isMoonInSky -> RiskLevel.DANGER
        effectiveIlluminationPercent >= MOONLIGHT_SAFE_PCT -> RiskLevel.SAFE
        effectiveIlluminationPercent >= MOONLIGHT_CAUTION_PCT -> RiskLevel.CAUTION
        else -> RiskLevel.DANGER
    }

    // ---------- Unknown-aware (nullable) contracts ----------
    // The non-null methods below keep their historical threshold contracts.
    // These variants let callers distinguish "unknown/corrupt" from SAFE when
    // an observation is absent, non-finite, negative or out of physical range.

    private fun validWindKmh(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }

    private fun validTemperatureC(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }

    private fun validProbabilityPct(value: Int?): Int? =
        value?.takeIf { it in 0..100 }

    private fun validHumidityPct(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it >= 0.0 && it <= 100.0 }

    private fun worstOfNullable(vararg levels: RiskLevel?): RiskLevel? =
        levels.filterNotNull().maxByOrNull { it.severity }

    /** Nullable wind-speed risk: missing/non-finite/negative speed is unknown. */
    fun windSpeedOrNull(speedKmh: Double?, altitudeM: Int): RiskLevel? =
        validWindKmh(speedKmh)?.let { windSpeed(it, altitudeM) }

    /** Nullable gust risk: missing/non-finite/negative gust is unknown. */
    fun windGustOrNull(gustsKmh: Double?, altitudeM: Int): RiskLevel? =
        validWindKmh(gustsKmh)?.let { windGust(it, altitudeM) }

    /** Combined nullable wind risk from whichever components are available. */
    fun windOrNull(speedKmh: Double?, gustsKmh: Double?, altitudeM: Int): RiskLevel? =
        worstOfNullable(
            windSpeedOrNull(speedKmh, altitudeM),
            windGustOrNull(gustsKmh, altitudeM)
        )

    fun coldAirOrNull(airC: Double?): RiskLevel? =
        validTemperatureC(airC)?.let(::coldAir)

    fun coldApparentOrNull(apparentC: Double?): RiskLevel? =
        validTemperatureC(apparentC)?.let(::coldApparent)

    fun coldOrNull(airC: Double?, apparentC: Double?): RiskLevel? =
        worstOfNullable(coldAirOrNull(airC), coldApparentOrNull(apparentC))

    fun heatAirOrNull(airC: Double?): RiskLevel? =
        validTemperatureC(airC)?.let(::heatAir)

    fun heatApparentOrNull(apparentC: Double?): RiskLevel? =
        validTemperatureC(apparentC)?.let(::heatApparent)

    fun heatOrNull(airC: Double?, apparentC: Double?): RiskLevel? =
        worstOfNullable(heatAirOrNull(airC), heatApparentOrNull(apparentC))

    fun apparentOrNull(apparentC: Double?): RiskLevel? =
        validTemperatureC(apparentC)?.let(::apparent)

    fun temperatureOrNull(airC: Double?, apparentC: Double?): RiskLevel? =
        worstOfNullable(coldOrNull(airC, apparentC), heatOrNull(airC, apparentC))

    fun oxygenOrNull(percent: Double?): RiskLevel? =
        percent?.takeIf { it.isFinite() && it >= 0.0 && it <= 120.0 }?.let(::oxygen)

    /**
     * Strict precipitation risk: invalid/corrupt probability, amount or
     * humidity returns `null`; low values cannot certify SAFE unless both the
     * probability and amount observations are present.
     */
    fun precipitationOrNull(
        probabilityPct: Int?,
        amountMm: Double?,
        isFreezingRain: Boolean = false,
        period: Period = Period.HOURLY,
        humidityPct: Double? = null
    ): RiskLevel? {
        if (isFreezingRain) return RiskLevel.DANGER
        val probability = validProbabilityPct(probabilityPct)
        if (probabilityPct != null && probability == null) return null
        val amount = amountMm?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
        if (amountMm != null && amount == null) return null
        val humidity = validHumidityPct(humidityPct)
        if (humidityPct != null && humidity == null) return null

        val dangerMm = if (period == Period.DAILY) PRECIP_DAILY_DANGER_MM else PRECIP_HOURLY_DANGER_MM
        val cautionMm = if (period == Period.DAILY) PRECIP_DAILY_CAUTION_MM else PRECIP_HOURLY_CAUTION_MM

        return when {
            humidity != null && humidity > SATURATED_HUMIDITY_PCT &&
                amount != null && amount > SATURATED_PRECIP_MM -> RiskLevel.DANGER
            probability != null && probability >= PROB_DANGER_PCT -> RiskLevel.DANGER
            amount != null && amount >= dangerMm -> RiskLevel.DANGER
            probability != null && probability >= PROB_CAUTION_PCT -> RiskLevel.CAUTION
            amount != null && amount >= cautionMm -> RiskLevel.CAUTION
            probability == null || amount == null -> null
            else -> RiskLevel.SAFE
        }
    }

    /**
     * Precipitation-probability-only risk used where only a probability slot is
     * available; missing/out-of-range values stay unknown instead of clamping.
     */
    fun precipitationProbabilityOrNull(probabilityPct: Int?): RiskLevel? =
        validProbabilityPct(probabilityPct)?.let { precipitation(it, 0.0) }

    fun snowfallOrNull(amountCm: Double?, period: Period = Period.HOURLY): RiskLevel? =
        amountCm?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }?.let { snowfall(it, period) }

    fun dewPointSpreadOrNull(spreadC: Double?, airC: Double?): RiskLevel? {
        val spread = spreadC?.takeIf { it.isFinite() && it >= -20.0 && it <= 150.0 } ?: return null
        val air = validTemperatureC(airC) ?: return null
        return dewPointSpread(spread, air)
    }

    fun capeOrNull(capeJKg: Double?): RiskLevel? =
        capeJKg?.takeIf { it.isFinite() && it >= 0.0 && it <= 8000.0 }?.let(::cape)

    /** WMO codes 0..99 are known; `-1`/other values mean unknown. */
    fun thunderOrNull(weatherCode: Int?): RiskLevel? =
        weatherCode?.takeIf { it in 0..99 }?.let(::thunder)

    fun lightningPotentialOrNull(lightningPotentialJKg: Double?): RiskLevel? =
        lightningPotentialJKg?.takeIf { it.isFinite() && it >= 0.0 }?.let(::lightningPotential)

    /** Strict UV risk: missing/non-finite/out-of-range indices stay unknown. */
    fun uvOrNull(index: Double?, isNight: Boolean = false): RiskLevel? {
        val valid = index?.takeIf { it.isFinite() && it >= 0.0 && it <= 25.0 } ?: return null
        return uv(valid, isNight)
    }

    /** Most severe of two levels; used to stay independent of aggregation package. */
    private fun mostSevere(a: RiskLevel, b: RiskLevel): RiskLevel =
        if (a.severity >= b.severity) a else b

    private fun windThresholds(altitudeM: Int): WindThresholds = when {
        altitudeM > HIGH_ALTITUDE_M -> WindThresholds(
            cautionSpeed = 25.0,
            dangerSpeed = 35.0,
            cautionGust = 38.0,
            dangerGust = 50.0
        )
        altitudeM > MID_ALTITUDE_M -> WindThresholds(
            cautionSpeed = 30.0,
            dangerSpeed = 45.0,
            cautionGust = 45.0,
            dangerGust = 65.0
        )
        else -> WindThresholds(
            cautionSpeed = 40.0,
            dangerSpeed = 60.0,
            cautionGust = 55.0,
            dangerGust = 80.0
        )
    }
}
