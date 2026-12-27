package com.example.ui.util

import com.example.data.remote.CurrentWeather
import com.example.data.remote.DailyData
import com.example.data.remote.HourlyData
import com.example.data.remote.Minutely15Data
import com.example.data.remote.WeatherUnits
import com.example.ui.risk.RiskAggregation
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskPolicy
import kotlin.math.*

enum class SafetyStatus {
    GREEN,
    YELLOW,
    RED
}

data class SafetyReport(
    val status: SafetyStatus,
    val title: String,
    val description: String,
    val riskScore: Int,
    val riskCategory: String,
    val environmentalHazards: List<String>,
    val riskAssessmentBasics: List<String>,
    val climbingRecommendations: List<String>,
    val alertReasons: List<String>,
    // فیلدهای جدید (فاز ۲)
    val lightningRisk: Int,        // 0-100
    val avalancheRisk: Int,        // 0-100
    val whiteoutRisk: Int,         // 0-100
    val windRisk: Int,             // 0-100
    val frostbiteRisk: Int,        // 0-100
    val uvRisk: Int,                // 0-100
    // مقادیر تخصصی فیزیکی شاخص‌ها
    val windSpeedKmH: Double = 0.0,
    /** Resolved UV index; `null` means the daytime UV observation is unknown. */
    val uvIndexValue: Double? = null,
    /** True when the evaluated slot is night (UV value is night-zero, not missing sun). */
    val isNight: Boolean = false,
    /** Resolved horizontal visibility in meters; negative values mean unknown. */
    val visibilityMeters: Double = -1.0,
    val windChillC: Double = 0.0,
    /** Current-hour CAPE; `null` means the observation is missing/corrupt. */
    val capeJKg: Double? = null,
    val minutelyLightningTrend: String = "بدون تغییر",
    val minutelyPrecipitationIntensity: String = "بدون بارش",
    val immediateRiskLevel: String = "نامشخص",
    val minutelySourceWarning: String? = null,
    val minutelyConfidencePercent: Int = 80,
    val minutelyConfidenceLabel: String = "۸۰٪ (درون‌یابی مدل ساعتی Open-Meteo)",
    val minutelyInstantaneousPeakWind: String = "عادی",
    val minutelyInterpolationMethod: String = "حفظ‌کننده شیب Monotone Spline",
    val wetBulb: Double? = null,
    val humidex: Double? = null,
    val frostbiteTimeMinutes: Int? = null,
    val escapeAction: String = "CONTINUE",
    val escapeTargetElevation: Double = 0.0,
    val escapeReason: String = "ادامه صعود",
    val escapeTimeToImpactMinutes: Int? = null,
    val escapeRequiredDescentRateMh: Int? = null,
    val escapeWindDirectionText: String = "",
    val escapeShelterDirectionText: String = "",
    val escapePrimaryScenario: String = "STABLE",
    val escapeScenarioTitle: String = "شرایط جوی پایدار",
    val escapeTacticalSteps: List<String> = emptyList(),
    val environmentalConfidencePercent: Int = 65,
    val environmentalConfidenceLabel: String = "۶۵٪ (برون‌یابی از مدل ساعتی Open-Meteo)",
    /** Severity aligned 1:1 with [environmentalHazards]. */
    val environmentalHazardLevels: List<RiskLevel> = emptyList(),
    /** Severity aligned 1:1 with [climbingRecommendations]. */
    val climbingRecommendationLevels: List<RiskLevel> = emptyList()
)

data class RecommendationItem(
    val priority: Int,
    val text: String,
    val level: RiskLevel = RiskLevel.SAFE
)

/** Source-based model confidence shared by the minutely and composite safety engines. */
data class RiskConfidence(val percent: Int, val label: String)

data class SafetyReportMinutelyRisk(
    val lightningTrend: String,
    val precipitationIntensity: String,
    val immediateRiskLevel: String,
    val sourceWarning: String?,
    val confidencePercent: Int = 80,
    val confidenceLabel: String = "۸۰٪ (درون‌یابی مدل ساعتی Open-Meteo)",
    val instantaneousPeakWind: String = "عادی",
    val interpolationMethod: String = "حفظ‌کننده شیب Monotone Spline"
)

object MountaineeringHelper {

    // ============================================================
    // ۰. اعتبارسنجی و سالم‌سازی محدوده داده‌های فیزیکی (Range Validation)
    // ============================================================

    fun sanitizeTemperature(temp: Double?, default: Double = 0.0): Double {
        if (temp == null || temp.isNaN() || temp.isInfinite()) return default
        return temp.coerceIn(-90.0, 60.0)
    }

    fun sanitizeWindSpeed(speed: Double?, default: Double = 0.0): Double {
        if (speed == null || speed.isNaN() || speed.isInfinite()) return default
        return speed.coerceIn(0.0, 350.0)
    }

    fun sanitizeHumidity(humidity: Double?, default: Double = 50.0): Double {
        if (humidity == null || humidity.isNaN() || humidity.isInfinite()) return default
        return humidity.coerceIn(0.0, 100.0)
    }

    fun sanitizePressure(pressure: Double?, default: Double = 1013.25): Double {
        if (pressure == null || pressure.isNaN() || pressure.isInfinite()) return default
        return pressure.coerceIn(300.0, 1100.0)
    }

    /**
     * Shared physical range contract for pressure observations (hPa). Values
     * outside the valid atmospheric/mountain range are corrupt or sentinel
     * data and must stay `null` instead of falling back to ISA/QNH defaults.
     */
    fun validPressureHpa(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it > 100.0 && it <= 1100.0 }

    fun sanitizePrecipitation(precip: Double?, default: Double = 0.0): Double {
        if (precip == null || precip.isNaN() || precip.isInfinite()) return default
        return precip.coerceIn(0.0, 500.0)
    }

    fun sanitizeCape(cape: Double?, default: Double = 0.0): Double {
        if (cape == null || cape.isNaN() || cape.isInfinite()) return default
        return cape.coerceIn(0.0, 8000.0)
    }

    /** Sanitizes CAPE while preserving missing/negative-sentinel data as `null`. */
    fun sanitizeCapeOrNull(cape: Double?): Double? =
        cape?.takeIf { it.isFinite() && it >= 0.0 }?.coerceIn(0.0, 8000.0)

    /**
     * Relative-humidity contract: missing, non-finite, or negative-sentinel
     * values mean "unknown" and stay `null`; finite values above saturation
     * clamp to 100%.
     */
    fun sanitizeHumidityOrNull(humidity: Double?): Double? =
        humidity?.takeIf { it.isFinite() && it >= 0.0 }?.coerceIn(0.0, 100.0)

    /**
     * Probability contract: valid percentages stay 0..100; missing/corrupt
     * out-of-range values stay [null] instead of clamping to a fake 0% / 100%.
     */
    fun sanitizeProbabilityPercentOrNull(value: Int?): Int? =
        value?.takeIf { it in 0..100 }

    fun sanitizeUvIndex(uv: Double?, default: Double = 0.0): Double {
        if (uv == null || uv.isNaN() || uv.isInfinite()) return default
        return uv.coerceIn(0.0, 25.0)
    }

    fun sanitizeVisibility(vis: Double?, default: Double = 10000.0): Double {
        if (vis == null || vis.isNaN() || vis.isInfinite()) return default
        return vis.coerceIn(0.0, 100000.0)
    }

    /**
     * Cloud-cover contract: `null`, non-finite, or negative sentinels mean
     * "unknown" and stay `null`; valid percentages above 100 clamp to 100.
     */
    fun sanitizeCloudCover(cloudCoverPct: Double?): Double? =
        cloudCoverPct
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.coerceIn(0.0, 100.0)

    fun normalizeTemperature(temp: Double?, unit: String? = "°C", default: Double = 0.0): Double {
        // Validate the raw value before any conversion: Fahrenheit measurements
        // outside the Celsius clamp range (e.g. 80°F) are legitimate inputs and
        // must be converted first, then clamped on the Celsius scale.
        if (temp == null || !temp.isFinite()) return default
        val converted = if (unit != null && unit.contains("F", ignoreCase = true)) {
            (temp - 32.0) * 5.0 / 9.0
        } else {
            temp
        }
        return sanitizeTemperature(converted, default)
    }

    /**
     * Strict temperature normalization for observations where missing/corrupt
     * values must stay [null] instead of becoming 0°C. Unit conversion happens
     * before the physical-range validation so Fahrenheit inputs are judged on
     * the Celsius scale.
     */
    fun normalizeTemperatureOrNull(temp: Double?, unit: String? = "°C"): Double? {
        if (temp == null || !temp.isFinite()) return null
        val converted = if (unit != null && unit.contains("F", ignoreCase = true)) {
            (temp - 32.0) * 5.0 / 9.0
        } else {
            temp
        }
        if (!converted.isFinite() || converted < -90.0 || converted > 60.0) return null
        return converted
    }

    /**
     * Normalizes input wind speed from various source units (m/s, mph, knots)
     * to km/h (the standard metric unit used in all physical mountain meteorology models).
     * e.g., 1 m/s = 3.6 km/h (sanitized * 3.6).
     */
    fun normalizeWindSpeed(speed: Double?, unit: String? = "km/h", default: Double = 0.0): Double {
        if (speed == null || !speed.isFinite()) return sanitizeWindSpeed(default, default)
        // Convert source units before clamping so legitimate high source values
        // (e.g. 250 mph) are judged on the metric scale, not pre-clamped.
        val converted = convertWindToKmh(speed, unit)
        return sanitizeWindSpeed(converted, default)
    }

    /**
     * Strict wind normalization: missing/non-finite/negative observations stay
     * [null] (unknown) rather than turning into a calm 0 km/h reading.
     */
    fun normalizeWindSpeedOrNull(speed: Double?, unit: String? = "km/h"): Double? {
        if (speed == null || !speed.isFinite() || speed < 0.0) return null
        val converted = convertWindToKmh(speed, unit)
        if (!converted.isFinite() || converted < 0.0 || converted > 350.0) return null
        return converted
    }

    private fun convertWindToKmh(speed: Double, unit: String?): Double = when {
        unit == null -> speed
        unit.contains("m/s", ignoreCase = true) || unit.equals("ms", ignoreCase = true) -> speed * 3.6
        unit.contains("mph", ignoreCase = true) -> speed * 1.60934
        unit.contains("kn", ignoreCase = true) || unit.contains("kt", ignoreCase = true) -> speed * 1.852
        else -> speed
    }

    /**
     * Normalizes precipitation input to millimeters (mm) regardless of source unit (mm, inch, in).
     * Open-Meteo default is "mm", but can be changed to "inch" via precipitation_unit parameter.
     */
    fun normalizePrecipitation(precip: Double?, unit: String? = "mm", default: Double = 0.0): Double {
        if (precip == null || !precip.isFinite()) return sanitizePrecipitation(default, default)
        val u = unit?.trim()?.lowercase()
        val converted = when (u) {
            "inch", "in" -> precip * 25.4
            "mm", null -> precip
            else -> {
                android.util.Log.w("MountaineeringHelper", "Unknown precipitation unit: $unit, assuming mm")
                precip
            }
        }
        return sanitizePrecipitation(converted, default)
    }

    /**
     * Strict precipitation normalization: missing, non-finite, or negative
     * accumulation observations stay `null` instead of becoming a dry 0 mm.
     */
    fun normalizePrecipitationOrNull(precip: Double?, unit: String? = "mm"): Double? {
        if (precip == null || !precip.isFinite() || precip < 0.0) return null
        val u = unit?.trim()?.lowercase()
        val converted = when (u) {
            "inch", "in" -> precip * 25.4
            "mm", null -> precip
            else -> precip
        }
        if (!converted.isFinite() || converted < 0.0) return null
        return sanitizePrecipitation(converted, 0.0)
    }

    /**
     * Normalizes snowfall input to centimeters (cm) regardless of source unit (mm, m, in, cm).
     */
    fun normalizeSnowfallCm(snowfall: Double?, unit: String? = "cm", default: Double = 0.0): Double {
        if (snowfall == null || !snowfall.isFinite()) return sanitizePrecipitation(default, default)
        val converted = if (unit == null) {
            snowfall
        } else when {
            unit.equals("mm", ignoreCase = true) -> snowfall / 10.0
            unit.equals("m", ignoreCase = true) -> snowfall * 100.0
            unit.equals("inch", ignoreCase = true) || unit.equals("in", ignoreCase = true) -> snowfall * 2.54
            else -> snowfall
        }
        return sanitizePrecipitation(converted, default)
    }

    /**
     * Strict snowfall normalization preserving missing/corrupt observations as
     * `null` rather than reporting 0 cm of fresh snow.
     */
    fun normalizeSnowfallCmOrNull(snowfall: Double?, unit: String? = "cm"): Double? {
        if (snowfall == null || !snowfall.isFinite() || snowfall < 0.0) return null
        val converted = if (unit == null) {
            snowfall
        } else when {
            unit.equals("mm", ignoreCase = true) -> snowfall / 10.0
            unit.equals("m", ignoreCase = true) -> snowfall * 100.0
            unit.equals("inch", ignoreCase = true) || unit.equals("in", ignoreCase = true) -> snowfall * 2.54
            else -> snowfall
        }
        if (!converted.isFinite() || converted < 0.0) return null
        return sanitizePrecipitation(converted, 0.0)
    }

    /**
     * Normalizes snow depth input to centimeters (cm) based on source unit (m, cm, in).
     * In Open-Meteo API standard, snow_depth is always returned in meters ("m").
     * Converts meters to centimeters for UI and avalanche risk calculations.
     */
    fun normalizeSnowDepthCm(snowDepth: Double?, unit: String? = "m", default: Double = 0.0): Double {
        if (snowDepth == null || !snowDepth.isFinite()) return sanitizePrecipitation(default, default).coerceAtLeast(0.0)
        val u = unit?.trim()?.lowercase() ?: "m"
        val convertedCm = when {
            u == "m" || u == "meter" || u == "meters" -> snowDepth * 100.0
            u == "cm" -> snowDepth
            u == "inch" || u == "in" -> snowDepth * 2.54
            u == "mm" -> snowDepth / 10.0
            else -> snowDepth * 100.0 // Default fallback: Open-Meteo standard is meters
        }
        if (convertedCm <= 0.0) return 0.0
        return sanitizePrecipitation(convertedCm, default).coerceAtLeast(0.0)
    }

    /**
     * Strict snow-depth normalization: missing, non-finite or negative depth
     * stays `null` instead of reporting a bare ground reading of 0 cm.
     */
    fun normalizeSnowDepthCmOrNull(snowDepth: Double?, unit: String? = "m"): Double? {
        if (snowDepth == null || !snowDepth.isFinite() || snowDepth < 0.0) return null
        val u = unit?.trim()?.lowercase() ?: "m"
        val convertedCm = when {
            u == "m" || u == "meter" || u == "meters" -> snowDepth * 100.0
            u == "cm" -> snowDepth
            u == "inch" || u == "in" -> snowDepth * 2.54
            u == "mm" -> snowDepth / 10.0
            else -> snowDepth * 100.0
        }
        if (!convertedCm.isFinite() || convertedCm < 0.0) return null
        return sanitizePrecipitation(convertedCm, 0.0).coerceAtLeast(0.0)
    }

    // Inverse helpers for rebuilding source-unit WeatherResponse values from
    // internally normalized metric values (used by cards/cockpits before
    // calling evaluateSafety with the response's original units contract).
    fun temperatureFromC(tempC: Double, unit: String? = "°C"): Double =
        if (unit != null && unit.contains("F", ignoreCase = true)) {
            tempC * 9.0 / 5.0 + 32.0
        } else {
            tempC
        }

    fun windSpeedFromKmh(speedKmh: Double, unit: String? = "km/h"): Double {
        if (unit == null) return speedKmh
        return when {
            unit.contains("m/s", ignoreCase = true) || unit.equals("ms", ignoreCase = true) -> speedKmh / 3.6
            unit.contains("mph", ignoreCase = true) -> speedKmh / 1.60934
            unit.contains("kn", ignoreCase = true) || unit.contains("kt", ignoreCase = true) -> speedKmh / 1.852
            else -> speedKmh
        }
    }

    fun precipitationFromMm(precipMm: Double, unit: String? = "mm"): Double {
        if (unit == null) return precipMm
        return when (unit.trim().lowercase()) {
            "inch", "in" -> precipMm / 25.4
            else -> precipMm
        }
    }

    fun snowfallFromCm(snowfallCm: Double, unit: String? = "cm"): Double {
        if (unit == null) return snowfallCm
        return when {
            unit.equals("mm", ignoreCase = true) -> snowfallCm * 10.0
            unit.equals("m", ignoreCase = true) -> snowfallCm / 100.0
            unit.equals("inch", ignoreCase = true) || unit.equals("in", ignoreCase = true) -> snowfallCm / 2.54
            else -> snowfallCm
        }
    }

    /**
     * Calculates dynamic gust multiplier based on CAPE convective turbulence.
     */
    fun calculateDynamicGustFactor(cape: Double?): Double {
        val sCape = sanitizeCape(cape)
        return when {
            sCape > 500.0 -> 1.8
            sCape > 200.0 -> 1.6
            sCape > 50.0 -> 1.45
            else -> 1.35
        }
    }

    // ============================================================
    // ۱. توابع کمکی فیزیکی (جو فیزیک) - فاز ۲
    // ============================================================

    // ۱.۱ فشار بخار اشباع (برای محاسبات رطوبت)
    private fun saturationVaporPressure(tempC: Double): Double {
        return 6.112 * exp((17.67 * tempC) / (tempC + 243.5))
    }

    // ۱.۲ تصحیح سرعت باد با ارتفاع (Power Law)
    // برای زمین باز (open flat terrain) نمای ۰.۱۵ استاندارد است، اما در ارتفاعات کوهستانی و خط‌الرأس‌ها
    // برش باد (wind shear) قوی‌تر بوده و نمای ۰.۲۰ تا ۰.۳۰ مطابق ادبیات هواشناسی کوهستان به کار می‌رود.
    // در اینجا نمای α به صورت خودکار بر اساس ارتفاعِ بالاتر (مرجع یا هدف) انتخاب می‌شود؛
    // مقدار صریح ارسالی از سوی فراخواننده همیشه اولویت دارد.
    fun adjustWindWithAltitude(
        referenceWind: Double,
        referenceElevation: Double,
        targetAltitude: Double,
        alpha: Double? = null
    ): Double {
        if (referenceWind <= 0.0 || targetAltitude <= 0.0 || referenceElevation <= 0.0) return referenceWind
        val ratio = targetAltitude / referenceElevation
        if (ratio <= 0.0) return referenceWind
        val effectiveAlpha = alpha ?: when {
            maxOf(referenceElevation, targetAltitude) >= 3000.0 -> 0.25
            maxOf(referenceElevation, targetAltitude) >= 1500.0 -> 0.20
            else -> 0.15
        }
        return referenceWind * ratio.pow(effectiveAlpha)
    }

    /**
     * اعمال قانون توان باد بین دو تراز ارتفاعی مطلق، با تفسیر صحیح «ارتفاع از سطح زمین»:
     * باد اندازه‌گیری‌شده (۱۰ یا ۸۰ متر بالای سطح مدل در تراز مرجع) به‌صورت نسبی به تراز هدف
     * منتقل می‌شود (z_target = z_ref + Δ). چون قانون توان Hellmann فقط در لایه سطحی جو
     * (تا حدود ~۱۰۰ متر) معتبر است، نسبت نهایی به بازه تجربی ۰.۶ تا ۱.۸ (باد دامنه تا قله،
     * مطابق ادبیات هواشناسی کوهستان) مهار می‌شود تا اکسترپولاسیون غیرواقعی رخ ندهد.
     */
    private fun adjustWindBetweenElevations(
        referenceWind: Double,
        referenceHeightAboveSurfaceM: Double,
        deltaElevationM: Double,
        alpha: Double
    ): Double {
        if (referenceWind <= 0.0) return referenceWind
        val zTarget = (referenceHeightAboveSurfaceM + deltaElevationM).coerceAtLeast(2.0)
        val ratio = (zTarget / referenceHeightAboveSurfaceM).pow(alpha).coerceIn(0.6, 1.8)
        return referenceWind * ratio
    }

    // ۱.۳ تصحیح رطوبت نسبی با ارتفاع (Mixing Ratio)
    fun adjustHumidityWithAltitude(
        baseHumidity: Double,
        baseTemp: Double,
        basePressure: Double,
        targetTemp: Double,
        targetPressure: Double
    ): Double {
        if (baseHumidity <= 0.0 || basePressure <= 0.0 || targetPressure <= 0.0) return baseHumidity
        val esBase = saturationVaporPressure(baseTemp)
        val esTarget = saturationVaporPressure(targetTemp)
        if (esBase <= 0.0 || esTarget <= 0.0) return baseHumidity
        val newHumidity = baseHumidity * (targetPressure / basePressure) * (esBase / esTarget)
        return newHumidity.coerceIn(0.0, 100.0)
    }

    // ۱.۴ محاسبه فشار بارومتریک با فرمول هایپسومتریک (Hypsometric) و کالیبراسیون QNH
    fun calculateBarometricPressure(
        basePressure: Double?,
        baseTemp: Double,
        baseAltitude: Double,
        targetAltitude: Double,
        targetTemp: Double? = null,
        qnh: Double = 1013.25
    ): Double {
        val targetAltDouble = targetAltitude.coerceAtLeast(0.0)

        // ۱. اگر فشار پایه معتبر موجود باشد، فرمول هایپسومتریک با دمای سطح مرجع به کار می‌رود:
        // P = P0 · (1 − (L·Δh)/T0)^(g·M/(R·L))  که در آن T0 دمای مطلق در ارتفاع پایه است.
        // توجه: targetTemp برای سازگاری API حفظ شده و در فرمول استاندارد (که به T0 نیاز دارد) استفاده نمی‌شود.
        if (basePressure != null && basePressure > 100.0) {
            val diff = targetAltitude - baseAltitude
            if (diff == 0.0) return basePressure.coerceIn(200.0, 1100.0)

            val tBaseK = (baseTemp + 273.15).coerceAtLeast(200.0)

            val adjusted = basePressure * (1.0 - (0.0065 * diff) / tBaseK).pow(5.25588)
            return adjusted.coerceIn(200.0, 1100.0)
        }

        // ۲. فرمول جایگزین استاندارد بین‌المللی جو (ISA - International Standard Atmosphere با QNH)
        val isaPressure = qnh * (1.0 - 0.0000225577 * targetAltDouble).pow(5.25588)
        return isaPressure.coerceIn(200.0, 1100.0)
    }

    fun calculateBarometricPressure(
        basePressure: Double?,
        baseTemp: Double,
        baseAltitude: Int,
        targetAltitude: Int,
        targetTemp: Double? = null,
        qnh: Double = 1013.25
    ): Double = calculateBarometricPressure(
        basePressure = basePressure,
        baseTemp = baseTemp,
        baseAltitude = baseAltitude.toDouble(),
        targetAltitude = targetAltitude.toDouble(),
        targetTemp = targetTemp,
        qnh = qnh
    )

    // محاسبه ارتفاع بارومتریک از روی فشار با فرمول هایپسومتریک دمایی (Temperature-Corrected Hypsometric)
    // توجه: برخلاف فرمول خالص ISA (که T₀=۲۸۸.۱۵K ثابت دارد)، این تابع از دمای واقعی سطح مرجع استفاده می‌کند
    // که در عمل برای شرایط محلی دقیق‌تر است.
    fun calculateBarometricAltitude(
        pressure: Double,
        qnh: Double = 1013.25,
        tempC: Double = 15.0
    ): Double {
        if (pressure <= 0.0 || qnh <= 0.0) return 0.0
        val tK = tempC + 273.15
        return (tK / 0.0065) * (1.0 - (pressure / qnh).pow(0.190284))
    }

    // ۱.۵ تنظیم سطح انجماد
    fun adjustFreezingLevel(
        freezingLevelBase: Double,
        baseTemp: Double,
        targetAltitude: Int
    ): Double {
        if (freezingLevelBase > 0.0) {
            val diff = targetAltitude - freezingLevelBase
            val tempAtTarget = baseTemp - 0.0065 * diff
            if (tempAtTarget <= 0.0) return targetAltitude.toDouble()
            return freezingLevelBase + (tempAtTarget / 0.0065)
        }
        // اگر داده موجود نبود، تخمین با دمای پایه
        if (baseTemp <= 0.0) return targetAltitude.toDouble()
        return targetAltitude + (baseTemp * 154.0)
    }

    // ۱.۶ UV Index با ضریب برف و ارتفاع (WHO / WMO Standard Calculation based on Open-Meteo Daily UV Index)

    /**
     * Extracts the hour-of-day (0..23) from an Open-Meteo ISO-8601 timestamp string
     * such as "2026-08-15T05:12". Returns null when the string cannot be parsed.
     */
    private fun parseHourOfDay(timeString: String): Double? {
        return try {
            val hour = timeString.substringAfter("T").substringBefore(":").toDoubleOrNull() ?: return null
            hour.coerceIn(0.0, 23.0)
        } catch (e: Exception) {
            null
        }
    }

    fun calculateResolvedUvIndex(
        current: CurrentWeather,
        hourly: HourlyData?,
        altitude: Int,
        mountainAltitude: Int = altitude,
        snowCover: Boolean = false,
        snowfallRate: Double? = null,
        hourlyIndex: Int? = null,
        daily: DailyData? = null,
        offsetHours: Double? = null
    ): Double = calculateResolvedUvIndexOrNull(
        current = current,
        hourly = hourly,
        altitude = altitude,
        mountainAltitude = mountainAltitude,
        snowCover = snowCover,
        snowfallRate = snowfallRate,
        hourlyIndex = hourlyIndex,
        daily = daily,
        offsetHours = offsetHours
    ) ?: 0.0

    /**
     * Resolves UV index while preserving missing observations as `null`.
     * A known night returns 0.0; without daily UV, hourly shortwave radiation
     * or a known night the UV exposure is unknown rather than a fabricated 0.
     */
    fun calculateResolvedUvIndexOrNull(
        current: CurrentWeather,
        hourly: HourlyData?,
        altitude: Int,
        mountainAltitude: Int = altitude,
        snowCover: Boolean = false,
        snowfallRate: Double? = null,
        hourlyIndex: Int? = null,
        daily: DailyData? = null,
        offsetHours: Double? = null
    ): Double? {
        val targetIdx = hourlyIndex ?: (if (hourly != null) findHourlyIndexForCurrent(current, hourly, offsetHours) else null)

        // ۱. تشخیص شب — همانند evaluateSafety: اگر اسلات ساعتی isDay نداشت، از current.isDay استفاده کن
        val hourlyIsDay = if (targetIdx != null && targetIdx >= 0) {
            hourly?.isDay?.getOrNull(targetIdx)
        } else null
        val isNight = if (hourlyIsDay != null) hourlyIsDay == 0 else current.isDay == 0
        if (isNight) return 0.0

        // ۲. استخراج ساعت محلی برای محاسبات منحنی خورشیدی
        val timeString = if (targetIdx != null && targetIdx >= 0 && hourly != null) {
            hourly.time.getOrNull(targetIdx) ?: current.time
        } else {
            current.time
        }

        val parsedLocalHour = try {
            if (timeString.contains("T")) {
                val hourPart = timeString.substringAfter("T").substringBefore(":")
                val minutePart = timeString.substringAfter(":").substringBefore(":")
                val h = hourPart.toDoubleOrNull() ?: 12.0
                val m = minutePart.toDoubleOrNull() ?: 0.0
                h + (m / 60.0)
            } else {
                if (targetIdx != null && targetIdx >= 0) (targetIdx % 24).toDouble() else 12.0
            }
        } catch (e: Exception) {
            if (targetIdx != null && targetIdx >= 0) (targetIdx % 24).toDouble() else 12.0
        }

        val targetDate = timeString.substringBefore("T").takeIf { it.length >= 10 }
        val snowDepthAtTarget = if (targetIdx != null && targetIdx >= 0) {
            hourly?.snowDepth?.getOrNull(targetIdx)
        } else null
        val isSnowy = snowCover ||
            (snowfallRate ?: 0.0) > 0.0 ||
            (current.snowDepth ?: 0.0) > 0.0 ||
            (snowDepthAtTarget ?: 0.0) > 0.0

        // ۳. سطح ۱ (اولویت اول و اصلی): استفاده از داده رسمی و استاندارد Open-Meteo (daily.uvIndexMax) + منحنی تابش روزانه
        var hasDailyUvObservation = false
        if (daily?.uvIndexMax != null && daily.uvIndexMax.isNotEmpty()) {
            // Match the evaluated local date against daily.time instead of assuming
            // the hourly array starts at index 0 of today (past_hours shifts it).
            val dayIndex = when {
                targetDate != null && daily.time.isNotEmpty() -> {
                    val matched = daily.time.indexOfFirst { it.substringBefore("T") == targetDate }
                    if (matched >= 0) matched else 0
                }
                else -> 0
            }.coerceIn(0, daily.uvIndexMax.lastIndex)
            var uv = daily.uvIndexMax.getOrNull(dayIndex)
                ?.takeIf { it.isFinite() && it >= 0.0 && it <= 25.0 }
            if (uv != null) {
                hasDailyUvObservation = true
                if (uv > 0.0) {
                    // منحنی سینوسی متناسب با زمان روز؛ در صورت موجود بودن، طلوع و غروب واقعی خورشید از داده
                    // روزانه Open-Meteo (daily.sunrise/daily.sunset) استفاده می‌شود تا برای عرض‌های جغرافیایی
                    // بالا (مانند قطب‌ها) و فصل‌های مختلف دقیق بماند. در غیر این صورت، بازه پیش‌فرض ۰۵:۳۰ تا ۱۹:۳۰ به کار می‌رود.
                    val daySunriseHour = daily?.sunrise?.getOrNull(dayIndex)?.let { parseHourOfDay(it) }
                    val daySunsetHour = daily?.sunset?.getOrNull(dayIndex)?.let { parseHourOfDay(it) }
                    val hasValidDaylightWindow = daySunriseHour != null && daySunsetHour != null && daySunsetHour > daySunriseHour
                    val sunriseHour = if (hasValidDaylightWindow) daySunriseHour!! else 5.5
                    val sunsetHour = if (hasValidDaylightWindow) daySunsetHour!! else 19.5
                    val progress = (parsedLocalHour - sunriseHour) / (sunsetHour - sunriseHour)
                    val daylightFraction = if (progress in 0.0..1.0) {
                        kotlin.math.sin(progress * Math.PI).coerceIn(0.0, 1.0)
                    } else {
                        0.0
                    }
                    if (daylightFraction <= 0.0) return 0.0

                    uv *= daylightFraction

                    // ضریب ارتفاع (استاندارد ۸ تا ۱۰ درصد به ازای هر ۱۰۰۰ متر)
                    val targetAlt = if (altitude > 0) altitude else mountainAltitude
                    uv *= (1.0 + 0.10 * (targetAlt / 1000.0))

                    // ضریب بازتاب برف (استاندارد ۳۰ تا ۴۰ درصد)
                    if (isSnowy) {
                        uv *= 1.4
                    }

                    // ضریب تضعیف ابر
                    val cloudCoverPct = if (targetIdx != null && targetIdx >= 0) {
                        sanitizeCloudCover(hourly?.cloudCover?.getOrNull(targetIdx)?.toDouble())
                            ?: sanitizeCloudCover(current.cloudCover)
                            ?: 0.0
                    } else {
                        sanitizeCloudCover(current.cloudCover) ?: 0.0
                    }
                    if (cloudCoverPct > 0.0) {
                        uv *= (1.0 - (cloudCoverPct / 100.0) * 0.40).coerceIn(0.4, 1.0)
                    }

                    return (Math.round(uv * 10.0) / 10.0)
                        .takeIf { it.isFinite() && it in 0.0..25.0 }
                }
            }
        }

        // ۴. سطح ۲ (Fallback): استفاده از تابش موج کوتاه ساعتی در صورت عدم دسترسی به داده روزانه (W/m²)
        // ضریب تبدیل تجربی متعارف: UVI ≈ 0.010 × GHI (W/m²) برای آسمان صاف، یعنی UVI ≈ GHI / 100
        val swRad = if (targetIdx != null && targetIdx >= 0) {
            hourly?.shortwaveRadiation?.getOrNull(targetIdx)?.takeIf { it.isFinite() && it >= 0.0 }
        } else null
        if (swRad != null) {
            if (swRad <= 0.0) return 0.0
            var uv = swRad / 100.0

            // ضریب ارتفاع اضافی نسبت به ارتفاع مرجع
            val diffElev = (altitude - mountainAltitude).coerceAtLeast(0)
            val altFactor = 1.0 + (diffElev / 1000.0) * 0.10
            uv *= altFactor

            if (isSnowy) {
                uv *= 1.4
            }

            return (Math.round(uv * 10.0) / 10.0)
                .takeIf { it.isFinite() && it in 0.0..25.0 }
        }

        return if (hasDailyUvObservation) 0.0 else null
    }

    /**
     * Active 15-minute slot for [currentTime], matching the interpolation
     * contract used by [analyzeMinutely15Risk]. Returns -1 when no slots exist.
     */
    fun findActiveMinutelyIndex(minutely15: Minutely15Data?, currentTime: String): Int {
        val times = minutely15?.time ?: return -1
        if (times.isEmpty()) return -1
        val exact = times.indexOf(currentTime)
        if (exact >= 0) return exact
        val lastNotAfter = times.indexOfLast { it <= currentTime }
        return if (lastNotAfter >= 0) lastNotAfter else 0
    }

    /**
     * Single visibility fallback contract: current observation first, then the
     * selected hourly slot. Negative / non-finite sentinels mean "unknown" and
     * must never be fabricated into 10 km perfect visibility.
     */
    fun resolveVisibilityMeters(primary: Double?, fallback: Double? = null): Double? {
        val validPrimary = primary?.takeIf { it.isFinite() && it >= 0.0 }
        if (validPrimary != null) return validPrimary
        return fallback?.takeIf { it.isFinite() && it >= 0.0 }
    }

    /**
     * Relative-layer wind adjustment between two elevations (same Hellmann
     * power-law contract used by [createAdjustedCurrentWeatherForAltitude]).
     */
    fun adjustWindForAltitudeLayer(
        referenceWind: Double,
        fromAltitudeM: Double,
        toAltitudeM: Double,
        referenceHeightM: Double = 80.0
    ): Double {
        if (!referenceWind.isFinite() || referenceWind <= 0.0) return 0.0
        if (!fromAltitudeM.isFinite() || !toAltitudeM.isFinite() || referenceHeightM <= 0.0) return referenceWind
        val deltaM = toAltitudeM - fromAltitudeM
        if (abs(deltaM) < 0.001) return referenceWind
        val alpha = when {
            maxOf(fromAltitudeM, toAltitudeM) >= 3000.0 -> 0.25
            maxOf(fromAltitudeM, toAltitudeM) >= 1500.0 -> 0.20
            else -> 0.15
        }
        return adjustWindBetweenElevations(referenceWind, referenceHeightM, deltaM, alpha)
    }

    /**
     * Wet-bulb precipitation phase switch shared by the current and hourly
     * paths: wet-bulb < -1°C -> snow, > +0.5°C -> rain, otherwise keep code.
     */
    fun adjustWeatherCodeForPhase(weatherCode: Int, tempC: Double, humidityPct: Double?): Int {
        // Wet-bulb phase conversion is undefined without a valid humidity
        // observation; keep the explicit WMO weather code instead of assuming
        // 50% RH or clamping a negative sentinel to ultra-dry air.
        val validHumidity = sanitizeHumidityOrNull(humidityPct) ?: return weatherCode
        val wetBulb = wetBulbTemp(tempC, validHumidity)
        return when {
            wetBulb < -1.0 -> when (weatherCode) {
                51, 61, 80 -> 71
                53, 63, 81 -> 73
                55, 65, 82 -> 75
                else -> weatherCode
            }
            wetBulb > 0.5 -> when (weatherCode) {
                71, 85 -> 61
                73, 86 -> 63
                75 -> 65
                else -> weatherCode
            }
            else -> weatherCode
        }
    }

    /**
     * Source-based confidence for the 15-minute layer: native high-resolution
     * radar coverage 90%, hourly interpolated 80%, missing data 60%.
     */
    fun resolveMinutelyConfidence(
        latitude: Double?,
        longitude: Double?,
        hasMinutelyData: Boolean = true
    ): RiskConfidence {
        if (!hasMinutelyData) return RiskConfidence(60, "۶۰٪ (تخمین کلی)")
        val isNative = isMinutely15NativeHighResolution(latitude, longitude)
        val pct = if (isNative) 90 else 80
        val p = PersianDateHelper.formatToPersianDigits(pct)
        val label = if (isNative) {
            "$p٪ (پایش مستقیم رادار و ماهواره High-Res)"
        } else {
            "$p٪ (درون‌یابی مدل ساعتی Open-Meteo)"
        }
        return RiskConfidence(pct, label)
    }

    /** Hourly-only interpolation has one deterministic, source-based confidence. */
    fun resolveHourlyFallbackConfidence(): RiskConfidence {
        val pct = 65
        val p = PersianDateHelper.formatToPersianDigits(pct)
        return RiskConfidence(pct, "$p٪ (برون‌یابی از مدل ساعتی Open-Meteo)")
    }

    /** Composite-report confidence derived from the same source contract as minutely. */
    fun resolveEnvironmentalConfidence(
        minutely15: Minutely15Data?,
        latitude: Double?,
        longitude: Double?
    ): RiskConfidence {
        if (minutely15 != null && minutely15.time.isNotEmpty()) {
            return resolveMinutelyConfidence(latitude, longitude, hasMinutelyData = true)
        }
        return resolveHourlyFallbackConfidence()
    }

    fun createAdjustedCurrentWeatherForAltitude(
        cur: com.example.data.remote.CurrentWeather,
        hourly: com.example.data.remote.HourlyData?,
        mountainAltitude: Int,
        targetAltitude: Int,
        mountainName: String,
        lat: Double,
        lon: Double,
        apiUtcOffsetSeconds: Int? = null,
        units: WeatherUnits? = null,
        hourlyIndexOverride: Int? = null
    ): com.example.data.remote.CurrentWeather {
        val tempUnit = units?.temperature2m ?: "°C"
        val windUnit = units?.windSpeed10m ?: "km/h"
        val wind80Unit = units?.windSpeed80m ?: windUnit
        val gustUnit = units?.windGusts10m ?: windUnit

        // Normalize source values to metric before applying any physical formula,
        // so imperial responses never have a Celsius lapse added to Fahrenheit.
        // Strict normalizers preserve missing/corrupt observations as null so
        // downstream formulas never fabricate a calm/0°C reading.
        val baseTempC = normalizeTemperatureOrNull(cur.temperature2m, tempUnit)
        val baseWind10Kmh = normalizeWindSpeedOrNull(cur.windSpeed10m, windUnit)
        val baseWind80Kmh = cur.windSpeed80m?.let { normalizeWindSpeedOrNull(it, wind80Unit) }
        val gustReference10Kmh = baseWind10Kmh
            ?: baseWind80Kmh?.let { adjustWindWithAltitude(it, 80.0, 10.0) }
        val baseGustKmh = when {
            // An explicit gust observation that is corrupt stays unknown; never
            // replace it with a wind-derived gust.
            cur.windGusts10m != null -> normalizeWindSpeedOrNull(cur.windGusts10m, gustUnit)
            else -> gustReference10Kmh?.times(calculateDynamicGustFactor(cur.cape))
        }

        val diff = mountainAltitude - targetAltitude
        val tempAtStepC = baseTempC?.plus(diff * 0.0065)?.takeIf { it.isFinite() }

        // قانون توان باد با ارتفاع نسبی از سطح محلی (نه ارتفاع مطلق MSL) و مهار تجربی ۰.۶ تا ۱.۸
        val adjWind10mKmhAtStep = baseWind10Kmh?.let { wind ->
            adjustWindForAltitudeLayer(
                referenceWind = wind,
                fromAltitudeM = mountainAltitude.toDouble(),
                toAltitudeM = targetAltitude.toDouble(),
                referenceHeightM = 10.0
            )
        }
        val rawWind80Present = cur.windSpeed80m != null
        val estWind80mKmhAtStep = when {
            rawWind80Present -> baseWind80Kmh?.let {
                adjustWindForAltitudeLayer(
                    referenceWind = it,
                    fromAltitudeM = mountainAltitude.toDouble(),
                    toAltitudeM = targetAltitude.toDouble(),
                    referenceHeightM = 80.0
                )
            }
            adjWind10mKmhAtStep != null && adjWind10mKmhAtStep > 0.0 ->
                // اگر باد ۸۰ متری ارسال نشده باشد، باد ۱۰ متری با نیمرخ عمودی توانی
                // به تراز ۸۰ متر بالای سطح مدل تبدیل می‌شود (نه استفاده از باد ۱۰متری با مرجع ۸۰متری).
                adjustWindWithAltitude(adjWind10mKmhAtStep, 10.0, 80.0)
            adjWind10mKmhAtStep != null -> 0.0
            else -> null
        }

        // Corrupt/out-of-range pressure observations must not trigger the ISA/QNH
        // default branch and masquerade as a measured station pressure.
        val validSurfacePressure = validPressureHpa(cur.surfacePressure)
        val validQnh = validPressureHpa(cur.pressureMsl)
        val adjPressure: Double? = when {
            validSurfacePressure != null && baseTempC != null -> calculateBarometricPressure(
                basePressure = validSurfacePressure,
                baseTemp = baseTempC,
                baseAltitude = mountainAltitude.toDouble(),
                targetAltitude = targetAltitude.toDouble(),
                targetTemp = tempAtStepC,
                qnh = validQnh ?: 1013.25
            )
            validSurfacePressure != null && targetAltitude == mountainAltitude -> validSurfacePressure
            validQnh != null -> calculateBarometricPressure(
                basePressure = null,
                baseTemp = baseTempC ?: 15.0, // unused on the QNH-only branch
                baseAltitude = mountainAltitude.toDouble(),
                targetAltitude = targetAltitude.toDouble(),
                targetTemp = tempAtStepC,
                qnh = validQnh
            )
            else -> null
        }
        val baseHumidityPct = sanitizeHumidityOrNull(cur.relativeHumidity2m)
        val basePressureForHumidity = validSurfacePressure ?: validQnh?.let {
            calculateBarometricPressure(
                basePressure = null,
                baseTemp = baseTempC ?: 15.0, // unused on the QNH-only branch
                baseAltitude = mountainAltitude.toDouble(),
                targetAltitude = mountainAltitude.toDouble(),
                qnh = it
            )
        }
        val adjHumidity = baseHumidityPct?.let { baseHumidity ->
            if (basePressureForHumidity == null || adjPressure == null ||
                baseTempC == null || tempAtStepC == null
            ) {
                baseHumidity
            } else {
                adjustHumidityWithAltitude(
                    baseHumidity = baseHumidity,
                    baseTemp = baseTempC,
                    basePressure = basePressureForHumidity,
                    targetTemp = tempAtStepC,
                    targetPressure = adjPressure
                )
            }
        }
        val adjDewPointC = if (tempAtStepC != null) {
            adjHumidity?.let { calculateDewPoint(tempAtStepC, it) }
        } else {
            null
        }
        val estApparentC = calculateApparentTemperatureOrNull(
            temp = tempAtStepC,
            windSpeed = adjWind10mKmhAtStep,
            humidityPct = adjHumidity
        )

        val adjWindGustsKmh = baseGustKmh?.let { gust ->
            adjustWindForAltitudeLayer(
                referenceWind = gust,
                fromAltitudeM = mountainAltitude.toDouble(),
                toAltitudeM = targetAltitude.toDouble(),
                referenceHeightM = 10.0
            )
        }

        // زنجیرهی آفست استاندارد: متادیتای DST-aware پاسخ Open-Meteo اولویت دارد،
        // جدول اسم/مختصات فقط fallback (به‌جای حدس هاردکد)
        val offsetHours = AstronomicalCalculator.resolvePeakOffset(
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            name = mountainName,
            latitude = lat,
            longitude = lon
        )
        val currentHourIdx = hourlyIndexOverride ?: findHourlyIndexForCurrent(cur, hourly, offsetHours)
        val fallbackVisibility = hourly?.visibility?.getOrNull(currentHourIdx)
        val fallbackCloudCover = sanitizeCloudCover(hourly?.cloudCover?.getOrNull(currentHourIdx)?.toDouble())
        val adjVisibility = resolveVisibilityMeters(cur.visibility, fallbackVisibility)
        val adjCloudCover = sanitizeCloudCover(cur.cloudCover) ?: fallbackCloudCover

        // تفکیک فاز بارش بر اساس دمای مرطوب (Wet-Bulb) مطابق استاندارد WMO به‌جای دمای خشک سطحی:
        // - دمای مرطوب زیر ۱- درجه → بارش جامد (برف)
        // - دمای مرطوب بالای ۰.۵+ درجه → بارش مایع (باران)
        // - بازه میانی (باران یخ‌زده/بارش مخلوط) → کد وضعیت اصلی حفظ می‌شود
        val normalizedWeatherCode = WeatherCodeHelper.normalizeWeatherCode(cur.weatherCode)
        val finalWeatherCode = if (tempAtStepC != null) {
            adjustWeatherCodeForPhase(normalizedWeatherCode, tempAtStepC, adjHumidity)
        } else {
            normalizedWeatherCode
        }

        return cur.copy(
            // CurrentWeather.temperature2m/windSpeed10m are non-null primitives;
            // NaN is the explicit unknown sentinel when the source observation
            // is missing/corrupt (nullable fields stay null).
            temperature2m = tempAtStepC?.let { temperatureFromC(it, tempUnit) } ?: Double.NaN,
            apparentTemperature = estApparentC?.let { temperatureFromC(it, tempUnit) },
            relativeHumidity2m = adjHumidity,
            windSpeed80m = estWind80mKmhAtStep?.let { windSpeedFromKmh(it, wind80Unit) },
            windSpeed10m = adjWind10mKmhAtStep?.let { windSpeedFromKmh(it, windUnit) } ?: Double.NaN,
            surfacePressure = adjPressure,
            dewPoint2m = adjDewPointC?.let { temperatureFromC(it, tempUnit) },
            windGusts10m = adjWindGustsKmh?.let { windSpeedFromKmh(it, gustUnit) },
            visibility = adjVisibility,
            cloudCover = adjCloudCover,
            weatherCode = finalWeatherCode
        )
    }

    /**
     * Builds a source-unit hourly row and applies the same altitude/lapse/wind
     * contract as the live current observation. Keeping the row in the API
     * response's source units means evaluateSafety can normalize it once with
     * the shared units contract, avoiding double conversion in imperial mode.
     */
    fun createAdjustedHourlyCurrentForAltitude(
        hourly: HourlyData,
        hourIdx: Int,
        fallbackTime: String,
        mountainAltitude: Int,
        targetAltitude: Int,
        mountainName: String,
        lat: Double,
        lon: Double,
        apiUtcOffsetSeconds: Int? = null,
        units: WeatherUnits? = null
    ): CurrentWeather {
        val raw = CurrentWeather(
            time = hourly.time.getOrNull(hourIdx) ?: fallbackTime,
            // Missing non-null primitive observations use NaN/UNKNOWN_CODE as
            // unknown sentinels instead of fabricating a 0°C calm clear hour.
            temperature2m = hourly.temperature2m.getOrNull(hourIdx) ?: Double.NaN,
            relativeHumidity2m = hourly.relativeHumidity2m?.getOrNull(hourIdx),
            precipitation = hourly.precipitation?.getOrNull(hourIdx),
            snowfall = hourly.snowfall?.getOrNull(hourIdx),
            weatherCode = hourly.weatherCode?.getOrNull(hourIdx) ?: WeatherCodeHelper.UNKNOWN_CODE,
            windSpeed10m = hourly.windSpeed10m?.getOrNull(hourIdx) ?: Double.NaN,
            windDirection10m = hourly.windDirection10m?.getOrNull(hourIdx)?.takeIf { it.isFinite() },
            windSpeed80m = hourly.windSpeed80m?.getOrNull(hourIdx),
            windDirection80m = hourly.windDirection80m?.getOrNull(hourIdx)?.takeIf { it.isFinite() },
            surfacePressure = hourly.surfacePressure?.getOrNull(hourIdx),
            pressureMsl = hourly.pressureMsl?.getOrNull(hourIdx),
            freezingLevelHeight = hourly.freezingLevelHeight?.getOrNull(hourIdx),
            windGusts10m = hourly.windGusts10m?.getOrNull(hourIdx),
            visibility = hourly.visibility?.getOrNull(hourIdx),
            cloudCover = hourly.cloudCover?.getOrNull(hourIdx),
            isDay = hourly.isDay?.getOrNull(hourIdx),
            dewPoint2m = hourly.dewPoint2m?.getOrNull(hourIdx),
            cape = hourly.cape?.getOrNull(hourIdx),
            snowDepth = hourly.snowDepth?.getOrNull(hourIdx),
            soilTemperature0cm = hourly.soilTemperature0cm?.getOrNull(hourIdx),
            cloudCoverLow = sanitizeCloudCover(hourly.cloudCoverLow?.getOrNull(hourIdx)),
            cloudCoverMid = sanitizeCloudCover(hourly.cloudCoverMid?.getOrNull(hourIdx)),
            cloudCoverHigh = sanitizeCloudCover(hourly.cloudCoverHigh?.getOrNull(hourIdx))
        )
        return createAdjustedCurrentWeatherForAltitude(
            cur = raw,
            hourly = hourly,
            mountainAltitude = mountainAltitude,
            targetAltitude = targetAltitude,
            mountainName = mountainName,
            lat = lat,
            lon = lon,
            apiUtcOffsetSeconds = apiUtcOffsetSeconds,
            units = units,
            hourlyIndexOverride = hourIdx
        )
    }

    // ============================================================
    // ۲. شاخص‌های تخصصی (Indices) - طبق مستندات رسمی هواشناسی کوهستان
    // ============================================================

    // ۲.۱ ریسک رعد و برق (Lightning Risk Index) - طبق الگوریتم ناپایداری همرفتی اتمسفر (NOAA/CAPE)
    fun calculateLightningRisk(
        cape: Double?,
        precipitation: Double?,
        cloudCover: Double?,
        freezingLevel: Double?,
        summitElevation: Double,
        weatherCode: Int? = 0,
        lightningPotential: Double? = null
    ): Int {
        val sCape = cape?.takeIf { it.isFinite() }?.let { sanitizeCape(it) }
        val sPrecip = precipitation?.takeIf { it.isFinite() }?.let { sanitizePrecipitation(it) }
        val sCloud = sanitizeCloudCover(cloudCover)
        val sLightning = lightningPotential?.let { sanitizeCape(it) } ?: 0.0

        val isThunderCode = weatherCode == 95 || weatherCode == 96 || weatherCode == 99
        val hasConvectiveInstability = (sCape != null && sCape >= 100.0) ||
            sLightning > 0.0 || (sCloud != null && sCloud > 60.0) || isThunderCode

        // اگر هیچ ناپایداری جوی همرفتی وجود نداشته باشد (ابر/بارش پوششی عادی)، ریسک صاعقه صفر است
        if (!hasConvectiveInstability) {
            return when (weatherCode) {
                95 -> 65
                96, 99 -> 80
                else -> 0
            }
        }

        var risk = 0

        // ۰. پتانسیل مستقیم صاعقه (lightning_potential J/kg) — با همان آستانه‌های مرکزی RiskPolicy
        if (sLightning > 0.0) {
            risk += when (RiskPolicy.lightningPotential(sLightning)) {
                RiskLevel.DANGER -> 75
                RiskLevel.CAUTION -> 35
                RiskLevel.SAFE -> 0
            }
        }

        // ۱. انرژی پتانسیل همرفتی اتمسفر (CAPE J/kg) — داده غایب هیچ سهمی نمی‌گیرد
        if (sCape != null) {
            risk += when {
                sCape < 100.0 -> 0
                sCape < 500.0 -> 15
                sCape < 1000.0 -> 30
                sCape < 2500.0 -> 50
                else -> 70
            }
        }

        // ۲. شدت بارش همرفتی (Precipitation mm) — داده غایب هیچ سهمی نمی‌گیرد
        if (sPrecip != null) {
            risk += when {
                sPrecip > 5.0 -> 25
                sPrecip > 2.0 -> 15
                sPrecip > 0.5 -> 8
                else -> 0
            }
        }

        // ۳. پوشش ابر (Cloud Cover %) — داده غایب هیچ سهمی نمی‌گیرد
        if (sCloud != null) {
            risk += when {
                sCloud > 85.0 -> 10
                sCloud > 60.0 -> 5
                else -> 0
            }
        }

        // ۴. موقعیت تراز انجماد نسبت به قله (تراکم بار الکتریکی در ابرها)
        if (freezingLevel != null && freezingLevel.isFinite() &&
            summitElevation > freezingLevel && sCloud != null && sCloud > 50.0
        ) {
            risk += 10
        }

        // ۵. پایش مستقیم کدهای طوفان و صاعقه WMO
        when (weatherCode) {
            95 -> risk = maxOf(risk, 70)
            96, 99 -> risk = maxOf(risk, 85)
        }

        // ۶. قانون ایمنی و Fallback برای صاعقه خشک در مناطق غیر اروپایی/آسیایی:
        // اگر CAPE و پوشش ابر بالا است و قله بالاتراز تراز انجماد است حتی بدون داده lightning_potential
        if (sCape != null && sCape > 500.0 && sCloud != null && sCloud > 70.0 &&
            freezingLevel != null && freezingLevel.isFinite() && summitElevation > freezingLevel
        ) {
            risk = maxOf(risk, 40)
        }
        if (sCape != null && sCape > 1000.0 && sCloud != null && sCloud > 60.0) {
            risk = maxOf(risk, 45)
        }
        if (sCape != null && sCape > 2000.0) {
            risk = maxOf(risk, 60)
        }

        return risk.coerceIn(0, 100)
    }

    // ۲.۲ ریسک بهمن (Avalanche Risk Index)
    fun calculateAvalancheRisk(
        newSnow24h: Double,
        windSpeed: Double,
        tempChange24h: Double,
        slopeAngle: Double,
        aspect: String,
        tempNow: Double = 0.0,
        snowDepth: Double = 0.0,
        freezingLevelHeight: Double = 0.0,
        elevation: Double = 0.0,
        soilTemp: Double? = null,
        hourlySoilTempAvg: Double? = null
    ): Int {
        var risk = 0

        // ۱. انباشت برف تازه در ۲۴ ساعت
        risk += when {
            newSnow24h > 50.0 -> 35
            newSnow24h > 30.0 -> 25
            newSnow24h > 15.0 -> 15
            newSnow24h > 5.0 -> 8
            else -> 0
        }

        // ۲. انتقال برف با باد و انباشت نقاب برفی (Wind Slab)
        risk += when {
            windSpeed > 60.0 -> 30
            windSpeed > 40.0 -> 20
            windSpeed > 25.0 -> 10
            else -> 0
        }

        // ۳. تغییرات ناگهانی دما (Stress & Wet Avalanches)
        risk += when {
            tempChange24h > 10.0 -> 25
            tempChange24h > 5.0 -> 15
            tempChange24h < -10.0 -> 10
            else -> 0
        }

        // ۴. زاویه شیب صعود (۳۰ تا ۴۵ درجه بحرانی‌ترین شیب صعود)
        risk += when {
            slopeAngle in 30.0..45.0 -> 15
            slopeAngle in 25.0..50.0 -> 8
            else -> 0
        }

        // ۵. جبهه‌های آفتاب‌گیر (S, SE, SW همراه با افزایش دما)
        if (aspect in listOf("S", "SE", "SW") && tempChange24h > 0) {
            risk += 10
        }

        // ۶. ارتفاع خط انجماد (Freezing Level) نسبت به ارتفاع صعود (بهمن‌های سنگین و خیس)
        if (freezingLevelHeight > 0.0 && elevation > 0.0) {
            val deltaFreezing = freezingLevelHeight - elevation
            if (deltaFreezing > 300.0 && tempNow > 0.0) {
                // خط انجماد بیش از ۳۰۰ متر بالاتر از مسیر صعود است و دما مثبت است -> ذوب برف و خطر بهمن خیس
                risk += 15
            } else if (deltaFreezing > 0.0 && tempNow > 2.0) {
                risk += 10
            }
        }

        // ۷. دمای سطح خاک (soil_temperature_0cm) - تشکیل لایه روان‌کننده آب زیر برف و خطر بهمن لغزشی (Glide Avalanche)
        val estimatedSoilTemp = soilTemp ?: hourlySoilTempAvg ?: if (snowDepth > 2.0 || newSnow24h > 1.0) {
            if (tempNow > 0.0) 0.8 else 0.2 // عایق‌بندی پوشش برف: دمای خاک زیر لایه برف نزدیک ۰+ سانتی‌گراد حفظ می‌شود
        } else {
            tempNow
        }
        if (estimatedSoilTemp > 0.5 && (snowDepth > 5.0 || newSnow24h > 2.0)) {
            risk += 12
        }

        // شرایط عدم وجود برف روی دامنه
        if (newSnow24h <= 0.0 && snowDepth <= 0.0 && tempNow > 8.0) {
            return 0
        }

        // لایه‌بندی برف پایدار
        if (newSnow24h <= 0.0 && windSpeed < 20.0 && tempChange24h in -3.0..3.0) {
            risk = minOf(risk, 15)
        }

        return risk.coerceIn(0, 100)
    }

    // ۲.۳ ریسک وایت‌اوت و دید افقی (Whiteout & Cloud Ceiling Visibility Index - With High-Altitude Physics Scaling)
    fun calculateWhiteoutRisk(
        visibility: Double,
        windSpeed: Double,
        snowfall: Double,
        cloudCoverLow: Double?,
        cloudCoverTotal: Double? = null,
        weatherCode: Int = 0,
        altitude: Int = 2000,
        cloudCoverMid: Double? = null,
        cloudCoverHigh: Double? = null
    ): Int {
        // Negative visibility is the explicit "unknown" sentinel and must stay
        // negative (sanitizeVisibility would clamp it to 0 m = dense fog).
        val sVis = if (visibility.isFinite() && visibility < 0.0) {
            -1.0
        } else {
            sanitizeVisibility(visibility, default = -1.0)
        }
        val sWind = sanitizeWindSpeed(windSpeed)
        val sSnow = sanitizePrecipitation(snowfall)
        // Cloud cover uses the shared nullable contract: null/negative/non-finite
        // means unknown and must not trigger cloud-immersion thresholds.
        val sLowCloud = sanitizeCloudCover(cloudCoverLow)
        val sTotalCloud = sanitizeCloudCover(cloudCoverTotal)
        val sMidCloud = sanitizeCloudCover(cloudCoverMid)

        // ضریب تصحیح فیزیکی ارتفاع (تراکم کمتر هوا در ارتفاعات بالا >2000m و ذرات برف معلق‌تر)
        val altitudeFactor = 1.0 + ((altitude - 2000).coerceAtLeast(0) / 2000.0) * 0.5
        val effectiveSnow = sSnow * altitudeFactor

        // محاسبه لایه ابر مؤثر بر مبنای تراز ارتفاعی کوهستان (Cloud Immersion based on Elevation Tier)
        // دامنه‌ها و قلل < 2500m با ابرهای لایه پایین (Low Cloud) پوشانده می‌شوند
        // قلل مرتفع > 2500m مستقیماً در تراز ابرهای میانی (Mid Cloud ~ 700hPa/500hPa) قرار می‌گیرند
        val effectiveImmersionCloud = when {
            altitude >= 3000 && sMidCloud != null -> maxOf(sLowCloud ?: 0.0, sMidCloud)
            altitude >= 2200 && sMidCloud != null -> maxOf(sLowCloud ?: 0.0, sMidCloud * 0.85)
            else -> sLowCloud ?: 0.0
        }

        var risk = 0

        // ۱. کاهش عمق دید افقی مستقیم (Horizontal Visibility به متر)
        if (sVis >= 0.0) {
            risk += when {
                sVis < 50.0 -> 45
                sVis < 200.0 -> 30
                sVis < 500.0 -> 20
                sVis < 1000.0 -> 10
                sVis < 3000.0 -> 5
                else -> 0
            }
        } else {
            // در صورت عدم وجود داده دید (sVis < 0)، اگر پوشش ابر متراکم باشد یا بارش برف وجود داشته باشد، ریسک وایت‌اوت محاسبه شود
            if (effectiveImmersionCloud > 70.0 || (sTotalCloud ?: 0.0) > 85.0 || effectiveSnow > 0.5) {
                risk += 35
            } else if (effectiveImmersionCloud > 40.0 || effectiveSnow > 0.1) {
                risk += 20
            }
        }

        // ۲. فرو رفتن قله در ابر و مه (Cloud Immersion at Mountain Elevation)
        if (effectiveImmersionCloud > 70.0) {
            risk += 30
        } else if (effectiveImmersionCloud > 50.0) {
            risk += 15
        } else if ((sTotalCloud ?: 0.0) > 85.0 && altitude >= 2000) {
            risk += 20
        }

        // ۳. کولاک سطحی و پدیده وایت‌اوت با ضریب حساسیت ارتفاع (Blowing Snow & High Altitude Fine Particles)
        val windThreshHeavy = 45.0 / altitudeFactor
        val windThreshMod = 25.0 / altitudeFactor
        if (sWind > windThreshHeavy && (effectiveImmersionCloud > 50.0 || effectiveSnow > 0.15)) {
            risk += 35
        } else if (sWind > windThreshMod && (effectiveImmersionCloud > 50.0 || effectiveSnow > 0.15)) {
            risk += 20
        }

        // ۴. نرخ بارش برف همراه با تصحیح ارتفاع (Snowfall Rate in cm/h with Altitude Scaling)
        risk += when {
            effectiveSnow > 2.0 -> 30
            effectiveSnow > 0.5 -> 20
            effectiveSnow > 0.1 -> 10
            else -> 0
        }

        // ۵. کدهای ویژه پدیده‌های جوی مه و برف (WMO Fog & Heavy Snow)
        when (weatherCode) {
            45, 48 -> risk = maxOf(risk, 75)
            73, 75, 85, 86 -> risk = maxOf(risk, 65)
            71 -> risk = maxOf(risk, 35)
            77 -> risk = maxOf(risk, 45) // Snow grains - کاهش دید و ریسک وایت‌اوت
        }

        return risk.coerceIn(0, 100)
    }

    // ۲.۴ ریسک سرمازدگی (Frostbite Risk Index - نوارهای زمانی نمودار رسمی NWS Wind Chill)
    fun calculateFrostbiteRisk(temp: Double, windSpeed: Double, isNight: Boolean = false): Int {
        val windChill = calculateWindChill(temp, windSpeed, isNight)
        return if (windChill > -10.0) {
            0
        } else if (windChill <= -44.4) {
            100 // کمتر از ۵ دقیقه (NWS: −۴۴.۴°C / −۴۸°F و سردتر)
        } else if (windChill <= -35.6) {
            90  // ۵ تا ۱۰ دقیقه (NWS: −۳۵.۶°C / −۳۲°F و سردتر)
        } else if (windChill <= -27.8) {
            75  // ۱۰ تا ۳۰ دقیقه (NWS: −۲۷.۸°C / −۱۸°F و سردتر)
        } else if (windChill <= -20.0) {
            40  // بیش از ۳۰ دقیقه
        } else {
            minOf(30, (abs(windChill + 10.0) * 1.5).toInt())
        }
    }

    fun getFrostbiteWindowText(windChill: Double): String? {
        return when {
            windChill <= -44.4 -> "خطر سرمازدگی پوست مکشوف در کمتر از ۵ دقیقه"
            windChill <= -35.6 -> "زمان تا سرمازدگی پوست مکشوف: ۵ تا ۱۰ دقیقه"
            windChill <= -27.8 -> "زمان تا سرمازدگی پوست مکشوف: ۱۰ تا ۳۰ دقیقه"
            windChill <= -20.0 -> "هشدار سرمازدگی در تماس مداوم باد (۳۰+ دقیقه)"
            else -> null
        }
    }

    // ۲.۵ ریسک باد و وزش‌های ناگهانی (Wind & Gust Danger Level Index - UIAA/NOAA)
    fun calculateWindRisk(
        windSpeed: Double,
        windGusts: Double = 0.0,
        altitude: Int = 2000
    ): Int = RiskPolicy.windRiskScore(windSpeed, windGusts, altitude)

    // ۲.۶ ریسک تابش فرابنفش (UV Radiation Risk Index - WHO / WMO Standard Piecewise Classification)
    fun calculateUvRisk(uvIndex: Double): Int {
        val uv = sanitizeUvIndex(uvIndex)
        if (uv <= 0.0) return 0
        val risk = when {
            uv < 3.0 -> (uv / 3.0) * 20.0
            uv < 6.0 -> 20.0 + ((uv - 3.0) / 3.0) * 20.0
            uv < 8.0 -> 40.0 + ((uv - 6.0) / 2.0) * 20.0
            uv < 11.0 -> 60.0 + ((uv - 8.0) / 3.0) * 20.0
            else -> 80.0 + ((uv - 11.0) / 4.0) * 20.0
        }
        return risk.coerceIn(0.0, 100.0).toInt()
    }

    // ============================================================
    // ۳. توابع کمکی موجود (حفظ شده)
    // ============================================================

    fun calculateWindChill(temp: Double, windSpeed: Double, isNight: Boolean = false): Double {
        val safeWind = if (windSpeed < 0) 0.0 else windSpeed
        if (temp > 10.0 || safeWind < 4.8) return temp
        // NWS/NOAA wind chill formula: 13.12 + 0.6215·T − 11.37·V^0.16 + 0.3965·T·V^0.16
        // Valid for T ≤ 10°C and V ≥ 4.8 km/h. isNight is accepted for API compatibility but
        // does not affect the standard calculation (no nighttime adjustment per NWS standard).
        return minOf(
            13.12 + (0.6215 * temp) - (11.37 * safeWind.pow(0.16)) + (0.3965 * temp * safeWind.pow(0.16)),
            temp
        )
    }

    fun calculateApparentTemperature(
        temp: Double,
        windSpeed: Double,
        humidity: Double = 50.0,
        isNight: Boolean = false
    ): Double {
        return if (temp <= 10.0) {
            calculateWindChill(temp, windSpeed, isNight)
        } else if (temp >= 27.0 && humidity >= 40.0) {
            val safeWind = if (windSpeed < 0) 0.0 else windSpeed
            val e = (humidity / 100.0) * 6.105 * exp((17.27 * temp) / (237.7 + temp))
            val hi = temp + 0.33 * e - 0.7 * (safeWind / 3.6) - 4.0
            maxOf(hi, temp)
        } else {
            temp
        }
    }

    /**
     * Strict apparent-temperature resolver for nullable daily inputs. Missing
     * temperature/wind or humidity needed for heat-index calculations returns
     * `null` instead of fabricating 0°C wind or 50% humidity.
     */
    fun calculateApparentTemperatureOrNull(
        temp: Double?,
        windSpeed: Double?,
        humidityPct: Double?,
        isNight: Boolean = false
    ): Double? {
        if (temp == null || !temp.isFinite() || temp < -90.0 || temp > 60.0) return null
        if (windSpeed == null || !windSpeed.isFinite() || windSpeed < 0.0) return null
        val humidity = sanitizeHumidityOrNull(humidityPct)
        // Between 10°C and 27°C humidity does not affect the formula; at/above
        // 27°C heat index requires a finite humidity observation.
        if (temp >= 27.0 && humidity == null) return null
        return calculateApparentTemperature(temp, windSpeed, humidity ?: 50.0, isNight)
    }

    /**
     * Central 1..5 avalanche danger level derived from the 0..100 avalanche risk
     * index. Shared by the factor breakdown and hourly alerts so both always agree.
     */
    fun avalancheDangerLevel(risk0to100: Int): Int = when (risk0to100.coerceIn(0, 100)) {
        in 0..20 -> 1
        in 21..40 -> 2
        in 41..60 -> 3
        in 61..80 -> 4
        else -> 5
    }

    /** Removes leading emoji/symbol markers so shared vector icons stay the only iconography. */
    internal fun stripLeadingEmojiMarkers(text: String): String =
        text.trimStart { ch ->
            !ch.isLetterOrDigit() && ch != '[' && ch != '(' && ch != '«' && ch != '"'
        }

    /**
     * Physical-range guard for observed freezing-level height (meters): missing,
     * non-finite, negative or implausibly high values stay `null` instead of
     * painting a fabricated freezing line/gauge.
     */
    fun validFreezingLevelMeters(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it >= 0.0 && it <= 12000.0 }

    /**
     * Strict freezing-level estimate: missing/non-finite/out-of-range
     * temperatures return `null` instead of a fabricated level.
     */
    fun estimateFreezingLevelOrNull(temp: Double?, baseAltitude: Int): Int? {
        if (temp == null || !temp.isFinite() || temp < -90.0 || temp > 60.0) return null
        if (temp <= 0.0) return baseAltitude
        val deltaHeight = temp * 154.0
        val estimated = baseAltitude + deltaHeight
        if (!estimated.isFinite()) return null
        return estimated.toInt()
    }

    fun estimateFreezingLevel(temp: Double, baseAltitude: Int): Int =
        estimateFreezingLevelOrNull(temp, baseAltitude) ?: baseAltitude

    fun getUvIndexSeverityPersian(uvIndex: Double): String {
        return when {
            uvIndex < 3.0 -> "کم"
            uvIndex < 6.0 -> "متوسط"
            uvIndex < 8.0 -> "زیاد"
            uvIndex < 11.0 -> "بسیار زیاد"
            else -> "شدید و خطرناک"
        }
    }

    fun calculateDewPoint(temp: Double, relativeHumidity: Double): Double {
        val t = temp
        val rh = relativeHumidity.coerceIn(1.0, 100.0)
        val a = 17.625
        val b = 243.04
        val alpha = ((a * t) / (b + t)) + ln(rh / 100.0)
        return (b * alpha) / (a - alpha)
    }

    fun getWeatherCodeDescriptionPersian(code: Int): String {
        return when (code) {
            0 -> "صاف و آفتابی"
            1, 2, 3 -> "کمی تا قسمتی ابری"
            45, 48 -> "مه متراکم و پدیده یخ‌نشانی (Rime)"
            51, 53, 55 -> "بارش خفیف نم‌نم باران"
            56, 57 -> "باران یخ‌زده خفیف"
            61, 63, 65 -> "بارش مداوم باران متوسط تا شدید"
            66, 67 -> "باران یخ‌زده شدید و سنگین"
            71, 73, 75 -> "بارش و انباشت برف متناوب"
            77 -> "دانه‌های ریز برف"
            80, 81, 82 -> "رگبار باران شدید"
            85, 86 -> "رگبار برف و کولاک در ارتفاع"
            // 87 -> "بارش تگرگ سبک" (Non-standard WMO)
            // 89 -> "بارش تگرگ شدید" (Non-standard WMO)
            95 -> "رعدوبرق و طوفان تندری"
            96, 99 -> "رعدوبرق همراه با تگرگ سنگین"
            else -> "وضعیت نامشخص جوی"
        }
    }

    fun getWindDirectionPersian(degree: Double?): String {
        if (degree == null || !degree.isFinite()) return "نامشخص"
        val normalized = ((degree % 360.0) + 360.0) % 360.0
        val deg = (normalized + 22.5) % 360.0
        return when {
            deg < 45.0 -> "شمال"
            deg < 90.0 -> "شمال‌شرق"
            deg < 135.0 -> "شرق"
            deg < 180.0 -> "جنوب‌شرق"
            deg < 225.0 -> "جنوب"
            deg < 270.0 -> "جنوب‌غرب"
            deg < 315.0 -> "غرب"
            else -> "شمال‌غرب"
        }
    }

    // ============================================================
    // ۴. اصلاح findHourlyIndexForCurrent - فاز ۲
    // ============================================================

    fun findHourlyIndexForCurrent(
        current: CurrentWeather,
        hourly: HourlyData?,
        offsetHours: Double? = null,
        utcOffsetSeconds: Int? = null,
        lat: Double? = null,
        lon: Double? = null,
        mountainName: String? = null
    ): Int {
        if (hourly == null || hourly.time.isEmpty()) return -1
        
        // 0. Use current.time prefix directly (most reliable since they are from the same API)
        try {
            if (current.time.length >= 13) {
                val currentPrefix = current.time.take(13)
                val idx = hourly.time.indexOfFirst { it.startsWith(currentPrefix) }
                if (idx != -1) return idx
            }
        } catch (e: Exception) {
            // fallback
        }

        // ۱. تلاش برای همگام‌سازی مستقیم با زمان واقعی سیستم و آفست منطقه زمانی کوهستان برای شیفت اتوماتیک
        try {
            // Open-Meteo skill §11: use the response's own utc_offset_seconds metadata
            // rather than guessing the effective timezone. Priority: explicit
            // caller-resolved offsetHours → API response metadata (utcOffsetSeconds)
            // → name/coordinate table → device zone as the last resort.
            // (The previous hardcoded +3.5 Iran guess has been removed.)
            val calculatedOffset = when {
                utcOffsetSeconds != null -> utcOffsetSeconds / 3600.0
                lat != null && lon != null ->
                    AstronomicalCalculator.getStandardTimezoneOffset(mountainName ?: "", lat, lon)
                else -> java.time.ZoneId.systemDefault()
                    .rules.getOffset(java.time.Instant.now()).totalSeconds / 3600.0
            }
            val finalOffset = offsetHours ?: calculatedOffset
            // زمان فعلی در UTC و اعمال آفست منطقه زمانی قله (از جمله آفست‌های کسری مانند ۳.۵+ ایران) با java.time
            val utcNow = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC)
            val peakLocalTime = utcNow.plusSeconds((finalOffset * 3600.0).toLong())
            val targetPrefix = String.format(
                "%04d-%02d-%02dT%02d",
                peakLocalTime.year,
                peakLocalTime.monthValue,
                peakLocalTime.dayOfMonth,
                peakLocalTime.hour
            )
            val realIdx = hourly.time.indexOfFirst { it.startsWith(targetPrefix) }
            if (realIdx != -1) return realIdx
        } catch (e: Exception) {
            // نادیده گرفتن خطا و رفتن به متدهای سنتی
        }

        // ۲. تطابق دقیق با current.time
        val index = hourly.time.indexOf(current.time)
        if (index != -1) return index

        // ۳. تطابق با پیشوند (بدون دقیقه)
        if (current.time.length >= 13) {
            val currentPrefix = current.time.substring(0, 13)
            val idx = hourly.time.indexOfFirst { it.startsWith(currentPrefix) }
            if (idx != -1) return idx
        }

        // بدون تطابق زمانی قابل اتکا، هیچ اسلات ساعتی ساختگی (مثلاً ساعت ۰ یا
        // فقط بر اساس شماره ساعت) برنمی‌گردانیم تا ارزیابی روی داده نامرتبط انجام نشود.
        return -1
    }

    // ============================================================
    // ۵. بازنویسی تابع evaluateSafety - فاز ۲
    // ============================================================

    fun isMinutely15NativeHighResolution(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null) return false
        val isNorthAmerica = latitude in 15.0..75.0 && longitude in -170.0..-50.0 // HRRR / RAP / GFS CONUS domain
        val isCentralEurope = latitude in 43.0..58.0 && longitude in 0.0..20.0     // ICON-D2 domain
        val isFrance = latitude in 41.0..52.0 && longitude in -6.0..10.0          // AROME domain
        return isNorthAmerica || isCentralEurope || isFrance
    }

    fun evaluateSafety(
        current: CurrentWeather,
        hourly: HourlyData?,
        altitudeOverride: Int? = null,
        hourIndexOverride: Int? = null,
        slopeAngle: Double = 30.0,
        aspect: String = "N",
        offsetHours: Double? = null,
        minutely15: Minutely15Data? = null,
        summitElevation: Double? = null,
        baseElevation: Double? = null,
        daily: DailyData? = null,
        units: WeatherUnits? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        useMinutely15: Boolean = true
    ): SafetyReport {
        // The 15-minute nowcast is defined only for the live current slot.
        // Callers evaluating a specific future hour pass false so future-hour
        // reports never consume nowcast precipitation/lightning/wind values.
        val effectiveMinutely15 = minutely15.takeIf { useMinutely15 }
        val altitude = altitudeOverride ?: 2000
        val rawTargetIdx = hourIndexOverride ?: findHourlyIndexForCurrent(current, hourly, offsetHours)
        val hasUsableHourlyData = hourly != null &&
            hourly.time.isNotEmpty() &&
            rawTargetIdx >= 0 &&
            rawTargetIdx < hourly.time.size
        val targetIdx = if (hasUsableHourlyData) rawTargetIdx else -1
        val hourlyIndex = targetIdx
        val isNightCurrent = if (hourly?.isDay?.getOrNull(hourlyIndex) != null) {
            hourly.isDay.getOrNull(hourlyIndex) == 0
        } else {
            current.isDay == 0
        }

        // ======== تبدیل اجباری واحدها به استاندارد ========
        val tempUnit = units?.temperature2m ?: "°C"
        val windUnit = units?.windSpeed10m ?: "km/h"
        val wind80Unit = units?.windSpeed80m ?: units?.windSpeed10m ?: "km/h"
        val gustUnit = units?.windGusts10m ?: units?.windSpeed10m ?: "km/h"
        val precipUnit = units?.precipitation ?: "mm"
        val snowUnit = units?.snowfall ?: "cm"

        val safeTempC = normalizeTemperature(current.temperature2m, tempUnit)
        val safeWind10m = normalizeWindSpeed(current.windSpeed10m, windUnit)
        val safeWind80m = current.windSpeed80m?.let { normalizeWindSpeed(it, wind80Unit) } 
            ?: adjustWindWithAltitude(safeWind10m, 10.0, 80.0)
        val gustBaseWind10m = if (safeWind10m > 0.0) {
            safeWind10m
        } else {
            adjustWindWithAltitude(safeWind80m, 80.0, 10.0)
        }
        val safeGusts = current.windGusts10m?.let { normalizeWindSpeed(it, gustUnit) }
            ?: (gustBaseWind10m * calculateDynamicGustFactor(current.cape ?: hourly?.cape?.getOrNull(hourlyIndex)))
        val safeApparentTempC = current.apparentTemperature?.let { normalizeTemperature(it, tempUnit) }
            ?: calculateApparentTemperature(
                temp = safeTempC,
                windSpeed = safeWind10m,
                humidity = sanitizeHumidityOrNull(current.relativeHumidity2m) ?: 50.0,
                isNight = isNightCurrent
            )
        val safePrecipMm = normalizePrecipitation(
            current.precipitation ?: hourly?.precipitation?.getOrNull(hourlyIndex),
            precipUnit
        )
        val safeSnowfallCm = normalizeSnowfallCm(
            current.snowfall ?: hourly?.snowfall?.getOrNull(hourlyIndex),
            snowUnit
        )
        val safeDewPointC = current.dewPoint2m?.let { normalizeTemperature(it, tempUnit) }
            ?: current.relativeHumidity2m?.takeIf { it.isFinite() && it in 0.0..100.0 }
                ?.let { calculateDewPoint(safeTempC, it) }
        val safeSoilTempC = current.soilTemperature0cm?.let { normalizeTemperature(it, tempUnit) }
        val minutelyIndex = findActiveMinutelyIndex(effectiveMinutely15, current.time)

        // ======== داده‌های پایه نرمال‌شده ========
        val windSpeed80m = safeWind80m
        val apparentTemp = safeApparentTempC
        // فاز بارش (باران/برف) بر مبنای دمای مرطوب و واحدهای نرمال‌شده یکسان می‌شود.
        val weatherCode = adjustWeatherCodeForPhase(current.weatherCode, safeTempC, current.relativeHumidity2m)
        // رطوبت نسبی ممکن است در برخی مدل‌ها/موقعیت‌ها وجود نداشته باشد؛ مقدار null عمداً حفظ می‌شود تا
        // به‌جای نمایش عدد جعلی، در هر مصرف‌کننده به‌صورت صریح با فرض استاندارد محاسبه شود.
        val relativeHumidity = sanitizeHumidityOrNull(current.relativeHumidity2m)
        val wetBulbVal = wetBulbTemp(safeTempC, relativeHumidity)
        val sourceElevationM = summitElevation ?: altitude.toDouble()
        val validCurrentSurfacePressure = validPressureHpa(current.surfacePressure)
        val validCurrentQnh = validPressureHpa(current.pressureMsl)
        val fallbackHourlySurfacePressure = if (hasUsableHourlyData) {
            validPressureHpa(hourly?.surfacePressure?.getOrNull(hourlyIndex))
        } else null
        val surfacePressure: Double? = when {
            validCurrentSurfacePressure != null -> validCurrentSurfacePressure
            validCurrentQnh != null -> calculateBarometricPressure(
                basePressure = null,
                baseTemp = safeTempC,
                baseAltitude = altitude.toDouble(),
                targetAltitude = altitude.toDouble(),
                qnh = validCurrentQnh
            )
            fallbackHourlySurfacePressure != null -> calculateBarometricPressure(
                basePressure = fallbackHourlySurfacePressure,
                baseTemp = safeTempC - (sourceElevationM - altitude.toDouble()) * 0.0065,
                baseAltitude = sourceElevationM,
                targetAltitude = altitude.toDouble()
            )
            else -> null
        }
        val oxygenRatio: Double? = surfacePressure?.let { (it / 1013.25) * 100.0 }
        val activeMinutelyFreezing = effectiveMinutely15?.freezingLevelHeight?.getOrNull(minutelyIndex)?.takeIf { it.isFinite() && it >= 0.0 }
        val freezingLevelHeight = activeMinutelyFreezing
            ?: current.freezingLevelHeight?.takeIf { it.isFinite() && it >= 0.0 }
            ?: estimateFreezingLevel(safeTempC, altitude).toDouble()
        val resolvedVisibility = resolveVisibilityMeters(
            primary = current.visibility,
            fallback = hourly?.visibility?.getOrNull(hourlyIndex)
        )
        val lapseOffsetFromSource = (sourceElevationM - altitude.toDouble()) * 0.0065
        val DANGER_CODES = setOf(56, 57, 66, 67, 75, 82, 86, 95, 96, 99)
        val CAUTION_CODES = setOf(51, 53, 61, 63, 65, 71, 73, 80, 81, 85)

        // داده‌های ساعتی برای محاسبات ۲۴ ساعته
        val hourlySnowfallAll = hourly?.snowfall?.map { s ->
            s?.let { normalizeSnowfallCm(it, snowUnit) }
        }
        val hourlyTemp = hourly?.temperature2m ?: emptyList()
        val hourlyWind = hourly?.windSpeed10m?.filterNotNull() ?: emptyList()
        val hourlyCape = hourly?.cape?.filterNotNull() ?: emptyList()

        // ======== محاسبه برف ۲۴ ساعته و عمق برف با داده استاندارد Open-Meteo ========
        // پنجره ۲۴ ساعته شامل ساعت انتخاب‌شده است (targetIdx-23 .. targetIdx).
        val snowWindowStart = if (targetIdx >= 0) max(0, targetIdx - 23) else 0
        val hourlySnowWindow = if (targetIdx >= 0) {
            (snowWindowStart..targetIdx).mapNotNull { hourlySnowfallAll?.getOrNull(it) }
        } else emptyList()
        val hourlySnowWindowSum = hourlySnowWindow.sum()
        val currentDate = current.time.substringBefore("T")
        val dailyIndex = daily?.time?.let { times ->
            times.indexOf(currentDate).takeIf { it >= 0 } ?: 0
        } ?: 0
        val dailySnowCm = normalizeSnowfallCm(daily?.snowfallSum?.getOrNull(dailyIndex), snowUnit)
        val newSnow24h = when {
            hourlySnowWindowSum > 0.0 -> hourlySnowWindowSum
            dailySnowCm > 0.0 -> dailySnowCm
            targetIdx <= 0 && safeSnowfallCm > 0.0 -> safeSnowfallCm
            else -> 0.0
        }

        // Open-Meteo returns snow_depth in meters by default; normalize with unit check
        val currentSnowDepthUnit = units?.snowDepth ?: "m"
        android.util.Log.d("MountainSafety", "Evaluating snow depth with unit: $currentSnowDepthUnit")
        val rawSnowDepth = current.snowDepth ?: hourly?.snowDepth?.getOrNull(targetIdx)
        val apiSnowDepthCm = rawSnowDepth?.let { normalizeSnowDepthCm(it, currentSnowDepthUnit) }
        val tempNowVal = safeTempC
        val compactionRatio = if (tempNowVal < -5.0) 0.85 else if (tempNowVal < 0.0) 0.70 else 0.55
        val snowDepth = apiSnowDepthCm
            ?: if (hourlySnowWindowSum > 0.0) {
                hourlySnowWindowSum * compactionRatio // Compaction & settling ratio (نشست فیزیکی برف)
            } else if (dailySnowCm > 0.0) {
                dailySnowCm * compactionRatio
            } else if (safeSnowfallCm > 0.0) {
                safeSnowfallCm * 24.0 * compactionRatio
            } else {
                0.0
            }

        val tempChange24h = if (hourlyTemp.isNotEmpty() && targetIdx >= 24 && targetIdx < hourlyTemp.size) {
            val tempPast = hourlyTemp.getOrNull(targetIdx - 24)?.let {
                normalizeTemperature(it, tempUnit) + lapseOffsetFromSource
            }
            if (tempPast != null) safeTempC - tempPast else 0.0
        } else {
            0.0
        }

        // ======== CAPE (nullable: missing data must stay unknown) ========
        val capeRaw = current.cape ?: hourly?.cape?.getOrNull(hourlyIndex)
        val cape: Double? = sanitizeCapeOrNull(capeRaw)
        val maxCapeFuture: Double? = run {
            val futureCape = if (hasUsableHourlyData) {
                hourly?.cape?.drop(hourlyIndex)?.take(24)
                    ?.mapNotNull(::sanitizeCapeOrNull)
                    ?.maxOrNull()
            } else null
            when {
                cape != null && futureCape != null -> maxOf(cape, futureCape)
                cape != null -> cape
                else -> futureCape
            }
        }
        // Unknown cloud cover stays null for risk policy / display instead of being
        // fabricated as a clear 0% sky; numeric-only helpers receive a -1 sentinel.
        val cloudTotalRaw: Double? = sanitizeCloudCover(current.cloudCover)
            ?: sanitizeCloudCover(hourly?.cloudCover?.getOrNull(targetIdx)?.toDouble())
        val cloudTotalVal = cloudTotalRaw ?: 0.0

        // ======== شاخص‌های تخصصی ریسک ========
        // CAPE واقعی (بدون تخمین مصنوعی از کد وضعیت)؛ پتانسیل صاعقه فقط از داده صریح minutely15 می‌آید
        // تا با CAPE اشتباه گرفته نشود (هر دو واحد J/kg دارند اما آستانه‌های متفاوتی دارند).
        val currentHourCape = cape
        val curLightningPot = effectiveMinutely15?.lightningPotential?.getOrNull(minutelyIndex)

        var lightningRisk = calculateLightningRisk(
            cape = maxOf(cape ?: 0.0, (maxCapeFuture ?: 0.0) * 0.7),
            precipitation = safePrecipMm,
            cloudCover = cloudTotalVal,
            freezingLevel = freezingLevelHeight,
            summitElevation = summitElevation ?: altitude.toDouble(),
            weatherCode = weatherCode,
            lightningPotential = curLightningPot
        )

        val precipProb: Int? = if (hasUsableHourlyData) {
            hourly?.precipitationProbability?.getOrNull(hourlyIndex)
        } else null
        // تقویت هم‌افزای احتمال بارش + CAPE با همان آستانه‌های مرکزی RiskPolicy
        val lightningProbLevel = RiskPolicy.precipitation(probabilityPct = precipProb, amountMm = 0.0)
        val lightningCapeLevel = maxCapeFuture?.let { RiskPolicy.cape(it) }
        if (lightningProbLevel == RiskLevel.DANGER && lightningCapeLevel == RiskLevel.DANGER) {
            lightningRisk = maxOf(lightningRisk, 60)
        } else if (lightningProbLevel != RiskLevel.SAFE &&
            lightningCapeLevel != null && lightningCapeLevel != RiskLevel.SAFE
        ) {
            lightningRisk = maxOf(lightningRisk, 40)
        }

        val soilTempVal = safeSoilTempC ?: hourly?.soilTemperature0cm?.getOrNull(targetIdx)?.let { normalizeTemperature(it, tempUnit) }
        val hourlySoilTempAvg = hourly?.soilTemperature0cm?.filterNotNull()?.takeIf { it.isNotEmpty() }?.average()?.let { normalizeTemperature(it, tempUnit) }

        val avalancheRisk = calculateAvalancheRisk(
            newSnow24h = newSnow24h,
            windSpeed = safeWind80m,
            tempChange24h = tempChange24h,
            slopeAngle = slopeAngle,
            aspect = aspect,
            tempNow = safeTempC,
            snowDepth = snowDepth,
            freezingLevelHeight = freezingLevelHeight,
            elevation = altitude.toDouble(),
            soilTemp = soilTempVal,
            hourlySoilTempAvg = hourlySoilTempAvg
        )

        val lowCloudVal = sanitizeCloudCover(current.cloudCoverLow)
            ?: sanitizeCloudCover(hourly?.cloudCoverLow?.getOrNull(targetIdx))
            ?: cloudTotalRaw
            ?: -1.0
        val midCloudVal = sanitizeCloudCover(current.cloudCoverMid)
            ?: sanitizeCloudCover(hourly?.cloudCoverMid?.getOrNull(targetIdx))
        val highCloudVal = sanitizeCloudCover(current.cloudCoverHigh)
            ?: sanitizeCloudCover(hourly?.cloudCoverHigh?.getOrNull(targetIdx))
        val whiteoutRisk = calculateWhiteoutRisk(
            visibility = resolvedVisibility ?: -1.0,
            windSpeed = safeWind80m,
            snowfall = safeSnowfallCm,
            cloudCoverLow = lowCloudVal,
            cloudCoverTotal = cloudTotalRaw ?: -1.0,
            weatherCode = weatherCode,
            altitude = altitude,
            cloudCoverMid = midCloudVal,
            cloudCoverHigh = highCloudVal
        )

        val curGusts = safeGusts

        val windRisk = calculateWindRisk(
            windSpeed = safeWind80m,
            windGusts = curGusts,
            altitude = altitude
        )

        val frostbiteRisk = calculateFrostbiteRisk(safeTempC, safeWind10m, isNight = isNightCurrent)

        val isSnowPresent = safeSnowfallCm > 0.0 || snowDepth > 0.0 || (safePrecipMm > 0.0 && wetBulbVal <= 0.5)
        val rawUv: Double? = calculateResolvedUvIndexOrNull(
            current = current,
            hourly = hourly,
            altitude = altitude,
            mountainAltitude = summitElevation?.toInt() ?: altitude,
            snowCover = isSnowPresent,
            snowfallRate = safeSnowfallCm,
            hourlyIndex = hourlyIndex,
            daily = daily,
            offsetHours = offsetHours
        )
        val uvRisk = rawUv?.let { calculateUvRisk(it) } ?: 0

        // ======== شاخص‌های فرعی و پیشرفته بقای فنی کوهستان (فاز ۲ مکمل) ========
        val humidexVal = safeDewPointC?.let { humidex(safeTempC, it) }
        // فرمول استاندارد NWS برای سرمایش باد، باد ارتفاع ۱۰ متر را تعریف می‌کند (نه ۸۰ متر)
        val windChillVal = calculateWindChill(safeTempC, safeWind10m, isNight = isNightCurrent)
        val frostbiteMinutesVal = frostbiteTimeMinutes(windChillVal)

        val esc = calculateEscapeStrategy(
            current = current,
            hourly = hourly,
            hourlyIndex = hourlyIndex,
            minutely15 = effectiveMinutely15,
            currentElevation = altitude.toDouble(),
            summitElevation = summitElevation ?: altitude.toDouble(),
            baseElevation = baseElevation ?: (altitude - 1500.0).coerceAtLeast(1000.0),
            units = units
        )

        // ======== شاخص ترکیبی با وزن‌دهی پویا و نمایی (Dynamic Weighting System) ========
        // در شرایط بحرانی هر پارامتر (مثلاً افت شدید دما/سرمازدگی زیر ۱۰- یا باد شدید یا رعدوبرق)،
        // وزن آن پارامتر به صورت نمایی افزایش می‌یابد تا از کم‌رنگ شدن مخاطرات جانی در میانگین‌گیری جلوگیری شود.

        val tempC = safeTempC

        var wLightning = 0.25
        var wWind = 0.20
        var wWhiteout = 0.20
        var wFrostbite = 0.15
        var wAvalanche = 0.15
        var wUv = 0.05

        // تصعید پویای ضریب وزن بر اساس شدت خطر و دمای زیر صفر/سوزباد حاد
        if (tempC < -10.0 || windChillVal < -15.0 || frostbiteRisk >= 50) {
            val escalationFactor = if (tempC < -15.0 || windChillVal < -22.0 || frostbiteRisk >= 75) 2.8 else 1.9
            wFrostbite *= escalationFactor
        }
        if (windRisk >= 50) {
            wWind *= (1.0 + (windRisk - 50) / 35.0)
        }
        if (lightningRisk >= 50) {
            wLightning *= (1.0 + (lightningRisk - 50) / 30.0)
        }
        if (whiteoutRisk >= 50) {
            wWhiteout *= (1.0 + (whiteoutRisk - 50) / 35.0)
        }
        if (avalancheRisk >= 50) {
            wAvalanche *= (1.0 + (avalancheRisk - 50) / 35.0)
        }

        var weightedSum = 0.0
        var totalWeight = 0.0

        if (lightningRisk >= 0) {
            weightedSum += lightningRisk * wLightning
            totalWeight += wLightning
        }
        if (windRisk >= 0) {
            weightedSum += windRisk * wWind
            totalWeight += wWind
        }
        if (whiteoutRisk >= 0) {
            weightedSum += whiteoutRisk * wWhiteout
            totalWeight += wWhiteout
        }
        if (frostbiteRisk >= 0) {
            weightedSum += frostbiteRisk * wFrostbite
            totalWeight += wFrostbite
        }
        if (avalancheRisk >= 0) {
            weightedSum += avalancheRisk * wAvalanche
            totalWeight += wAvalanche
        }
        if (rawUv != null) {
            weightedSum += uvRisk * wUv
            totalWeight += wUv
        }

        val finalComposite = if (totalWeight > 0.0) {
            (weightedSum / totalWeight).coerceIn(0.0, 100.0).toInt()
        } else {
            0
        }

        // 1-hour & 3-hour time-derivatives for rapid change detection (Rate of Change)
        // همه مقادیر ساعتی ابتدا نرمال‌سازی واحد و سپس با همان قانون انتقال ارتفاع به تراز هدف تبدیل می‌شوند.
        fun hourlySourceTempAt(idx: Int): Double? =
            hourly?.temperature2m?.getOrNull(idx)?.let { normalizeTemperature(it, tempUnit) }

        fun hourlyTargetTempAt(idx: Int): Double? =
            hourlySourceTempAt(idx)?.plus(lapseOffsetFromSource)

        fun hourlyTargetWind80At(idx: Int): Double? {
            val w80 = hourly?.windSpeed80m?.getOrNull(idx)?.let { normalizeWindSpeed(it, wind80Unit) }
            if (w80 != null) return adjustWindForAltitudeLayer(w80, sourceElevationM, altitude.toDouble(), 80.0)
            val w10 = hourly?.windSpeed10m?.getOrNull(idx)?.let { normalizeWindSpeed(it, windUnit) } ?: return null
            // The selected hourly slot only provides 10 m wind: first move it to the
            // target terrain layer, then apply the vertical 10 m -> 80 m profile.
            val adjW10 = adjustWindForAltitudeLayer(w10, sourceElevationM, altitude.toDouble(), 10.0)
            return adjustWindWithAltitude(adjW10, 10.0, 80.0)
        }

        fun hourlyTargetGustAt(idx: Int, capeForFallback: Double?): Double? {
            val gust = hourly?.windGusts10m?.getOrNull(idx)?.let { normalizeWindSpeed(it, gustUnit) }
            if (gust != null) return adjustWindForAltitudeLayer(gust, sourceElevationM, altitude.toDouble(), 10.0)
            val wind10 = hourly?.windSpeed10m?.getOrNull(idx)?.let { normalizeWindSpeed(it, windUnit) }
            val targetWind10 = if (wind10 != null) {
                adjustWindForAltitudeLayer(wind10, sourceElevationM, altitude.toDouble(), 10.0)
            } else {
                // Best available fallback when the 10 m series is missing: derive
                // the 10 m component from the 80 m wind at the target layer.
                val w80 = hourly?.windSpeed80m?.getOrNull(idx)?.let { normalizeWindSpeed(it, wind80Unit) }
                    ?: return null
                val adjW80 = adjustWindForAltitudeLayer(w80, sourceElevationM, altitude.toDouble(), 80.0)
                adjustWindWithAltitude(adjW80, 80.0, 10.0)
            }
            return targetWind10 * calculateDynamicGustFactor(capeForFallback)
        }

        val pNow = surfacePressure
        val currentAtSourceTemp = safeTempC - lapseOffsetFromSource
        val temp1hAgoSource = if (targetIdx >= 1) hourlySourceTempAt(targetIdx - 1) ?: currentAtSourceTemp else currentAtSourceTemp
        val temp3hAgoSource = if (targetIdx >= 3) hourlySourceTempAt(targetIdx - 3) ?: currentAtSourceTemp else currentAtSourceTemp
        val p1hRaw = if (targetIdx >= 1) {
            validPressureHpa(hourly?.surfacePressure?.getOrNull(targetIdx - 1))
        } else null
        val p3hRaw = if (targetIdx >= 3) {
            validPressureHpa(hourly?.surfacePressure?.getOrNull(targetIdx - 3))
        } else null
        val p1hAgo: Double? = if (p1hRaw != null) {
            calculateBarometricPressure(p1hRaw, temp1hAgoSource, sourceElevationM, altitude.toDouble())
        } else null
        val p3hAgo: Double? = if (p3hRaw != null) {
            calculateBarometricPressure(p3hRaw, temp3hAgoSource, sourceElevationM, altitude.toDouble())
        } else null
        val pressureDrop1h: Double? = if (pNow != null && p1hAgo != null) pNow - p1hAgo else null
        val pressureDrop3h: Double? = if (pNow != null && p3hAgo != null) pNow - p3hAgo else null

        val temp1hAgoRaw = temp1hAgoSource + lapseOffsetFromSource
        val temp3hAgoRaw = temp3hAgoSource + lapseOffsetFromSource
        val wind1hAgoRaw = if (targetIdx >= 1) hourlyTargetWind80At(targetIdx - 1) ?: safeWind80m else safeWind80m

        val capeNowVal = current.cape ?: hourly?.cape?.getOrNull(targetIdx)
        val cape1hAgoVal = hourly?.cape?.getOrNull(targetIdx - 1)
        val cape3hAgoVal = hourly?.cape?.getOrNull(targetIdx - 3)

        val gustNow = safeGusts
        val gust1hAgoRaw = if (targetIdx >= 1) {
            hourlyTargetGustAt(targetIdx - 1, cape1hAgoVal) ?: gustNow
        } else gustNow
        val gust3hAgo = if (targetIdx >= 3) {
            hourlyTargetGustAt(targetIdx - 3, cape3hAgoVal) ?: gustNow
        } else gustNow

        val tempDrop1h = safeTempC - temp1hAgoRaw
        val windSurge1h = safeWind80m - wind1hAgoRaw
        val gustSurge1h = gustNow - gust1hAgoRaw
        val gustJump3h = gustNow - gust3hAgo

        // ======== تفکیک پویای نوع بارش بر اساس دمای لحظه‌ای (Rain / Snow / Freezing Rain) ========
        val curTemp = safeTempC
        val rawPrecip = safePrecipMm
        val rawSnow = safeSnowfallCm

        // فاز بارش با همان قانون دمای مرطوب مسیر جاری/ساعتی یکسان می‌شود.
        val effectiveSnowfall = when {
            rawSnow > 0.0 -> rawSnow
            wetBulbVal <= 0.5 && rawPrecip > 0.0 -> rawPrecip * 0.8
            else -> 0.0
        }
        val isFreezingRainVerglas = curTemp in -2.5..1.8 && wetBulbVal <= 0.5 &&
                rawPrecip > 0.1 && effectiveSnowfall < 0.2

        // ======== جریمه‌ها و ضرایب هم‌افزایی خطر مرکب (Multi-Hazard Synergistic Risk) ========
        // همه سطوح از سیاست مرکزی RiskPolicy گرفته می‌شوند تا آستانه‌ها با کارت‌ها یکسان بمانند.
        val dangerousCodes = DANGER_CODES
        val cautionaryCodes = CAUTION_CODES

        val temperatureLevel = RiskPolicy.temperature(safeTempC, apparentTemp)
        val coldApparentLevel = RiskPolicy.coldApparent(apparentTemp)
        val windLevel = RiskPolicy.windSpeed(safeWind80m, altitude)
        val windGustLevel = RiskPolicy.windGust(safeGusts, altitude)
        val precipitationLevel = RiskPolicy.precipitation(
            probabilityPct = precipProb,
            amountMm = safePrecipMm,
            isFreezingRain = isFreezingRainVerglas,
            period = RiskPolicy.Period.HOURLY,
            humidityPct = relativeHumidity
        )
        val probabilityLevel = RiskPolicy.precipitation(
            probabilityPct = precipProb,
            amountMm = 0.0,
            period = RiskPolicy.Period.HOURLY
        )
        val snowfallLevel = RiskPolicy.snowfall(effectiveSnowfall, RiskPolicy.Period.HOURLY)
        val capeLevel = maxCapeFuture?.let { RiskPolicy.cape(it) }
        val spreadLevel = safeDewPointC?.let {
            RiskPolicy.dewPointSpread(safeTempC - it, safeTempC)
        }
        val visibilityLevel = RiskPolicy.visibility(resolvedVisibility, cloudTotalRaw)
        val avalancheIndexLevel = RiskPolicy.hazardIndex(avalancheRisk)
        val whiteoutIndexLevel = RiskPolicy.hazardIndex(whiteoutRisk)
        val windIndexLevel = RiskPolicy.hazardIndex(windRisk)
        val lightningIndexLevel = RiskPolicy.hazardIndex(lightningRisk)
        val frostbiteIndexLevel = RiskPolicy.hazardIndex(frostbiteRisk)
        val pressureTrend3hLevel = pressureDrop3h?.let { RiskPolicy.pressureTrend3h(-it) }
        val pressureAltitudeLevel = RiskPolicy.pressureAtAltitude(surfacePressure, altitude)
        val snowDailyLevel = RiskPolicy.snowfall(newSnow24h, RiskPolicy.Period.DAILY)
        val uvLevel: RiskLevel? = rawUv?.let { RiskPolicy.uv(it, isNight = isNightCurrent) }

        val isSnowRed = snowfallLevel == RiskLevel.DANGER
        val isSnowYellow = snowfallLevel == RiskLevel.CAUTION
        val isRainRed = precipitationLevel == RiskLevel.DANGER
        val isRainYellow = precipitationLevel == RiskLevel.CAUTION

        val windOrGustSevere = windLevel == RiskLevel.DANGER || windGustLevel == RiskLevel.DANGER
        val windOrGustCaution = windLevel != RiskLevel.SAFE || windGustLevel != RiskLevel.SAFE
        val wetPrecipPresent = safePrecipMm > 0.0 || effectiveSnowfall > 0.0
        val isColdWindPrecipRed = safeTempC <= 0.0 && windOrGustSevere &&
                (safePrecipMm > 0.0 || effectiveSnowfall > 0.0 || (relativeHumidity ?: 0.0) > 85.0)
        val isColdWindPrecipYellow = safeTempC <= 3.0 && windOrGustCaution &&
                (wetPrecipPresent || (relativeHumidity ?: 0.0) > 80.0)

        var synergyPenalty = 0

        if (isColdWindPrecipRed) synergyPenalty += 35
        else if (isColdWindPrecipYellow) synergyPenalty += 20

        val isRapidChangeRed = (pressureDrop1h != null && pressureDrop1h < -2.0) ||
                pressureTrend3hLevel == RiskLevel.DANGER ||
                tempDrop1h < -3.0 || windSurge1h > 15.0 || gustSurge1h > 22.0
        val isRapidChangeYellow = (pressureDrop1h != null && pressureDrop1h < -1.2) ||
                pressureTrend3hLevel == RiskLevel.CAUTION ||
                tempDrop1h < -1.8 || windSurge1h > 9.0 || gustSurge1h > 14.0

        if (isRapidChangeRed) synergyPenalty += 30
        else if (isRapidChangeYellow) synergyPenalty += 15

        val isFreezingRainRed = isFreezingRainVerglas && safePrecipMm >= 0.8
        val isFreezingRainYellow = isFreezingRainVerglas && safePrecipMm >= 0.2

        if (isFreezingRainRed) synergyPenalty += 35
        else if (isFreezingRainYellow) synergyPenalty += 20

        if (effectiveSnowfall > 0.2 && windOrGustCaution) {
            synergyPenalty += 25
        }

        // تشدید هم‌افزایی مخاطرات چندگانه (Multi-Hazard Synergies)
        val isWindWhiteoutSynergy = windIndexLevel != RiskLevel.SAFE && whiteoutIndexLevel != RiskLevel.SAFE
        val isAvalancheWindSnowSynergy = avalancheIndexLevel != RiskLevel.SAFE &&
                (snowDailyLevel != RiskLevel.SAFE || windIndexLevel != RiskLevel.SAFE)
        val isLightningWindSynergy = lightningIndexLevel != RiskLevel.SAFE && windIndexLevel != RiskLevel.SAFE

        if (isWindWhiteoutSynergy) synergyPenalty += 20
        if (isAvalancheWindSnowSynergy) synergyPenalty += 15
        if (isLightningWindSynergy) synergyPenalty += 15

        // ======== تعیین وضعیت نهایی ایمنی ========
        val soilTemp = safeSoilTempC ?: hourly?.soilTemperature0cm?.getOrNull(targetIdx)?.let { normalizeTemperature(it, tempUnit) }
        val isVerglasRed = soilTemp != null && soilTemp <= 0.0 && safePrecipMm >= 2.0
        val isVerglasYellow = soilTemp != null && soilTemp <= 0.0 && safePrecipMm > 0.0
        val isGroundFreezeYellow = soilTemp != null && soilTemp <= 0.0 && safePrecipMm == 0.0 && (relativeHumidity ?: 0.0) >= 70.0
        val oxygenLevel = oxygenRatio?.let { RiskPolicy.oxygen(it) }

        val forcedRed = windLevel == RiskLevel.DANGER ||
                windGustLevel == RiskLevel.DANGER ||
                temperatureLevel == RiskLevel.DANGER ||
                uvLevel == RiskLevel.DANGER ||
                oxygenLevel == RiskLevel.DANGER ||
                pressureAltitudeLevel == RiskLevel.DANGER ||
                spreadLevel == RiskLevel.DANGER ||
                weatherCode in dangerousCodes ||
                isRainRed ||
                isSnowRed ||
                isFreezingRainRed ||
                isColdWindPrecipRed ||
                isRapidChangeRed ||
                isVerglasRed ||
                capeLevel == RiskLevel.DANGER ||
                visibilityLevel == RiskLevel.DANGER ||
                snowDailyLevel == RiskLevel.DANGER ||
                pressureTrend3hLevel == RiskLevel.DANGER ||
                lightningIndexLevel == RiskLevel.DANGER ||
                avalancheIndexLevel == RiskLevel.DANGER ||
                whiteoutIndexLevel == RiskLevel.DANGER ||
                windIndexLevel == RiskLevel.DANGER ||
                frostbiteIndexLevel == RiskLevel.DANGER

        val forcedYellow = !forcedRed && (
                !hasUsableHourlyData ||
                        windLevel == RiskLevel.CAUTION ||
                        windGustLevel == RiskLevel.CAUTION ||
                        temperatureLevel == RiskLevel.CAUTION ||
                        uvLevel == RiskLevel.CAUTION ||
                        oxygenLevel == RiskLevel.CAUTION ||
                        pressureAltitudeLevel == RiskLevel.CAUTION ||
                        weatherCode in cautionaryCodes ||
                        isRainYellow ||
                        isSnowYellow ||
                        isFreezingRainYellow ||
                        isColdWindPrecipYellow ||
                        isRapidChangeYellow ||
                        isVerglasYellow ||
                        isGroundFreezeYellow ||
                        capeLevel == RiskLevel.CAUTION ||
                        visibilityLevel == RiskLevel.CAUTION ||
                        snowDailyLevel == RiskLevel.CAUTION ||
                        pressureTrend3hLevel == RiskLevel.CAUTION ||
                        spreadLevel == RiskLevel.CAUTION ||
                        lightningIndexLevel == RiskLevel.CAUTION ||
                        avalancheIndexLevel == RiskLevel.CAUTION ||
                        whiteoutIndexLevel == RiskLevel.CAUTION ||
                        windIndexLevel == RiskLevel.CAUTION ||
                        frostbiteIndexLevel == RiskLevel.CAUTION
                )

        val maxIndividualRisk = maxOf(lightningRisk, avalancheRisk, whiteoutRisk, windRisk, frostbiteRisk, uvRisk)
        var totalRiskCalc = maxOf((finalComposite + synergyPenalty).toDouble(), maxIndividualRisk * 0.85)

        // قانون تشدید تصاعدی هم‌افزایی (Multi-Hazard Synergy Multiplier):
        if (isWindWhiteoutSynergy) {
            totalRiskCalc = maxOf(totalRiskCalc, maxOf(windRisk, whiteoutRisk) * 1.4)
        }
        if (isAvalancheWindSnowSynergy) {
            totalRiskCalc = maxOf(totalRiskCalc, avalancheRisk * 1.3)
        }
        if (isLightningWindSynergy) {
            totalRiskCalc = maxOf(totalRiskCalc, maxOf(lightningRisk, windRisk) * 1.25)
        }

        val effectiveComposite = totalRiskCalc.coerceIn(0.0, 100.0).toInt()

        val compositeLevel = RiskPolicy.hazardIndex(effectiveComposite)
        val finalStatus = when {
            forcedRed || compositeLevel == RiskLevel.DANGER -> SafetyStatus.RED
            forcedYellow || compositeLevel == RiskLevel.CAUTION -> SafetyStatus.YELLOW
            else -> SafetyStatus.GREEN
        }

        // Direct calculated risk score without artificial score coercion
        val finalRiskScore = effectiveComposite

        // ======== تطبیق و هماهنگ‌سازی استراتژی فرار با وضعیت نهایی ایمنی ========
        val finalEsc = when {
            finalStatus == SafetyStatus.RED &&
                    esc.action != "DESCEND_IMMEDIATELY" && esc.action != "HOLD_POSITION" -> {
                val summit = summitElevation ?: altitude.toDouble()
                val base = baseElevation ?: (altitude - 1500.0).coerceAtLeast(1000.0)
                val midPoint = (summit + base) / 2.0
                if (altitude > midPoint) {
                    EscapeStrategy(
                        action = "DESCEND_IMMEDIATELY",
                        targetElevation = base,
                        reason = "به دلیل شرایط اقلیمی فوق‌بحرانی، طوفان یا سوزباد شدید، ادامه صعود فاقد ضریب ایمنی است. فرود فوری به سمت کمپ پایه الزامی است!"
                    )
                } else {
                    EscapeStrategy(
                        action = "HOLD_POSITION",
                        targetElevation = altitude.toDouble(),
                        reason = "به دلیل مخاطرات شدید جوی و ناپایداری شرایط، از صعود به ارتفاعات بالاتر خودداری کرده و در اولین پناهگاه یا کمپ امن توقف کنید."
                    )
                }
            }
            finalStatus == SafetyStatus.YELLOW && esc.action == "CONTINUE" -> {
                EscapeStrategy(
                    action = "CAUTION",
                    targetElevation = summitElevation ?: altitude.toDouble(),
                    reason = "شرایط جوی صعود نیازمند تدابیر ایمنی ویژه است. صعود صرفاً با تجهیزات کامل زمستانه، پوشش گورتکس و پایش مستمر هوای قله مجاز می‌باشد."
                )
            }
            else -> esc
        }

        // ======== تولید لیست‌های پویا (بر اساس شاخص‌ها و تراز دقیق ارتفاعی) ========
        val environmentalHazards = mutableListOf<String>()
        val environmentalHazardLevels = mutableListOf<RiskLevel>()
        val riskAssessmentBasics = mutableListOf<String>()
        val recommendationItems = mutableListOf<RecommendationItem>()
        fun addHazard(level: RiskLevel, text: String) {
            environmentalHazards.add(stripLeadingEmojiMarkers(text))
            environmentalHazardLevels.add(level)
        }
        fun addRecommendation(priority: Int, level: RiskLevel, text: String) {
            recommendationItems.add(RecommendationItem(priority, stripLeadingEmojiMarkers(text), level))
        }
        fun formatVisibilityText(vis: Double?): String = when {
            vis == null -> "نامشخص (داده دید افقی در دسترس نیست)"
            vis >= 1000.0 -> "${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", vis / 1000.0))} کیلومتر"
            else -> "${PersianDateHelper.formatToPersianDigits(vis.toInt())} متر"
        }
        val visibilityMeters = resolvedVisibility
        val elevFormatted = PersianDateHelper.formatToPersianDigits(altitude)
        val elevTag = "[تراز ${elevFormatted}m]"

        // ======== موتور تصمیم‌گیری زمان بازگشت اجباری (Dynamic Turnaround Time Engine) ========
        val currentIdx = if (hasUsableHourlyData) targetIdx else -1
        var hazardHourStr: String? = null
        var safeWindowHours = 0
        var hazardReason: String? = null

        val usableHourly = if (hasUsableHourlyData) hourly else null
        if (usableHourly != null && currentIdx in usableHourly.time.indices) {
            val searchEnd = (currentIdx + 12).coerceAtMost(usableHourly.time.size)
            for (i in currentIdx until searchEnd) {
                val h = usableHourly
                val hTempSource = normalizeTemperature(h.temperature2m?.getOrNull(i), tempUnit)
                val hTemp = hTempSource + lapseOffsetFromSource
                val hWind80Norm = h.windSpeed80m?.getOrNull(i)?.let { normalizeWindSpeed(it, wind80Unit) }
                val hWind10Norm = h.windSpeed10m?.getOrNull(i)?.let { normalizeWindSpeed(it, windUnit) }
                val hWind10Target = hWind10Norm?.let {
                    adjustWindForAltitudeLayer(it, sourceElevationM, altitude.toDouble(), 10.0)
                }
                val hWind80Target = hWind80Norm?.let {
                    adjustWindForAltitudeLayer(it, sourceElevationM, altitude.toDouble(), 80.0)
                } ?: hWind10Target?.let { adjustWindWithAltitude(it, 10.0, 80.0) }
                val hWind = hWind80Target ?: hWind10Target ?: 0.0
                val hGustFactor = calculateDynamicGustFactor(h.cape?.getOrNull(i))
                val hGustExplicit = h.windGusts10m?.getOrNull(i)?.let { normalizeWindSpeed(it, gustUnit) }
                val hGust = if (hGustExplicit != null) {
                    adjustWindForAltitudeLayer(hGustExplicit, sourceElevationM, altitude.toDouble(), 10.0)
                } else {
                    (hWind10Target ?: hWind80Target ?: 0.0) * hGustFactor
                }
                val hPrecip = normalizePrecipitation(h.precipitation?.getOrNull(i), precipUnit)
                val hProb = h.precipitationProbability?.getOrNull(i)
                val hHumidity = h.relativeHumidity2m?.getOrNull(i)
                val rawHCode = h.weatherCode?.getOrNull(i) ?: 0
                val hCode = adjustWeatherCodeForPhase(rawHCode, hTemp, hHumidity)
                val hCape = sanitizeCape(h.cape?.getOrNull(i))
                val hVisRaw = h.visibility?.getOrNull(i)?.takeIf { it.isFinite() && it >= 0.0 }
                val hVisHazard = hVisRaw != null && RiskPolicy.visibility(hVisRaw, null)?.isAtLeast(RiskLevel.CAUTION) == true
                val hWindLevel = RiskPolicy.windSpeed(hWind, altitude)
                val hGustLevel = RiskPolicy.windGust(hGust, altitude)
                val hPrecipLevel = RiskPolicy.precipitation(
                    probabilityPct = hProb,
                    amountMm = hPrecip,
                    period = RiskPolicy.Period.HOURLY,
                    humidityPct = hHumidity
                )
                val hCapeLevel = RiskPolicy.cape(hCape)

                val isHazard = hWindLevel != RiskLevel.SAFE ||
                    hGustLevel != RiskLevel.SAFE ||
                    hPrecipLevel != RiskLevel.SAFE ||
                    hCode in dangerousCodes ||
                    hCapeLevel != RiskLevel.SAFE ||
                    hVisHazard
                if (isHazard) {
                    val tStr = h.time.getOrNull(i)
                    if (tStr != null && tStr.contains("T")) {
                        val hourPart = tStr.substringAfter("T").take(5)
                        hazardHourStr = PersianDateHelper.formatToPersianDigits(hourPart)
                    }
                    safeWindowHours = (i - currentIdx).coerceAtLeast(0)
                    hazardReason = when {
                        hWindLevel != RiskLevel.SAFE || hGustLevel != RiskLevel.SAFE ->
                            "ورود باد طوفانی (${PersianDateHelper.formatToPersianDigits(maxOf(hWind, hGust).toInt())} ک.م/س)"
                        hCapeLevel != RiskLevel.SAFE -> "افزایش شدید شارژ الکتریکی و خطر صاعقه"
                        hVisHazard -> "افت شدید دید افقی (وایت‌اوت)"
                        hPrecipLevel != RiskLevel.SAFE -> "آغاز بارش‌های تهاجمی"
                        else -> "ناپایداری شدید جوی"
                    }
                    break
                }
            }
        }

        if (finalEsc.action == "DESCEND_IMMEDIATELY" || finalEsc.action == "HOLD_POSITION") {
            addRecommendation(0, RiskLevel.DANGER, "اقدام فرار تاکتیکی فوری: ${finalEsc.reason}")
            addRecommendation(0, RiskLevel.DANGER, "زمان بازگشت اجباری (Turnaround Time): [هم‌اکنون - بی‌درنگ] — شرایط در تراز جاری فوق‌بحرانی است، زمان صعود پایان یافته و فرود اضطراری الزامی است.")
        } else if (hazardHourStr != null) {
            if (safeWindowHours == 0) {
                addRecommendation(0, RiskLevel.DANGER, "زمان بازگشت اجباری (Turnaround Time): [هم‌اکنون - بی‌درنگ] — $hazardReason؛ صعود خاتمه یافته و فرود سریع الزامی است.")
            } else {
                val safeWinStr = PersianDateHelper.formatToPersianDigits(safeWindowHours)
                addRecommendation(0, RiskLevel.DANGER, "زمان بازگشت اجباری (Turnaround Time): [ساعت $hazardHourStr] — چرخش قطعی به سمت فرود صرف‌نظر از موقعیت به دلیل $hazardReason (پنجره زمان امن باقی‌مانده: $safeWinStr ساعت).")
            }
        } else {
            addRecommendation(4, RiskLevel.DANGER, "قانون زمان بازگشت (Turnaround Time): تعیین ساعت قطعی چرخش به سمت فرود (حداکثر ۱۳:۰۰) صرف‌نظر از فاصله باقی‌مانده تا قله، جهت جلوگیری از برخورد به تاریکی و طوفان‌های عصرگاهی.")
        }

        if (finalEsc.action == "CAUTION") {
            addRecommendation(1, RiskLevel.CAUTION, "احتیاط تاکتیکی صعود: ${finalEsc.reason}")
        }

        // ۱. هیپوکسی و ارتفاع‌زدگی (تطبیق ۱۰۰٪ با لایه‌های ارتفاعی و سیاست مرکزی اکسیژن)
        val oxValueStr = oxygenRatio?.let {
            "${PersianDateHelper.formatToPersianDigits(it.toInt())}٪"
        } ?: "نامشخص"
        val highAltitudeZoneDanger = altitude >= 4500
        val oxygenDanger = oxygenLevel == RiskLevel.DANGER
        val highAltitudeZoneCaution = altitude >= 3500
        val oxygenCaution = oxygenLevel == RiskLevel.CAUTION
        when {
            highAltitudeZoneDanger -> {
                addHazard(RiskLevel.DANGER, "$elevTag ریسک حیاتی هیپوکسی در ارتفاع بسیار بالا: غلظت اکسیژن موثر $oxValueStr. خطر جدی ادم ریوی (HAPE) و مغزی (HACE)؛ کاهش فوری ارتفاع در نخستین نشانه‌ها الزامی است.")
                addRecommendation(1, RiskLevel.DANGER, "پروتکل صعود در ارتفاع بسیار بالا (تراز بالای ۴۵۰۰m - اکسیژن موثر $oxValueStr): توقف کوتاه و هدفمند در قله (حداکثر ۱۰ تا ۱۵ دقیقه)، پرهیز از خواب و استراحت طولانی، پایش تنفس و تعادل و فرود فوری پس از لمس قله.")
            }
            oxygenDanger -> {
                addHazard(RiskLevel.DANGER, "$elevTag ریسک حیاتی هیپوکسی در تراز فعلی: غلظت اکسیژن موثر $oxValueStr (کاهش شدید فشار جوی). خطر جدی ادم ریوی (HAPE) و مغزی (HACE)؛ کاهش فوری ارتفاع در نخستین نشانه‌ها الزامی است.")
                addRecommendation(1, RiskLevel.DANGER, "پروتکل کاهش بار هیپوکسی (اکسیژن موثر $oxValueStr در تراز فعلی): توقف هدفمند و پرهیز از فعالیت طولانی، پایش تنفس و تعادل و کاهش فوری ارتفاع در صورت تشدید علائم.")
            }
            highAltitudeZoneCaution -> {
                addHazard(RiskLevel.DANGER, "$elevTag ریسک شدید کوه‌زدگی حاد (AMS) و هیپوکسی: اکسیژن موثر $oxValueStr. احتمال سرگیجه، تنگی نفس و در صورت صعود سریع، ادم ریوی (HAPE).")
                addRecommendation(2, RiskLevel.DANGER, "پروتکل ارتفاع بالا (تراز ۳۵۰۰m تا ۴۵۰۰m - اکسیژن موثر $oxValueStr): گام‌برداری یکنواخت، تنفس عمیق شکمی، نوشیدن زیاد مایعات و کاهش ۵۰۰ متری ارتفاع در صورت مشاهده سردرد شدید یا سرفه خشک.")
            }
            altitude >= 2500 -> {
                addHazard(RiskLevel.CAUTION, "$elevTag ریسک متوسط کوه‌زدگی (AMS): غلظت اکسیژن موثر $oxValueStr. احتمال سردرد خفیف و کاهش توان هوازی.")
                addRecommendation(3, RiskLevel.CAUTION, "پروتکل ارتفاع متوسط (تراز ۲۵۰۰m تا ۳۵۰۰m - اکسیژن موثر $oxValueStr): گام‌برداری همپا، کنترل تنفس شکمی و استراحت‌های کوتاه ۵ دقیقه‌ای در هر ساعت صعود.")
            }
            oxygenCaution -> {
                addHazard(RiskLevel.CAUTION, "$elevTag ریسک هیپوکسی خفیف به دلیل کاهش فشار جوی در تراز فعلی: غلظت اکسیژن موثر $oxValueStr. احتمال سردرد خفیف و کاهش توان هوازی.")
                addRecommendation(3, RiskLevel.CAUTION, "پروتکل پایش هیپوکسی در فشار جوی پایین (اکسیژن موثر $oxValueStr): گام‌برداری یکنواخت، استراحت‌های کوتاه و کاهش ارتفاع در صورت تشدید علائم.")
            }
        }

        // ۲. ریسک ریزش سنگ و ذوب/انجماد متناوب صخره‌ها
        val temp2m = safeTempC
        val isFreezeThawRange = temp2m in -3.5..4.5
        val tempStr = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", temp2m))
        if (altitude >= 1800 && isFreezeThawRange && ((rawUv != null && rawUv > 4.0) || safePrecipMm > 0.1 || (cloudTotalRaw != null && cloudTotalRaw < 50.0))) {
            addHazard(RiskLevel.CAUTION, "$elevTag ریسک ریزش سنگ و سنگ‌پرانی: چرخه متناوب انجماد و ذوب یخ صخره‌ها در دمای $tempStr°C (خطر سقوط سنگ در دهلیزها و دیواره‌ها).")
            addRecommendation(3, RiskLevel.CAUTION, "پروتکل عبور از معابر ریزشی (چرخه انجماد/ذوب در دمای $tempStr°C): بستن اجباری کلاه کاسک (Helmet)، عبور سریع و تک‌به‌تک از دهلیزها و پرهیز از توقف زیر دیواره‌های آفتاب‌گیر.")
        }

        // ۳. تشکیل لایه یخی و یخ شیشه‌ای (Verglas / Black Ice)
        val verglasHazardLevel: RiskLevel? = when {
            isVerglasRed || isFreezingRainRed -> RiskLevel.DANGER
            isVerglasYellow || isFreezingRainVerglas ||
                    (safePrecipMm > 0.0 && kotlin.math.abs(altitude - freezingLevelHeight) < 400.0 && temp2m <= 1.0) -> RiskLevel.CAUTION
            else -> null
        }
        if (verglasHazardLevel != null) {
            addHazard(verglasHazardLevel, "$elevTag خطر باران یخ‌زده و تشکیل لایه یخی شیشه‌ای (Verglas) روی صخره‌ها در تراز صعود.")
            addRecommendation(3, verglasHazardLevel, "پروتکل عبور از یخ شیشه‌ای (Verglas): بستن اجباری کرامپون ۱۲ شاخه و استفاده از کلنگ در عبور از صخره‌های $elevTag جهت جلوگیری از سقوط.")
        } else if (soilTemp != null && soilTemp <= 0.0) {
            val soilTempStr = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", soilTemp))
            addHazard(RiskLevel.CAUTION, "$elevTag خطر انجماد سطح خاک و صخره‌های مسیر (Black Ice): دمای سطح زمین $soilTempStr°C و سطح مسیر کاملاً لغزنده است.")
            addRecommendation(3, RiskLevel.CAUTION, "پروتکل گام‌برداری روی زمین و سنگ‌های یخ‌زده (دمای سطح خاک $soilTempStr°C): احتیاط شدید در عبور از دهلیزها و سنگ‌های سایه‌گیر، استفاده از کرامپون/یخ‌شکن و جفت باتوم.")
        }

        // ۴. سرمازدگی و سوزباد
        val appTempStr = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", apparentTemp))
        if (frostbiteIndexLevel == RiskLevel.DANGER || coldApparentLevel == RiskLevel.DANGER) {
            val fbMStr = if (frostbiteMinutesVal != null) PersianDateHelper.formatToPersianDigits(frostbiteMinutesVal) else "۱۵"
            addHazard(RiskLevel.DANGER, "$elevTag سوزباد شدید و خطر سرمازدگی آنی پوست: دمای محسوس $appTempStr°C و سوزباد طوفانی.")
            addRecommendation(2, RiskLevel.DANGER, "پروتکل پوشش سوزباد (دمای محسوس ${appTempStr}°C، خطر سرمازدگی پوست در $fbMStr دقیقه): لایه‌بندی سه‌گانه سنگین (بیس گرمایی، پر/پلار ضخیم، هاردشل گورتکس) + بالاکلاوا، عینک طوفان کت ۴ و دستکش رزرو.")
        } else if (frostbiteIndexLevel == RiskLevel.CAUTION || coldApparentLevel == RiskLevel.CAUTION) {
            addHazard(RiskLevel.CAUTION, "$elevTag سوزباد و برودت هوا: دمای محسوس $appTempStr°C و رطوبت سرد در تراز خط‌الرأس.")
            addRecommendation(4, RiskLevel.CAUTION, "پروتکل لایه‌بندی برودت (دمای محسوس ${appTempStr}°C): استفاده از کاپشن گورتکس بادگیر، دستکش گرم و پوشش عایق صورت.")
        }

        // ۵. باد و گرده‌نوردی
        val windStr = PersianDateHelper.formatToPersianDigits(windSpeed80m.toInt())
        val gustStr = PersianDateHelper.formatToPersianDigits(gustNow.toInt())
        if (windOrGustSevere) {
            addHazard(RiskLevel.DANGER, "$elevTag بادهای طوفانی خط‌الرأس ($windStr ک.م/س): خطر سقوط و برهم خوردن تعادل روی تیغه‌ها.")
            addRecommendation(1, RiskLevel.DANGER, "پروتکل پیمایش باد طوفانی (باد ${windStr}km/h، تندباد ${gustStr}km/h): پرهیز قطعی از صعود روی گرده‌های سنگی باریک و تیغه‌ها؛ کاهش مرکز ثقل و اتکا به جفت باتوم قفل‌شده.")
        } else if (windOrGustCaution) {
            addHazard(RiskLevel.CAUTION, "$elevTag جریانات شدید باد سطحی ($windStr ک.م/س): نیاز به تثبیت تجهیزات و کاهش مرکز ثقل.")
        }

        // ۶. رعدوبرق و صاعقه
        if (!hasUsableHourlyData) {
            addHazard(RiskLevel.CAUTION, "$elevTag داده‌های ساعتی کامل یا ساعت انتخاب‌شده در دسترس نیست (عدم قطعیت در پیش‌بینی ساعتی روند جوی و استراتژی فرار).")
        }
        val capeValueStr = maxCapeFuture?.let {
            "CAPE ${PersianDateHelper.formatToPersianDigits(it.toInt())} J/kg"
        } ?: "CAPE نامشخص"
        val lpNowStr = curLightningPot?.takeIf { it.isFinite() && it >= 0.0 }
            ?.let { PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.0f", it)) }
        val lpDetailPart = if (lightningIndexLevel != RiskLevel.SAFE && lpNowStr != null) {
            "، پتانسیل صاعقه $lpNowStr J/kg"
        } else ""
        if (lightningIndexLevel == RiskLevel.DANGER || capeLevel == RiskLevel.DANGER) {
            addHazard(RiskLevel.DANGER, "$elevTag ناپایداری همرفتی یا پتانسیل بالای تخلیه الکتریکی ($capeValueStr$lpDetailPart): خطر قاطع صاعقه و تخلیه الکتریکی بر روی قله.")
            addRecommendation(1, RiskLevel.DANGER, "پروتکل صاعقه همرفتی ($capeValueStr$lpDetailPart - ناپایداری شدید): تخلیه فوری خط‌الرأس و تیغه‌ها، دور کردن ابزار فلزی (کلنگ و باتوم به ۱۰ متری) و نشستن چمباتمه روی زیرانداز عایق.")
        } else if (lightningIndexLevel == RiskLevel.CAUTION || capeLevel == RiskLevel.CAUTION) {
            addHazard(RiskLevel.CAUTION, "$elevTag پتانسیل صاعقه موضعی ($capeValueStr$lpDetailPart): شارژ الکتریکی اتمسفر و خطر برخورد آذرخش در ارتفاعات.")
        }

        // ۶.۱. هشدار احتمال بارش و همرفت (Precipitation Probability & Convective Alert)
        if (probabilityLevel == RiskLevel.DANGER && capeLevel != null && capeLevel != RiskLevel.SAFE) {
            val probPStr = precipProb?.let { PersianDateHelper.formatToPersianDigits(it) } ?: "نامشخص"
            addHazard(RiskLevel.DANGER, "$elevTag هشدار: احتمال بالای بارش همرفتی ($probPStr٪) همراه با CAPE بالا - خطر صاعقه قابل‌توجه!")
        }
        if (probabilityLevel == RiskLevel.DANGER) {
            val probPStr = precipProb?.let { PersianDateHelper.formatToPersianDigits(it) } ?: "نامشخص"
            addHazard(RiskLevel.DANGER, "$elevTag هشدار فوری: احتمال بارش شدید ($probPStr٪) در ساعت آینده - آماده‌باش پوشش ضدباران!")
            addRecommendation(2, RiskLevel.DANGER, "احتمال بارش $probPStr٪ - پوشش ضدآب و عایق‌بندی کوله‌پشتی الزامی است.")
        } else if (probabilityLevel == RiskLevel.CAUTION) {
            val probPStr = precipProb?.let { PersianDateHelper.formatToPersianDigits(it) } ?: "نامشخص"
            addHazard(RiskLevel.CAUTION, "$elevTag هشدار فوری احتمال بارش نزدیک ($probPStr٪): احتمال بالای بارش/رگبار در بازه کوتاه‌مدت پیش‌رو.")
            addRecommendation(2, RiskLevel.CAUTION, "پروتکل پیشگیری بارش فوری (احتمال بارش $probPStr٪): پوشیدن سریع لایه ضدآب (کاپشن گورتکس/پانچو) و عایق‌بندی کوله‌پشتی قبل از خیس شدن لایه‌های گرمایشی.")
        }

        // ۷. وایت‌اوت و دید صفر
        val visStr = formatVisibilityText(visibilityMeters)
        if (whiteoutIndexLevel == RiskLevel.DANGER || visibilityLevel == RiskLevel.DANGER) {
            addHazard(RiskLevel.DANGER, "$elevTag مه یخ‌بندان متراکم و وایت‌اوت (دید $visStr): خطر گم‌شدگی کامل و سقوط از پرتگاه.")
            addRecommendation(1, RiskLevel.DANGER, "پروتکل مسیریابی دید صفر (وایت‌اوت - دید $visStr): توقف حرکت بدون تراک GPS آنلاین/آفلاین کالیبره‌شده؛ انطباق گام‌به‌گام روی گرای قطب‌نما جهت جلوگیری از سقوط.")
        } else if (whiteoutIndexLevel == RiskLevel.CAUTION || visibilityLevel == RiskLevel.CAUTION) {
            addHazard(RiskLevel.CAUTION, "$elevTag کاهش شدید دید افقی ($visStr) و اشباع رطوبتی تراز قله.")
        }

        // ۸. بهمن و پایداری برف
        val snowStr = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", newSnow24h))
        if (avalancheIndexLevel == RiskLevel.DANGER || snowDailyLevel == RiskLevel.DANGER) {
            addHazard(RiskLevel.DANGER, "$elevTag خطر بهمن تخته‌ای: نشست $snowStr سانتی‌متر برف تازه روی شیب‌های ۳۰ تا ۴۵ درجه.")
            addRecommendation(2, RiskLevel.DANGER, "پروتکل پایداری برف و بهمن (نشست $snowStr cm برف تازه): همراه داشتن و تست اجباری تجهیزات سه‌گانه نجات بهمن (بیپ/فرستنده ARTVA فعال، میل گمانه و بیل برف).")
        } else if (avalancheIndexLevel == RiskLevel.CAUTION || snowDailyLevel == RiskLevel.CAUTION) {
            addHazard(RiskLevel.CAUTION, "$elevTag ریسک بهمن متوسط: عدم پایداری لایه‌های برف تازه در شیب‌های زیر باد.")
        } else if (tempChange24h > 5.0 && (snowDailyLevel != RiskLevel.SAFE || snowDepth > 0)) {
            addHazard(RiskLevel.CAUTION, "$elevTag ریسک بهمن برفی مرطوب (Wet Avalanche): ذوب ناگهانی برف به دلیل افزایش دما.")
        }

        // ۹. تغییرات ناگهانی جوی (Rapid Barometric Drop & Temp Drop)
        val rapidPressureDrop = pressureTrend3hLevel == RiskLevel.DANGER ||
                (pressureDrop1h != null && pressureDrop1h < -1.5)
        if (rapidPressureDrop) {
            val isOneHourDrop = pressureDrop1h != null && pressureDrop1h < -1.5
            val pDropVal = if (isOneHourDrop) abs(pressureDrop1h!!) else abs(pressureDrop3h ?: 0.0)
            val pDropPeriod = if (isOneHourDrop) "۱ ساعت" else "۳ ساعت"
            val pDropStr = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", pDropVal))
            addHazard(RiskLevel.DANGER, "$elevTag افت شدید فشار بارومتریک (-$pDropStr hPa در $pDropPeriod): نشانه حتمی ورود طوفان سهمگین کوهستان!")
            addRecommendation(1, RiskLevel.DANGER, "اجرای پروتکل فرار بارومتریک (افت فشار -$pDropStr hPa در $pDropPeriod): ورود حتمی طوفان سهمگین کوهستان؛ آماده‌باش کامل و اقدام بی‌درنگ جهت فرود یا صعود به اولین جان‌پناه امن.")
        } else if (pressureTrend3hLevel == RiskLevel.CAUTION) {
            addHazard(RiskLevel.CAUTION, "$elevTag روند کاهشی فشار بارومتریک: احتمال ورود جبهه ناپایدار جوی در ساعات آینده.")
        }
        if (pressureAltitudeLevel == RiskLevel.DANGER) {
            val surfStr = surfacePressure?.let { PersianDateHelper.formatToPersianDigits(it.toInt()) } ?: "نامشخص"
            val expectedStr = PersianDateHelper.formatToPersianDigits(RiskPolicy.standardPressureAt(altitude).toInt())
            addHazard(RiskLevel.DANGER, "$elevTag افت شدید فشار سطح نسبت به فشار استاندارد تراز ($surfStr در برابر $expectedStr هکتوپاسکال): نشانه ناپایداری شدید جوی یا کم‌فشاری غیرعادی.")
        } else if (pressureAltitudeLevel == RiskLevel.CAUTION) {
            val surfStr = surfacePressure?.let { PersianDateHelper.formatToPersianDigits(it.toInt()) } ?: "نامشخص"
            val expectedStr = PersianDateHelper.formatToPersianDigits(RiskPolicy.standardPressureAt(altitude).toInt())
            addHazard(RiskLevel.CAUTION, "$elevTag فشار سطح پایین‌تر از حد انتظار تراز ($surfStr در برابر $expectedStr هکتوپاسکال): احتمال ناپایداری جوی.")
        }
        if (tempDrop1h < -2.5) {
            val tDropStr = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", abs(tempDrop1h)))
            addHazard(RiskLevel.CAUTION, "$elevTag سقوط ناگهانی دما (-$tDropStr°C در ۱ ساعت): عبور جبهه سرد و خطر هیپوترمی آنی!")
        }

        // ۱۰. ترکیب کشنده و مخاطرات هم‌افزا
        if (isWindWhiteoutSynergy) {
            addHazard(RiskLevel.DANGER, "$elevTag ترکیب پرخطر باد و وایت‌اوت: برهم خوردن تعادل همزمان با از دست رفتن دید افقی (خطر سقوط تصاعدی از تیغه‌ها)!")
            addRecommendation(1, RiskLevel.DANGER, "پروتکل هم‌افزایی باد و وایت‌اوت: پرهیز مطلق از ادامه مسیر روی تیغه‌ها؛ توقف در پناهگاه یا بازگشت با تکیه بر GPS و طناب حمایت.")
        }

        if (isColdWindPrecipRed) {
            addHazard(RiskLevel.DANGER, "$elevTag ترکیب کشنده سوزباد، رطوبت و سرما: خطر شدید هیپوترمی و یخ‌زدگی تجهیزات!")
        } else if (isColdWindPrecipYellow) {
            addHazard(RiskLevel.CAUTION, "$elevTag ترکیب مخاطره‌آمیز باد و رطوبت: لزوم استفاده از پوشش کامل ضدآب و ضدباد.")
        }

        if (uvLevel == RiskLevel.DANGER) {
            addHazard(RiskLevel.DANGER, "$elevTag تابش شدید فرابنفش فیلترنشده: افزایش ریسک برف‌کوری و سوختگی پوست.")
            addRecommendation(3, RiskLevel.DANGER, "پروتکل محافظت فرابنفش (UVI بسیار زیاد): استفاده اجباری از عینک کوهنوردی Cat 3/4، کرم ضدآفتاب SPF 50+ و پوشش کامل پوست جهت جلوگیری از برف‌کوری و سوختگی ارتفاع.")
        } else if (uvLevel == RiskLevel.CAUTION) {
            addHazard(RiskLevel.CAUTION, "$elevTag تابش فرابنفش متوسط تا بالا: نیاز به محافظت پوست و چشم در ارتفاع.")
            addRecommendation(4, RiskLevel.CAUTION, "پروتکل محافظت فرابنفش: عینک کوهنوردی، کرم ضدآفتاب و پوشش پوست در ساعات اوج تابش.")
        }

        // بارش و کد وضعیت
        val weatherDesc = getWeatherCodeDescriptionPersian(weatherCode)
        if (weatherCode in dangerousCodes) {
            addHazard(RiskLevel.DANGER, "$elevTag بارش تهاجمی سنگین یا کولاک برف ($weatherDesc).")
            addRecommendation(1, RiskLevel.DANGER, "پروتکل کولاک و طوفان ($weatherDesc): تخلیه هرچه سریع‌تر خط‌الرأس به سمت اولین جان‌پناه یا کمپ‌های کم‌ارتفاع.")
        } else if (weatherCode == 77) {
            addHazard(RiskLevel.CAUTION, "$elevTag بارش دانه‌های ریز برف (Snow grains) - کاهش شدید دید افقی!")
            addRecommendation(3, RiskLevel.CAUTION, "بارش دانه‌های ریز برف - استفاده از عینک طوفان و کاهش سرعت حرکت الزامی است.")
        } else if (weatherCode in cautionaryCodes) {
            addHazard(RiskLevel.CAUTION, "$elevTag مه صعودی متراکم یا ریزش باران ($weatherDesc).")
        }

        // چک‌لیست بقای فنی
        addRecommendation(5, RiskLevel.SAFE, "چک‌لیست بقای فنی: همراه داشتن پتو نجات مایلار فلزی، کیسه بیواک اضطراری، هدلامپ پرنور با باتری رزرو مقاوم به سرما و سوت اعلام وضعیت اضطراری (SOS).")


        // مبانی ارزیابی ریسک و سنسورهای جوی
        val snowLineOffset = when {
            wetBulbVal <= -1.0 -> 350.0
            wetBulbVal <= 0.5 -> 250.0
            else -> 150.0
        }
        val snowLineElevation = (freezingLevelHeight - snowLineOffset).coerceAtLeast(0.0)
        val visText = formatVisibilityText(visibilityMeters)
        val baseElev = baseElevation ?: (altitude - 1500.0).coerceAtLeast(1000.0)
        val lapseTempDrop = 0.0065 * (altitude - baseElev)

        val appTempAbs = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(apparentTemp)))
        val appTempSign = if (apparentTemp < 0) "-" else ""
        val lapseDropAbs = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(lapseTempDrop)))
        val lapseDropSign = if (lapseTempDrop < 0) "-" else ""
        val pDropStr3h = pressureDrop3h?.let {
            val sign = if (it < 0) "-" else if (it > 0) "+" else ""
            sign + PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(it)))
        }
        val wbAbs = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(wetBulbVal)))
        val wbSign = if (wetBulbVal < 0) "-" else ""
        val hAbs = humidexVal?.let {
            PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(it)))
        }
        val hSign = if (humidexVal != null && humidexVal < 0) "-" else ""

        riskAssessmentBasics.add("باد تراز صعود: جریانات فشرده با سرعت ${PersianDateHelper.formatToPersianDigits(windSpeed80m.toInt())} ک.م/س (تندبادهای لحظه‌ای: ${PersianDateHelper.formatToPersianDigits(gustNow.toInt())} ک.م/س).")
        val apparentLabel = if (safeTempC <= 10.0) "حس حرارتی سوزباد (Wind Chill)" else "دمای محسوس (Apparent Temperature)"
        riskAssessmentBasics.add("$apparentLabel: حس دمایی بدن حدود \u200E$appTempSign$appTempAbs°C است.")
        riskAssessmentBasics.add("افت حرارتی ارتفاع (Lapse Rate): کاهش \u200E$lapseDropSign$lapseDropAbs°C دما در صعود از تراز پایه (${PersianDateHelper.formatToPersianDigits(baseElev.toInt())}م) به تراز صعود (${PersianDateHelper.formatToPersianDigits(altitude)}م).")
        val oxStatusLabel = when {
            altitude >= 4500 -> "ارتفاع بسیار بالا و خطر جدی HAPE/HACE"
            oxygenLevel == RiskLevel.DANGER -> "کاهش بحرانی اکسیژن موثر به دلیل فشار جوی پایین"
            altitude >= 3500 -> "ارتفاع بالا و ریسک شدید AMS"
            altitude >= 2500 -> "ارتفاع متوسط و ریسک AMS خفیف"
            oxygenLevel == RiskLevel.CAUTION -> "کاهش اکسیژن موثر و ریسک AMS خفیف"
            oxygenRatio == null -> "داده فشار جوی برای برآورد اکسیژن موثر نامشخص است"
            else -> "تراز اکسیژن نرمال و ایمن"
        }
        riskAssessmentBasics.add("اکسیژن موثر اتمسفر: غلظت نسبی اکسیژن حدود $oxValueStr جو مرجع تراز دریا است ($oxStatusLabel).")

        if (isNightCurrent) {
            riskAssessmentBasics.add("پرتو فرابنفش خورشید (UV Index): شب — بدون تابش خورشیدی مؤثر در تراز ${PersianDateHelper.formatToPersianDigits(altitude)}م.")
        } else if (rawUv == null) {
            riskAssessmentBasics.add("پرتو فرابنفش خورشید (UV Index): داده تابش فرابنفش در تراز ${PersianDateHelper.formatToPersianDigits(altitude)}م نامشخص است.")
        } else {
            riskAssessmentBasics.add("پرتو فرابنفش خورشید (UV Index): شاخص تابش ${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", rawUv))} UVI (تعدیل‌شده برای ارتفاع ${PersianDateHelper.formatToPersianDigits(altitude)}م و بازتاب برف).")
        }
        riskAssessmentBasics.add("شاخص خط انجماد (Freezing Level): مرز صفر درجه حرارت در ارتفاع ${PersianDateHelper.formatToPersianDigits(freezingLevelHeight.toInt())} متر از سطح دریا است.")
        riskAssessmentBasics.add("مرز ارتفاعی برف (Snow Line): تراز شروع بارش و انباشت برف حدود ${PersianDateHelper.formatToPersianDigits(snowLineElevation.toInt())} متر از سطح دریا است.")
        val capeBasicsText = maxCapeFuture?.let {
            "بیشینه پتانسیل همرفتی اتمسفر ${PersianDateHelper.formatToPersianDigits(it.toInt())} ژول بر کیلوگرم"
        } ?: "داده CAPE در دسترس نیست"
        riskAssessmentBasics.add("انرژی ناپایداری صاعقه (CAPE): $capeBasicsText.")
        val pressureSurfaceText = surfacePressure?.let {
            "فشار سطح ${PersianDateHelper.formatToPersianDigits(it.toInt())} هکتوپاسکال"
        } ?: "فشار سطح نامشخص"
        val pressureTrendText = pDropStr3h?.let {
            "با روند تغییرات ۳ ساعته \u200E$it هکتوپاسکال"
        } ?: "روند تغییرات ۳ ساعته نامشخص"
        val pressureAltitudeNote = when (pressureAltitudeLevel) {
            RiskLevel.DANGER -> " (افت شدید نسبت به فشار استاندارد تراز)"
            RiskLevel.CAUTION -> " (پایین‌تر از فشار استاندارد تراز)"
            else -> ""
        }
        riskAssessmentBasics.add("سنسور فشار بارومتریک: $pressureSurfaceText $pressureTrendText$pressureAltitudeNote.")
        val cloudText = cloudTotalRaw?.let {
            "${PersianDateHelper.formatToPersianDigits(it.toInt())}٪"
        } ?: "نامشخص"
        riskAssessmentBasics.add("عمق دید افقی (Visibility): $visText (پوشش ابر اتمسفر $cloudText).")

        val spreadVal = safeDewPointC?.let { safeTempC - it }
        if (spreadVal != null) {
            val spreadText = PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", spreadVal))
            val spreadNote = if (spreadVal < 2.0) " (اشباع کامل و خطر مه غلیظ)" else if (spreadVal < 4.0) " (احتمال تشکیل مه)" else ""
            riskAssessmentBasics.add("شاخص اشباع مه (Spread): اختلاف دمایی محیط و نقطه شبنم $spreadText°C است$spreadNote.")
        } else {
            riskAssessmentBasics.add("شاخص اشباع مه (Spread): داده رطوبت و نقطه شبنم برای محاسبه در دسترس نیست.")
        }

        riskAssessmentBasics.add("دمای مرطوب (Wet Bulb): حدود \u200E$wbSign$wbAbs°C (مرز انجماد تبخیری و سنجش ظرفیت خنک‌سازی).")
        if (safeTempC >= 15.0) {
            if (humidexVal != null && hAbs != null) {
                riskAssessmentBasics.add("شاخص گرما (Humidex): حدود \u200E$hSign$hAbs°C (استرس حرارتی گرمایی).")
            } else {
                riskAssessmentBasics.add("شاخص گرما (Humidex): داده رطوبت و نقطه شبنم برای محاسبه در دسترس نیست.")
            }
        }

        if (frostbiteMinutesVal != null) {
            val fbMStr = PersianDateHelper.formatToPersianDigits(frostbiteMinutesVal)
            riskAssessmentBasics.add("زمان تا یخ‌زدگی بافت پوست: حدود $fbMStr دقیقه در معرض سوزباد مستقیم!")
            // فقط وقتی هشدار شدید قبلی () صادر نشده؛ وگرنه ردیف تکراری در UI میسازد
            if (frostbiteRisk <= 60 && apparentTemp >= -15.0) {
                addHazard(RiskLevel.CAUTION, "$elevTag هشدار سرمازدگی آنی: زمان تخریب بافت پوست تحت باد سرد حدود $fbMStr دقیقه است!")
            }
        } else {
            riskAssessmentBasics.add("زمان تا یخ‌زدگی پوست: ریسک ناچیز سرمازدگی سریع تحت شرایط جوی جاری.")
        }

        when (finalEsc.action) {
            "DESCEND_IMMEDIATELY", "HOLD_POSITION" -> {
                addHazard(RiskLevel.DANGER, "$elevTag پروتکل فرار اضطراری: ${finalEsc.reason}")
            }
            "CAUTION" -> {
                riskAssessmentBasics.add("استراتژی فرار (Storm Escape): صعود مشروط با رعایت کامل الزامات ایمنی.")
            }
            "CONTINUE" -> {
                riskAssessmentBasics.add("استراتژی فرار (Storm Escape): شرایط ۳ ساعت آینده برای صعود کاملاً مساعد و پایدار است.")
            }
            else -> {
                riskAssessmentBasics.add("استراتژی فرار (Storm Escape): وضعیت فرار تاکتیکی نامشخص است و داده کافی برای ارزیابی مسیر فرار در دسترس نیست.")
            }
        }

        // استخراج و اولویت‌بندی آبشاری اقدامات نجات‌بخش (Prioritized Life-Saving Action Cascade)
        // سطوح شدت هم‌طول لیست نهایی حفظ می‌شوند (جای distinct روی متن خام).
        val climbingRecommendationItems = recommendationItems
            .sortedBy { it.priority }
            .distinctBy { it.text }
        val climbingRecommendations = climbingRecommendationItems.map { it.text }
        val climbingRecommendationLevels = climbingRecommendationItems.map { it.level }

        if (environmentalHazards.isEmpty()) {
            addHazard(RiskLevel.SAFE, "$elevTag عدم شناسایی ریسک‌های محیطی حاد و بحران‌های جوی در تراز صعود (پایداری نسبی جوی)")
        }

        val alertReasons = if (environmentalHazards.isNotEmpty()) {
            environmentalHazards
        } else {
            listOf("شرایط پایدار جوی در تراز انتخابی بدون هشدار فعال")
        }

        // ======== تعیین عنوان، توضیحات و رنگ ========
        val title = when (finalStatus) {
            SafetyStatus.RED -> "شرایط صعود غیرایمن (بحرانی)"
            SafetyStatus.YELLOW -> "صعود نیازمند تدابیر ایمنی ویژه"
            SafetyStatus.GREEN -> "شرایط صعود مساعد و ایمن"
        }

        val description = when (finalStatus) {
            SafetyStatus.RED -> "شرایط اقلیمی تراز انتخابی به شدت ناپایدار و فراتر از آستانه تحمل بدن انسان تشخیص داده شده است. حضور در این تراز با ریسک‌های غیرقابل مدیریت همراه بوده و فاقد ضریب ایمنی کافی است. از حرکت به سمت قله قاطعانه اجتناب کنید."
            SafetyStatus.YELLOW -> "شرایط جوی تراز انتخابی نیازمند احتیاط و تجهیزات ایمنی است. انجام صعود فقط با پوشش مناسب، تجهیزات مسیریابی فعال و پایش مستمر شرایط مجاز است؛ در غیر این صورت بازگشت توصیه می‌شود."
            SafetyStatus.GREEN -> "شاخص‌های جوی پایش‌شده در تراز انتخابی در محدوده ایمن قرار دارند و هشدار فعالی شناسایی نشده است. پایش مستمر شرایط و رعایت زمان بازگشت همچنان الزامی است."
        }

        val riskCategory = when {
            finalStatus == SafetyStatus.RED && finalRiskScore >= 80 -> "خطر مرگبار / صعود فوق‌بحرانی"
            finalStatus == SafetyStatus.RED -> "ریسک بسیار بالا / ممنوعیت شدید"
            finalStatus == SafetyStatus.YELLOW -> "ریسک کم به متوسط / نیازمند مراقبت"
            else -> "حداقل ریسک / محیط بسیار مساعد صعود"
        }

        // ======== ساخت گزارش نهایی ========
        val minutelyRisk = analyzeMinutely15Risk(
            minutely15 = effectiveMinutely15,
            altitude = altitude,
            currentTime = current.time,
            hourly = hourly,
            hourlyIndex = hourlyIndex,
            overallStatus = finalStatus,
            maxIndividualRisk = maxIndividualRisk,
            latitude = latitude,
            longitude = longitude,
            peakElevation = summitElevation,
            units = units
        )

        val envConfidence = resolveEnvironmentalConfidence(effectiveMinutely15, latitude, longitude)

        return SafetyReport(
            status = finalStatus,
            title = title,
            description = description,
            riskScore = finalRiskScore,
            riskCategory = riskCategory,
            environmentalHazards = environmentalHazards.toList(),
            environmentalHazardLevels = environmentalHazardLevels.toList(),
            riskAssessmentBasics = riskAssessmentBasics,
            climbingRecommendations = climbingRecommendations,
            climbingRecommendationLevels = climbingRecommendationLevels,
            alertReasons = alertReasons,
            // فیلدهای جدید
            lightningRisk = lightningRisk,
            avalancheRisk = avalancheRisk,
            whiteoutRisk = whiteoutRisk,
            windRisk = windRisk,
            frostbiteRisk = frostbiteRisk,
            uvRisk = uvRisk,
            windSpeedKmH = windSpeed80m,
            uvIndexValue = rawUv,
            isNight = isNightCurrent,
            visibilityMeters = resolvedVisibility ?: -1.0,
            windChillC = windChillVal,
            capeJKg = currentHourCape,
            minutelyLightningTrend = minutelyRisk.lightningTrend,
            minutelyPrecipitationIntensity = minutelyRisk.precipitationIntensity,
            immediateRiskLevel = minutelyRisk.immediateRiskLevel,
            minutelySourceWarning = minutelyRisk.sourceWarning,
            minutelyConfidencePercent = minutelyRisk.confidencePercent,
            minutelyConfidenceLabel = minutelyRisk.confidenceLabel,
            minutelyInstantaneousPeakWind = minutelyRisk.instantaneousPeakWind,
            minutelyInterpolationMethod = minutelyRisk.interpolationMethod,
            wetBulb = wetBulbVal,
            humidex = humidexVal,
            frostbiteTimeMinutes = frostbiteMinutesVal,
            escapeAction = finalEsc.action,
            escapeTargetElevation = finalEsc.targetElevation,
            escapeReason = finalEsc.reason,
            escapeTimeToImpactMinutes = finalEsc.timeToImpactMinutes,
            escapeRequiredDescentRateMh = finalEsc.requiredDescentRateMh,
            escapeWindDirectionText = finalEsc.windDirectionText,
            escapeShelterDirectionText = finalEsc.shelterDirectionText,
            escapePrimaryScenario = finalEsc.primaryScenario,
            escapeScenarioTitle = finalEsc.scenarioTitle,
            escapeTacticalSteps = finalEsc.tacticalSteps,
            environmentalConfidencePercent = envConfidence.percent,
            environmentalConfidenceLabel = envConfidence.label
        )
    }

    /**
     * Monotone Hermite Cubic Spline Interpolation for continuous physical variables (temperature, pressure)
     * and Non-linear Power-law Interpolation for convective variables (CAPE, precipitation).
     */
    fun slopePreservingInterpolate(
        y0: Double, y1: Double, y2: Double,
        alpha: Double,
        isConvective: Boolean = false
    ): Double {
        val t = alpha.coerceIn(0.0, 1.0)
        if (!isConvective) {
            val h00 = 2 * t * t * t - 3 * t * t + 1
            val h10 = t * t * t - 2 * t * t + t
            val h01 = -2 * t * t * t + 3 * t * t
            val h11 = t * t * t - t * t
            val m1 = (y2 - y0) / 2.0
            val m2 = y2 - y1
            return y1 * h00 + m1 * h10 + y2 * h01 + m2 * h11
        } else {
            if (y2 > y1) {
                val convectiveFactor = t.pow(0.65)
                return y1 + (y2 - y1) * convectiveFactor
            } else {
                val decayFactor = t.pow(1.35)
                return y1 + (y2 - y1) * decayFactor
            }
        }
    }

    /**
     * Hermite S-Curve Smoothstep Blending Function for seamless transition across 15-min and hourly boundary.
     * Eliminates step-discontinuities at minute 60.
     */
    fun smoothBoundaryBlend(v15Min: Double, vHourly: Double, transitionFactor: Double): Double {
        val tau = transitionFactor.coerceIn(0.0, 1.0)
        val smoothStep = 3 * tau * tau - 2 * tau * tau * tau
        return v15Min * (1.0 - smoothStep) + vHourly * smoothStep
    }

    fun analyzeMinutely15Risk(
        minutely15: Minutely15Data?,
        altitude: Int,
        currentTime: String,
        hourly: HourlyData? = null,
        hourlyIndex: Int = -1,
        overallStatus: SafetyStatus = SafetyStatus.GREEN,
        maxIndividualRisk: Int = 0,
        latitude: Double? = null,
        longitude: Double? = null,
        peakElevation: Double? = null,
        units: WeatherUnits? = null
    ): SafetyReportMinutelyRisk {
        val precipUnit = units?.precipitation ?: "mm"
        val windUnit = units?.windSpeed10m ?: "km/h"
        val wind80Unit = units?.windSpeed80m ?: units?.windSpeed10m ?: "km/h"
        val gustUnit = units?.windGusts10m ?: units?.windSpeed10m ?: "km/h"
        val times = minutely15?.time
        if (!times.isNullOrEmpty()) {
            val activeIdx = findActiveMinutelyIndex(minutely15, currentTime)
                .coerceIn(0, (times.size - 1).coerceAtLeast(0))
            
            // 1. Slope-Preserving Convective Interpolation for Precipitation & Probability
            val precNow = normalizePrecipitationOrNull(
                minutely15.precipitation?.getOrNull(activeIdx),
                precipUnit
            )
            val rawNextPrecip = minutely15.precipitation?.getOrNull(activeIdx + 1)
            val precNext = normalizePrecipitationOrNull(rawNextPrecip, precipUnit) ?: precNow
            val interpPrec = if (precNow != null && precNext != null) {
                slopePreservingInterpolate(precNow, precNow, precNext, 0.5, isConvective = true)
            } else null
            val maxPrec = listOfNotNull(precNow, precNext, interpPrec).maxOrNull()
            val peakPrecipHourlyRate = maxPrec?.times(4.0)

            val rawProb = if (!hourly?.time.isNullOrEmpty()) {
                val hourlySize = hourly!!.time.size
                val mappedHour = if (hourlyIndex in 0 until hourlySize) hourlyIndex else activeIdx / 4
                hourly.precipitationProbability?.getOrNull(mappedHour.coerceIn(0, hourlySize - 1))
            } else {
                null
            }
            val probNow = sanitizeProbabilityPercentOrNull(rawProb)
            val probStr = if (probNow != null && probNow > 0) " (احتمال ${PersianDateHelper.formatToPersianDigits(probNow)}٪)" else ""

            val precipIntensity = when {
                peakPrecipHourlyRate != null && peakPrecipHourlyRate >= 5.0 -> "شدید (رگبار لحظه‌ای)$probStr"
                peakPrecipHourlyRate != null && peakPrecipHourlyRate >= 1.0 -> "متوسط$probStr"
                maxPrec != null && maxPrec > 0.0 -> "ضعیف$probStr"
                probNow != null && probNow >= 30 -> "بدون بارش فعال$probStr"
                peakPrecipHourlyRate == null -> "نامشخص$probStr"
                else -> "بدون بارش"
            }

            // 2. CAPE Convective Gradient & Slope Preservation
            val rawCapeNow = minutely15.cape?.getOrNull(activeIdx)
            val rawCapeNext = minutely15.cape?.getOrNull(activeIdx + 1)
            val capeNow = sanitizeCapeOrNull(rawCapeNow)
            val capeNext = sanitizeCapeOrNull(rawCapeNext) ?: capeNow
            val capeDiff = if (capeNow != null && capeNext != null) capeNext - capeNow else null
            val capeTrend = when {
                capeDiff == null -> "نامشخص"
                capeDiff > 100.0 -> "افزایش ناگهانی و شدید (شیب تند)"
                capeDiff > 20.0 -> "روند افزایشی"
                capeDiff < -20.0 -> "روند کاهشی"
                else -> "پایدار"
            }

            // 3. Lightning Potential Trend & Convective Fallback for non-radar regions
            val lpList = minutely15.lightningPotential
            val hasExplicitLp = lpList != null && lpList.any { it != null }
            val rawCodeNow = minutely15.weatherCode?.getOrNull(activeIdx)
            val rawCodeNext = minutely15.weatherCode?.getOrNull(activeIdx + 1)
            val wCodeNow: Int? = rawCodeNow
                ?.let { WeatherCodeHelper.normalizeWeatherCode(it) }
                ?.takeIf { it != WeatherCodeHelper.UNKNOWN_CODE }
            val wCodeNext: Int? = rawCodeNext
                ?.let { WeatherCodeHelper.normalizeWeatherCode(it) }
                ?.takeIf { it != WeatherCodeHelper.UNKNOWN_CODE }
                ?: wCodeNow

            fun synthesizeLightningPotential(
                cape: Double?,
                code: Int?,
                precip: Double?
            ): Double? = when {
                code in listOf(95, 96, 99) -> 0.75
                cape == null -> null
                cape > 1000.0 -> 0.60
                cape > 500.0 -> 0.35
                cape > 200.0 -> when {
                    precip == null -> null
                    precip > 0.0 -> 0.15
                    else -> 0.0
                }
                cape > 80.0 -> when {
                    precip == null -> null
                    precip > 0.0 -> 0.05
                    else -> 0.0
                }
                else -> 0.0
            }

            val lpNow = if (hasExplicitLp) {
                lpList?.getOrNull(activeIdx)?.takeIf { it.isFinite() && it >= 0.0 }
            } else {
                synthesizeLightningPotential(capeNow, wCodeNow, precNow)
            }

            val lpNext = if (hasExplicitLp) {
                lpList?.getOrNull(activeIdx + 1)?.takeIf { it.isFinite() && it >= 0.0 } ?: lpNow
            } else {
                synthesizeLightningPotential(capeNext, wCodeNext, precNext)
            }

            val lightningTrend = when {
                hasExplicitLp && lpNow != null && lpNext != null -> {
                    // داده صریح J/kg است؛ آستانه‌های روند بر حسب J/kg (۱۰/۱۰). شاخه سنتزشده مقیاس ۰..۱ دارد (۰.۱).
                    val lpDiff = lpNext - lpNow
                    when {
                        lpDiff > 10.0 -> "روند افزایشی صاعقه"
                        lpDiff < -10.0 -> "روند کاهشی صاعقه"
                        else -> "پایدار"
                    }
                }
                hasExplicitLp -> "نامشخص"
                wCodeNow in listOf(95, 96, 99) -> "هشدار فعال رعدوبرق"
                capeDiff != null && capeDiff > 100.0 -> "پتانسیل افزایشی همرفت و صاعقه"
                capeDiff != null && capeDiff < -100.0 -> "کاهش ناپایداری همرفتی"
                else -> "پایدار"
            }

            // 4. Instantaneous Peak Wind Gusts (Dynamic gust multiplier based on CAPE convective turbulence)
            val gustFactor = calculateDynamicGustFactor(capeNow)
            val windNowRaw = normalizeWindSpeedOrNull(
                minutely15.windSpeed10m?.getOrNull(activeIdx),
                windUnit
            )
            val rawNextWind = minutely15.windSpeed10m?.getOrNull(activeIdx + 1)
            val windNextRaw = if (rawNextWind != null) {
                normalizeWindSpeedOrNull(rawNextWind, windUnit)
            } else windNowRaw
            val rawNowGust = minutely15.windGusts10m?.getOrNull(activeIdx)
            val gustNowRaw = if (rawNowGust != null) {
                normalizeWindSpeedOrNull(rawNowGust, gustUnit)
            } else {
                windNowRaw?.let { (it * gustFactor).takeIf { g -> g.isFinite() && g >= 0.0 && g <= 350.0 } }
            }
            val rawNextGust = minutely15.windGusts10m?.getOrNull(activeIdx + 1)
            val gustNextRaw = if (rawNextGust != null) {
                normalizeWindSpeedOrNull(rawNextGust, gustUnit)
            } else {
                windNextRaw?.let { (it * gustFactor).takeIf { g -> g.isFinite() && g >= 0.0 && g <= 350.0 } }
            }
            // تصحیح باد پیوسته و تندباد به تراز انتخابی کاربر با همان قانون لایه نسبی
            val hasAltitudeTransfer = peakElevation != null && peakElevation > 0.0 && peakElevation != altitude.toDouble()
            fun transferWind(value: Double?): Double? = value?.let {
                if (hasAltitudeTransfer) {
                    adjustWindForAltitudeLayer(it, peakElevation!!, altitude.toDouble(), 10.0)
                } else it
            }?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }
            val windNow = transferWind(windNowRaw)
            val windNext = transferWind(windNextRaw)
            val gustNow = transferWind(gustNowRaw)
            val gustNext = transferWind(gustNextRaw)
            val peakWindGust = listOfNotNull(gustNow, gustNext).maxOrNull()
            val peakSustainedWind = listOfNotNull(windNow, windNext).maxOrNull()
            // Policy sustained-wind thresholds are defined for 80 m wind; minutely
            // data only provides 10 m wind, so apply the shared vertical profile.
            val peakSustainedWind80 = peakSustainedWind
                ?.let { adjustWindWithAltitude(it, 10.0, 80.0) }
                ?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }

            val instantaneousWindLabel = when {
                peakWindGust == null -> "نامشخص"
                peakWindGust >= 35.0 ->
                    "${PersianDateHelper.formatToPersianDigits(peakWindGust.toInt())} ک‌م/س (تندباد)"
                peakWindGust >= 20.0 ->
                    "${PersianDateHelper.formatToPersianDigits(peakWindGust.toInt())} ک‌م/س"
                else ->
                    "${PersianDateHelper.formatToPersianDigits(peakWindGust.toInt())} ک‌م/س (ملایم)"
            }

            // 5. Peak-Sensitive Instantaneous Risk Level Evaluation (central RiskPolicy)
            // lightning_potential in Open-Meteo is J/kg; synthetic LP uses 0..1 only when missing.
            val maxCapeFuture = minutely15.cape?.drop(activeIdx)?.take(4)
                ?.mapNotNull { sanitizeCapeOrNull(it) }?.maxOrNull()
                ?: capeNow
            val maxWcFuture = minutely15.weatherCode?.drop(activeIdx)?.take(4)
                ?.map { WeatherCodeHelper.normalizeWeatherCode(it) }
                ?.filter { it != WeatherCodeHelper.UNKNOWN_CODE }
                ?.maxOrNull()
                ?: wCodeNow
            val lpMaxJkg: Double? = if (hasExplicitLp) {
                minutely15.lightningPotential?.drop(activeIdx)?.take(4)
                    ?.mapNotNull { it?.takeIf { v -> v.isFinite() && v >= 0.0 } }
                    ?.maxOrNull() ?: lpNow
            } else null

            val minutelyPrecipLevel = when {
                peakPrecipHourlyRate == null -> null
                probNow != null -> RiskPolicy.precipitationOrNull(
                    probabilityPct = probNow,
                    amountMm = peakPrecipHourlyRate,
                    period = RiskPolicy.Period.HOURLY
                )
                else -> RiskPolicy.precipitation(
                    probabilityPct = null,
                    amountMm = peakPrecipHourlyRate,
                    period = RiskPolicy.Period.HOURLY
                )
            }
            val minutelyGustLevel = RiskPolicy.windGustOrNull(peakWindGust, altitude)
            val minutelyWindLevel = RiskPolicy.windSpeedOrNull(peakSustainedWind80, altitude)
            val minutelyCapeLevel = RiskPolicy.capeOrNull(maxCapeFuture)
            val minutelyThunderLevel = RiskPolicy.thunderOrNull(maxWcFuture)
            val minutelyLightningLevel = if (hasExplicitLp) {
                RiskPolicy.lightningPotentialOrNull(lpMaxJkg)
            } else null
            val rawLevel = RiskAggregation.worstOf(
                minutelyPrecipLevel,
                minutelyGustLevel,
                minutelyWindLevel,
                minutelyCapeLevel,
                minutelyThunderLevel,
                minutelyLightningLevel
            )
            val hasUnknownCritical = precNow == null ||
                (rawNextPrecip != null && normalizePrecipitationOrNull(rawNextPrecip, precipUnit) == null) ||
                capeNow == null ||
                (rawCapeNext != null && sanitizeCapeOrNull(rawCapeNext) == null) ||
                windNowRaw == null ||
                (rawNextWind != null && windNextRaw == null) ||
                wCodeNow == null ||
                (rawCodeNext != null && wCodeNext == null) ||
                (rawNowGust != null && gustNowRaw == null) ||
                (rawNextGust != null && gustNextRaw == null) ||
                (rawProb != null && probNow == null) ||
                peakWindGust == null ||
                peakSustainedWind80 == null

            val riskLevel = when {
                overallStatus == SafetyStatus.RED || maxIndividualRisk >= 80 || rawLevel == RiskLevel.DANGER -> "بسیار بالا"
                overallStatus == SafetyStatus.YELLOW && maxIndividualRisk >= 50 -> "بالا"
                rawLevel == RiskLevel.CAUTION || overallStatus == SafetyStatus.YELLOW -> "متوسط"
                rawLevel == RiskLevel.SAFE && !hasUnknownCritical -> "عادی"
                else -> "نامشخص"
            }

            // 6. Confidence Index — فقط بر اساس «منبع داده» با سیاست یکسان در کل برنامه.
            val isNativeHighRes = isMinutely15NativeHighResolution(latitude, longitude)
            val confidence = resolveMinutelyConfidence(latitude, longitude, hasMinutelyData = true)
            val confidencePct = confidence.percent
            val confLabel = confidence.label
            val interpMethodStr = if (isNativeHighRes) {
                "رادار مستقیم + Spline حفظ شیب"
            } else {
                "درون‌یابی Monotone Spline از داده‌های ساعتی"
            }

            val probWarningStr = if (probNow != null && probNow >= 50) " (احتمال بارش نزدیک: ${PersianDateHelper.formatToPersianDigits(probNow)}٪)" else ""
            val altitudeWarning = if (altitude >= 3000 && ((rawLevel != null && rawLevel != RiskLevel.SAFE) || (maxPrec ?: 0.0) > 0.0 || (probNow ?: 0) >= 40)) {
                "هشدار تراز ارتفاعی (${PersianDateHelper.formatToPersianDigits(altitude)} متر)$probWarningStr: به دلیل صعود بالاتر از مرز درختان و افزایش پتانسیل تندبادهای لحظه‌ای و صاعقه، آستانه خطر سیستم مانیتورینگ بر اساس احتمال بارش ۱۵ دقیقه‌ای و پیک‌های لحظه‌ای محاسبه شد."
            } else {
                null
            }

            val interpolationWarning = if (!isNativeHighRes) {
                "توجه: داده‌های ۱۵ دقیقه‌ای برای این منطقه به دلیل عدم پوشش مستقیم رادار محلی، به صورت درون‌یابی‌شده (Interpolated) از مدل‌های جهانی Open-Meteo تولید شده‌اند."
            } else null

            val warning = when {
                altitudeWarning != null && interpolationWarning != null -> "$altitudeWarning\n$interpolationWarning"
                altitudeWarning != null -> altitudeWarning
                else -> interpolationWarning
            }
            
            val lightningTrendDisplay = if (lightningTrend == "پایدار") {
                capeTrend
            } else {
                "$lightningTrend ($capeTrend CAPE)"
            }

            return SafetyReportMinutelyRisk(
                lightningTrend = PersianDateHelper.formatToPersianDigits(lightningTrendDisplay),
                precipitationIntensity = precipIntensity,
                immediateRiskLevel = riskLevel,
                sourceWarning = warning,
                confidencePercent = confidencePct,
                confidenceLabel = confLabel,
                instantaneousPeakWind = instantaneousWindLabel,
                interpolationMethod = interpMethodStr
            )
        } else {
            // Fallback to Slope-Preserving Hourly Interpolation
            val hasUsableHourly = hourly != null && hourlyIndex in 0 until hourly.time.size
            if (hourly != null && hasUsableHourly) {
                val tempUnit = units?.temperature2m ?: "°C"
                val nextIdx = (hourlyIndex + 1).takeIf { it < hourly.time.size }
                val precNow = normalizePrecipitationOrNull(
                    hourly.precipitation?.getOrNull(hourlyIndex),
                    precipUnit
                )
                val precNext = if (nextIdx != null) {
                    normalizePrecipitationOrNull(hourly.precipitation?.getOrNull(nextIdx), precipUnit)
                } else null
                val maxPrecipHourlyRate = listOfNotNull(precNow, precNext).maxOrNull()
                val hasNextPrecipObservation = nextIdx == null || precNext != null

                val precipIntensity = when {
                    maxPrecipHourlyRate == null -> "نامشخص"
                    maxPrecipHourlyRate >= 5.0 -> "شدید (برون‌یابی ساعتی)"
                    maxPrecipHourlyRate >= 1.0 -> "متوسط"
                    maxPrecipHourlyRate > 0.0 -> "ضعیف"
                    else -> "بدون بارش"
                }

                val capeNow = sanitizeCapeOrNull(hourly.cape?.getOrNull(hourlyIndex))
                val capeNext = if (nextIdx != null) {
                    sanitizeCapeOrNull(hourly.cape?.getOrNull(nextIdx))
                } else capeNow
                val capePrev = sanitizeCapeOrNull(
                    hourly.cape?.getOrNull((hourlyIndex - 1).coerceAtLeast(0))
                )
                val interpCape15 = if (capePrev != null && capeNow != null && capeNext != null) {
                    slopePreservingInterpolate(capePrev, capeNow, capeNext, 0.25, isConvective = true)
                } else null
                val peakCape = listOfNotNull(capeNow, capeNext, interpCape15).maxOrNull()
                val capeDiff = if (capeNow != null && capeNext != null) capeNext - capeNow else null

                val capeTrend = when {
                    capeDiff == null -> "نامشخص"
                    capeDiff > 100.0 -> "افزایش ناگهانی (شیب تند)"
                    capeDiff > 20.0 -> "روند افزایشی ساعتی"
                    capeDiff < -20.0 -> "روند کاهشی ساعتی"
                    else -> "پایدار ساعتی"
                }

                val sourceElevationM = peakElevation?.takeIf { it.isFinite() && it > 0.0 } ?: altitude.toDouble()
                fun hourlyTargetTemp(idx: Int): Double? =
                    normalizeTemperatureOrNull(hourly.temperature2m?.getOrNull(idx), tempUnit)
                        ?.plus((sourceElevationM - altitude.toDouble()) * 0.0065)
                fun hourlyTargetWind10(idx: Int): Double? {
                    val w10 = normalizeWindSpeedOrNull(hourly.windSpeed10m?.getOrNull(idx), windUnit)
                    if (w10 != null) return adjustWindForAltitudeLayer(w10, sourceElevationM, altitude.toDouble(), 10.0)
                    val w80 = normalizeWindSpeedOrNull(hourly.windSpeed80m?.getOrNull(idx), wind80Unit)
                        ?: return null
                    val adjW80 = adjustWindForAltitudeLayer(w80, sourceElevationM, altitude.toDouble(), 80.0)
                    return adjustWindWithAltitude(adjW80, 80.0, 10.0)
                }
                fun hourlyTargetWind(idx: Int): Double? {
                    val w80 = normalizeWindSpeedOrNull(hourly.windSpeed80m?.getOrNull(idx), wind80Unit)
                    if (w80 != null) return adjustWindForAltitudeLayer(w80, sourceElevationM, altitude.toDouble(), 80.0)
                    val w10 = normalizeWindSpeedOrNull(hourly.windSpeed10m?.getOrNull(idx), windUnit)
                        ?: return null
                    val adjW10 = adjustWindForAltitudeLayer(w10, sourceElevationM, altitude.toDouble(), 10.0)
                    return adjustWindWithAltitude(adjW10, 10.0, 80.0)
                }
                fun hourlyTargetGust(idx: Int): Double? {
                    val rawGust = hourly.windGusts10m?.getOrNull(idx)
                    if (rawGust != null) {
                        val gust = normalizeWindSpeedOrNull(rawGust, gustUnit) ?: return null
                        return adjustWindForAltitudeLayer(gust, sourceElevationM, altitude.toDouble(), 10.0)
                    }
                    val cape = sanitizeCapeOrNull(hourly.cape?.getOrNull(idx))
                    val wind10 = hourlyTargetWind10(idx) ?: return null
                    return wind10 * calculateDynamicGustFactor(cape)
                }
                val peakWind = listOfNotNull(
                    hourlyTargetWind(hourlyIndex),
                    nextIdx?.let { hourlyTargetWind(it) }
                ).maxOrNull()
                val peakWindGust = listOfNotNull(
                    hourlyTargetGust(hourlyIndex),
                    nextIdx?.let { hourlyTargetGust(it) }
                ).maxOrNull()
                val hasNextCapeObservation = nextIdx == null || capeNext != null

                val instantaneousWindLabel = when {
                    peakWindGust == null -> "نامشخص"
                    RiskPolicy.windGustOrNull(peakWindGust, altitude).let {
                        it != null && it != RiskLevel.SAFE
                    } -> "تندباد ساعتی: ${PersianDateHelper.formatToPersianDigits(peakWindGust.toInt())} ک‌م/س"
                    else -> "پایدار (${PersianDateHelper.formatToPersianDigits(peakWindGust.toInt())} ک‌م/س)"
                }

                val maxProb = listOfNotNull(
                    hourly.precipitationProbability?.getOrNull(hourlyIndex),
                    nextIdx?.let { hourly.precipitationProbability?.getOrNull(it) }
                ).mapNotNull { sanitizeProbabilityPercentOrNull(it) }.maxOrNull()
                fun phaseCodeAt(idx: Int): Int? {
                    val rawCode = hourly.weatherCode?.getOrNull(idx)
                        ?.let { WeatherCodeHelper.normalizeWeatherCode(it) }
                        ?.takeIf { it != WeatherCodeHelper.UNKNOWN_CODE }
                        ?: return null
                    val temp = hourlyTargetTemp(idx) ?: return rawCode
                    return adjustWeatherCodeForPhase(
                        weatherCode = rawCode,
                        tempC = temp,
                        humidityPct = hourly.relativeHumidity2m?.getOrNull(idx)
                    )
                }
                val phaseNow = phaseCodeAt(hourlyIndex)
                val phaseNext = nextIdx?.let { phaseCodeAt(it) } ?: phaseNow
                val maxPhaseCode = listOfNotNull(phaseNow, phaseNext).maxOrNull()

                val precipLevel = RiskPolicy.precipitationOrNull(
                    probabilityPct = maxProb,
                    amountMm = maxPrecipHourlyRate,
                    period = RiskPolicy.Period.HOURLY
                )
                val windLevel = RiskPolicy.windOrNull(peakWind, peakWindGust, altitude)
                val capeLevel = RiskPolicy.capeOrNull(peakCape)
                val thunderLevel = RiskPolicy.thunderOrNull(maxPhaseCode)
                val rawLevel = RiskAggregation.worstOf(
                    precipLevel,
                    windLevel,
                    capeLevel,
                    thunderLevel
                )
                val criticalComplete = precNow != null &&
                    hasNextPrecipObservation &&
                    precipLevel != null &&
                    peakWind != null &&
                    peakWindGust != null &&
                    windLevel != null &&
                    capeNow != null &&
                    hasNextCapeObservation &&
                    capeLevel != null &&
                    maxPhaseCode != null &&
                    thunderLevel != null

                val riskLevel = when {
                    overallStatus == SafetyStatus.RED || maxIndividualRisk >= 80 || rawLevel == RiskLevel.DANGER -> "بسیار بالا"
                    overallStatus == SafetyStatus.YELLOW && maxIndividualRisk >= 50 -> "بالا"
                    rawLevel == RiskLevel.CAUTION || overallStatus == SafetyStatus.YELLOW -> "متوسط"
                    rawLevel == RiskLevel.SAFE && criticalComplete -> "عادی"
                    else -> "نامشخص"
                }
                
                val confidence = resolveHourlyFallbackConfidence()
                val confidencePct = confidence.percent
                val confLabel = confidence.label
                val interpMethodStr = "برون‌یابی هرمیت پیشرفته (Monotone Spline)"

                val warning = if (altitude >= 3000) {
                    "هشدار ارتفاع (${PersianDateHelper.formatToPersianDigits(altitude)} متر): داده‌های مستقیم ۱۵ دقیقه‌ای در دسترس نیست؛ برون‌یابی هرمیت حفظ‌کننده شیب با حساسیت پیک لحظه‌ای فعال شد."
                } else {
                    "داده‌های مستمر ۱۵ دقیقه‌ای در دسترس نیست؛ از برون‌یابی هرمیت حفظ‌کننده شیب استفاده شد."
                }
                
                return SafetyReportMinutelyRisk(
                    lightningTrend = PersianDateHelper.formatToPersianDigits(capeTrend),
                    precipitationIntensity = precipIntensity,
                    immediateRiskLevel = riskLevel,
                    sourceWarning = warning,
                    confidencePercent = confidencePct,
                    confidenceLabel = confLabel,
                    instantaneousPeakWind = instantaneousWindLabel,
                    interpolationMethod = interpMethodStr
                )
            } else {
                val noDataConfidence = resolveMinutelyConfidence(latitude, longitude, hasMinutelyData = false)
                return SafetyReportMinutelyRisk(
                    lightningTrend = "نامشخص",
                    precipitationIntensity = "نامشخص",
                    immediateRiskLevel = when (overallStatus) {
                        SafetyStatus.RED -> "بسیار بالا"
                        SafetyStatus.YELLOW -> "متوسط"
                        SafetyStatus.GREEN -> "نامشخص"
                    },
                    sourceWarning = "داده‌های کوتاه‌مدت در دسترس نیست.",
                    confidencePercent = noDataConfidence.percent,
                    confidenceLabel = noDataConfidence.label,
                    instantaneousPeakWind = "نامشخص",
                    interpolationMethod = "تخمین خطی ساده"
                )
            }
        }
    }

    // ============================================================
    // ۶. شاخص‌های تخصصی بقای فنی و استراتژی فرار (مکمل فاز ۲)
    // ============================================================

    // دمای مرطوب (Wet Bulb) به فرمول Stull با اعتبارسنجی ورودی‌ها
    // توجه: فرمول Stull (2011) برای RH بین ۵ تا ۱۰۰ درصد و T بین -۲۰ تا +۵۰ درجه برازش شده است؛
    // RH زیر ۵٪ به ۵٪ کلمپ می‌شود تا خارج از بازه برازش محاسبه نشود. دما محدوده وسیع‌تری می‌پذیرد
    // چون فرمول در سرمای شدید کوهستان نیز رفتار پیوسته و معقول دارد (Tw → T با کاهش RH).
    fun wetBulbTemp(tempC: Double, humidityPct: Double?): Double {
        val sTemp = sanitizeTemperature(tempC)
        val sHum = (sanitizeHumidityOrNull(humidityPct) ?: 50.0).coerceIn(5.0, 100.0)
        val tw = sTemp * atan(0.151977 * sqrt(sHum + 8.313659)) +
                atan(sTemp + sHum) -
                atan(sHum - 1.676331) +
                0.00391838 * sHum.pow(1.5) * atan(0.023101 * sHum) -
                4.686035
        if (tw.isNaN() || tw.isInfinite()) return sTemp
        return try {
            java.math.BigDecimal(tw).setScale(1, java.math.RoundingMode.HALF_UP).toDouble()
        } catch (e: Exception) {
            tw
        }
    }

    // شاخص Humidex با اعتبارسنجی ورودی‌ها
    fun humidex(tempC: Double, dewPointC: Double): Double {
        val sTemp = sanitizeTemperature(tempC)
        val sDew = sanitizeTemperature(dewPointC).coerceIn(-80.0, 60.0)
        val denom = 237.7 + sDew
        if (abs(denom) < 0.001) return sTemp
        val e = 6.11 * exp((17.27 * sDew) / denom)
        val h = sTemp + (5.0 / 9.0) * (e - 10.0)
        if (h.isNaN() || h.isInfinite()) return sTemp
        return try {
            java.math.BigDecimal(h).setScale(1, java.math.RoundingMode.HALF_UP).toDouble()
        } catch (e: Exception) {
            h
        }
    }

    // زمان تقریبی یخ‌زدگی بافت پوست در اثر سوزباد (بر اساس نمودار رسمی NWS Wind Chill Chart)
    // NWS: سوزباد −۲۷.۸°C → ۳۰ دقیقه | −۳۵.۶°C → ۱۰ دقیقه | −۴۴.۴°C → ۵ دقیقه
    fun frostbiteTimeMinutes(windChill: Double): Int? {
        return when {
            windChill > -27.8 -> null // خطر یخ‌زدگی سریع پوست زیر ۳۰ دقیقه در سوزباد بالای -۲۷.۸ درجه وجود ندارد
            windChill > -35.6 -> 30   // ۳۰ دقیقه در سوزباد -۲۷.۸ تا -۳۵.۶ درجه سانتی‌گراد
            windChill > -44.4 -> 10   // ۱۰ دقیقه در سوزباد -۳۵.۶ تا -۴۴.۴ درجه سانتی‌گراد
            windChill > -65.0 -> 5    // ۵ دقیقه در سوزباد -۴۴.۴ تا -۶۵ درجه سانتی‌گراد
            else -> 2                 // کمتر از ۲ دقیقه در سوزبادهای قطبی کمتر از -۶۵ درجه
        }
    }

    // ساختار داده استراتژی فرار
    data class EscapeStrategy(
        val action: String, // DESCEND_IMMEDIATELY, HOLD_POSITION, CAUTION, CONTINUE
        val targetElevation: Double,
        val reason: String,
        val timeToImpactMinutes: Int? = null,
        val requiredDescentRateMh: Int? = null,
        val windDirectionText: String = "",
        val shelterDirectionText: String = "",
        val primaryScenario: String = "STABLE",
        val scenarioTitle: String = "شرایط جوی پایدار",
        val tacticalSteps: List<String> = emptyList()
    )

    fun getWindDirectionText(deg: Double): String {
        val normalized = (deg % 360 + 360) % 360
        return when {
            normalized >= 337.5 || normalized < 22.5 -> "شمالی (N)"
            normalized >= 22.5 && normalized < 67.5 -> "شمال‌شرقی (NE)"
            normalized >= 67.5 && normalized < 112.5 -> "شرقی (E)"
            normalized >= 112.5 && normalized < 157.5 -> "جنوب‌شرقی (SE)"
            normalized >= 157.5 && normalized < 202.5 -> "جنوبی (S)"
            normalized >= 202.5 && normalized < 247.5 -> "جنوب‌غربی (SW)"
            normalized >= 247.5 && normalized < 292.5 -> "غربی (W)"
            else -> "شمال‌غربی (NW)"
        }
    }

    fun getLeeSideShelterDirectionText(deg: Double): String {
        val leeDeg = (deg + 180.0) % 360.0
        return getWindDirectionText(leeDeg)
    }

    // استراتژی فرار از طوفان (ارزیابی پویای سناریومحور با محاسبه پنجره زمانی فرار تا ورود هسته طوفان)
    fun calculateEscapeStrategy(
        current: CurrentWeather?,
        hourly: HourlyData?,
        hourlyIndex: Int,
        minutely15: Minutely15Data?,
        currentElevation: Double,
        summitElevation: Double,
        baseElevation: Double,
        units: WeatherUnits? = null
    ): EscapeStrategy {
        val windDeg = current?.windDirection80m?.takeIf { it.isFinite() }
            ?: current?.windDirection10m?.takeIf { it.isFinite() }
        val windDirStr = windDeg?.let { getWindDirectionText(it) } ?: "نامشخص"
        val shelterDirStr = windDeg?.let { getLeeSideShelterDirectionText(it) } ?: "نامشخص"

        if (hourly == null || hourlyIndex < 0 || hourly.time.isEmpty() || hourlyIndex >= hourly.time.size) {
            val missingTargetElev = currentElevation.takeIf { it.isFinite() && it > 0.0 } ?: summitElevation
            return EscapeStrategy(
                action = "CAUTION",
                targetElevation = missingTargetElev,
                reason = "داده‌های ساعتی کافی برای ارزیابی پنجره فرار در دسترس نیست؛ صعود تنها با احتیاط شدید و پایش مداوم شرایط جوی مجاز است و در صورت وخامت هوا باید فوراً بازگشت انجام شود.",
                windDirectionText = windDirStr,
                shelterDirectionText = shelterDirStr,
                primaryScenario = "UNKNOWN",
                scenarioTitle = "داده‌های جوی ناکافی",
                tacticalSteps = listOf(
                    "۱. پیش از ادامه صعود، آخرین وضعیت جوی و پیش‌بینی ساعتی معتبر را از منابع محلی بررسی کنید.",
                    "۲. تا روشن شدن روند جوی، در نزدیکی پناهگاه یا مسیر فرار امن بمانید و از صعود به خط‌الرأس و تیغه‌ها پرهیز کنید.",
                    "۳. در صورت مشاهده علائم طوفان، باد شدید یا کاهش دید، بلافاصله فرود یا پناه‌گیری کنید."
                )
            )
        }

        val tempUnit = units?.temperature2m ?: "°C"
        val windUnit = units?.windSpeed10m ?: "km/h"
        val wind80Unit = units?.windSpeed80m ?: units?.windSpeed10m ?: "km/h"
        val gustUnit = units?.windGusts10m ?: units?.windSpeed10m ?: "km/h"
        val precipUnit = units?.precipitation ?: "mm"
        val snowUnit = units?.snowfall ?: "cm"

        val targetElevM = currentElevation.takeIf { it.isFinite() && it > 0.0 } ?: summitElevation
        val sourceElevM = summitElevation.takeIf { it.isFinite() && it > 0.0 } ?: targetElevM
        val altitudeInt = targetElevM.toInt()
        val lapseOffset = (sourceElevM - targetElevM) * 0.0065

        fun validWind(value: Double?): Double? =
            value?.takeIf { it.isFinite() && it >= 0.0 && it <= 350.0 }

        fun hourlyTempAt(idx: Int): Double? =
            normalizeTemperatureOrNull(hourly.temperature2m?.getOrNull(idx), tempUnit)
                ?.plus(lapseOffset)
                ?.takeIf { it.isFinite() && it >= -90.0 && it <= 60.0 }

        fun hourlyWind10At(idx: Int): Double? {
            val w10 = normalizeWindSpeedOrNull(hourly.windSpeed10m?.getOrNull(idx), windUnit)
            if (w10 != null) {
                return validWind(adjustWindForAltitudeLayer(w10, sourceElevM, targetElevM, 10.0))
            }
            val w80 = normalizeWindSpeedOrNull(hourly.windSpeed80m?.getOrNull(idx), wind80Unit)
                ?: return null
            val adjW80 = adjustWindForAltitudeLayer(w80, sourceElevM, targetElevM, 80.0)
            return validWind(adjustWindWithAltitude(adjW80, 80.0, 10.0))
        }

        fun hourlyWindAt(idx: Int): Double? {
            val w80 = normalizeWindSpeedOrNull(hourly.windSpeed80m?.getOrNull(idx), wind80Unit)
            if (w80 != null) {
                return validWind(adjustWindForAltitudeLayer(w80, sourceElevM, targetElevM, 80.0))
            }
            val w10 = normalizeWindSpeedOrNull(hourly.windSpeed10m?.getOrNull(idx), windUnit)
                ?: return null
            val adjW10 = adjustWindForAltitudeLayer(w10, sourceElevM, targetElevM, 10.0)
            return validWind(adjustWindWithAltitude(adjW10, 10.0, 80.0))
        }

        fun hourlyGustAt(idx: Int, wind10Target: Double?, capeForFallback: Double?): Double? {
            val rawGust = hourly.windGusts10m?.getOrNull(idx)
            if (rawGust != null) {
                val explicitGust = normalizeWindSpeedOrNull(rawGust, gustUnit) ?: return null
                return validWind(adjustWindForAltitudeLayer(explicitGust, sourceElevM, targetElevM, 10.0))
            }
            val wind10 = wind10Target ?: return null
            return validWind(wind10 * calculateDynamicGustFactor(capeForFallback))
        }

        val next3HoursIndex = hourlyIndex until min(hourlyIndex + 4, hourly.time.size)
        var maxLightning = 0
        var maxWindRisk = 0
        var maxWhiteoutRisk = 0
        var maxFrostbiteRisk = 0
        var maxPrecip: Double? = null
        var maxSnowfall: Double? = null
        var maxCape: Double? = null
        var lightningDanger = false
        var windDanger = false
        var whiteoutDanger = false
        var frostbiteDanger = false
        var hasUnknownCritical = false

        var earliestImpactMin: Int? = null

        // ۱. بررسی داده‌های ۱۵ دقیقه‌ای از اسلات فعال تا ۱ ساعت آینده
        val minutelyTime = current?.time?.takeIf { it.isNotBlank() }
            ?: hourly.time.getOrNull(hourlyIndex)
            ?: ""
        val activeMinIndex = findActiveMinutelyIndex(minutely15, minutelyTime)
        if (minutely15 != null && activeMinIndex >= 0) {
            val kEnd = min(activeMinIndex + 4, minutely15.time.size)
            for (k in activeMinIndex until kEnd) {
                val mCape = sanitizeCapeOrNull(minutely15.cape?.getOrNull(k))
                // lightning_potential در Open-Meteo بر حسب J/kg است.
                val mLight = minutely15.lightningPotential?.getOrNull(k)
                    ?.takeIf { it.isFinite() && it >= 0.0 }
                val mTemp = minutely15.temperature2m?.getOrNull(k)
                    ?.let { normalizeTemperatureOrNull(it, tempUnit) }?.plus(lapseOffset)
                    ?: hourlyTempAt(hourlyIndex)
                val mWindRaw = normalizeWindSpeedOrNull(
                    minutely15.windSpeed10m?.getOrNull(k),
                    windUnit
                )
                val mWind10 = validWind(
                    mWindRaw?.let { adjustWindForAltitudeLayer(it, sourceElevM, targetElevM, 10.0) }
                )
                // مقایسه باد پیوسته با آستانه‌های ۸۰ متری سیاست مرکزی از طریق نیمرخ عمودی.
                val mWind = validWind(
                    mWind10?.let { adjustWindWithAltitude(it, 10.0, 80.0) }
                )
                val rawMinGust = minutely15.windGusts10m?.getOrNull(k)
                val mGustRaw = if (rawMinGust != null) {
                    normalizeWindSpeedOrNull(rawMinGust, gustUnit)
                } else {
                    validWind(mWindRaw?.let { it * calculateDynamicGustFactor(mCape) })
                }
                val mGust = validWind(
                    mGustRaw?.let { adjustWindForAltitudeLayer(it, sourceElevM, targetElevM, 10.0) }
                )
                val mWindLevel = RiskPolicy.windOrNull(mWind, mGust, altitudeInt)
                // نرخ ۱۵ دقیقه‌ایی به نرخ ساعتی معادل تبدیل می‌شود تا با سیاست بارش ساعتی مقایسه شود.
                val mPrecipRateMmH = normalizePrecipitationOrNull(
                    minutely15.precipitation?.getOrNull(k),
                    precipUnit
                )?.times(4.0)?.takeIf { it.isFinite() && it >= 0.0 && it <= 500.0 }
                val mPrecipLevel = RiskPolicy.precipitationOrNull(
                    probabilityPct = null,
                    amountMm = mPrecipRateMmH,
                    period = RiskPolicy.Period.HOURLY
                )
                val mCapeLevel = RiskPolicy.capeOrNull(mCape)
                val rawMinCode = minutely15.weatherCode?.getOrNull(k)
                    ?.let { WeatherCodeHelper.normalizeWeatherCode(it) }
                    ?.takeIf { it != WeatherCodeHelper.UNKNOWN_CODE }
                val mCode = if (rawMinCode != null && mTemp != null) {
                    adjustWeatherCodeForPhase(
                        rawMinCode,
                        mTemp,
                        hourly.relativeHumidity2m?.getOrNull(hourlyIndex)
                    )
                } else rawMinCode
                val mCodeLevel = RiskPolicy.thunderOrNull(mCode)
                val mLightLevel = RiskPolicy.lightningPotentialOrNull(mLight)
                val mVisibility = resolveVisibilityMeters(minutely15.visibility?.getOrNull(k))
                val mVisibilityLevel = mVisibility?.let { RiskPolicy.visibility(it, null) }

                val mHazardDanger = mWindLevel == RiskLevel.DANGER ||
                        mPrecipLevel == RiskLevel.DANGER ||
                        mCapeLevel == RiskLevel.DANGER ||
                        mVisibilityLevel == RiskLevel.DANGER ||
                        mCodeLevel == RiskLevel.DANGER ||
                        mLightLevel == RiskLevel.DANGER

                // A 15-minute hazard can arrive before the hourly danger slot.
                // Propagate its category so the scenario and hazard triggers agree
                // with the computed impact window instead of falling back to STABLE.
                if (mWindLevel == RiskLevel.DANGER) windDanger = true
                if (mCapeLevel == RiskLevel.DANGER ||
                    mCodeLevel == RiskLevel.DANGER ||
                    mLightLevel == RiskLevel.DANGER
                ) lightningDanger = true
                if (mVisibilityLevel == RiskLevel.DANGER) whiteoutDanger = true
                if (mCape != null) maxCape = listOfNotNull(maxCape, mCape).maxOrNull()
                if (mPrecipRateMmH != null) {
                    maxPrecip = listOfNotNull(maxPrecip, mPrecipRateMmH).maxOrNull()
                }
                if (mWindRaw == null || mGustRaw == null || mWind == null || mGust == null ||
                    mPrecipRateMmH == null || mCape == null || mCode == null
                ) {
                    hasUnknownCritical = true
                }

                if (mHazardDanger) {
                    val offsetMins = ((k - activeMinIndex) + 1) * 15
                    if (earliestImpactMin == null || offsetMins < earliestImpactMin) {
                        earliestImpactMin = offsetMins
                    }
                }
            }
        }

        // ۲. بررسی اسلات‌های ساعتی تا ۳ ساعت آینده (همه نرمال‌سازی‌شده و منتقل‌شده به تراز فعلی)
        for ((stepCount, i) in next3HoursIndex.withIndex()) {
            val cape = sanitizeCapeOrNull(hourly.cape?.getOrNull(i))
            if (cape != null) maxCape = listOfNotNull(maxCape, cape).maxOrNull()
            val capeLevel = RiskPolicy.capeOrNull(cape)

            val precip = normalizePrecipitationOrNull(hourly.precipitation?.getOrNull(i), precipUnit)
            if (precip != null) maxPrecip = listOfNotNull(maxPrecip, precip).maxOrNull()

            val snow = normalizeSnowfallCmOrNull(hourly.snowfall?.getOrNull(i), snowUnit)
            if (snow != null) maxSnowfall = listOfNotNull(maxSnowfall, snow).maxOrNull()

            val cloud = sanitizeCloudCover(hourly.cloudCover?.getOrNull(i))
            val rawCode = hourly.weatherCode?.getOrNull(i)
                ?.let { WeatherCodeHelper.normalizeWeatherCode(it) }
                ?.takeIf { it != WeatherCodeHelper.UNKNOWN_CODE }
            val temp = hourlyTempAt(i)
            val humidity = hourly.relativeHumidity2m?.getOrNull(i)
            val code = if (rawCode != null && temp != null) {
                adjustWeatherCodeForPhase(rawCode, temp, humidity)
            } else rawCode
            val freezing = hourly.freezingLevelHeight?.getOrNull(i)
                ?.takeIf { it.isFinite() && it >= 0.0 }
                ?: temp?.let { estimateFreezingLevelOrNull(it, altitudeInt)?.toDouble() }

            val lightningPot = null // در داده ساعتی موجود نیست؛ پتانسیل از CAPE/کد وضعیت برآورد می‌شود
            val lRisk = calculateLightningRisk(
                cape = cape,
                precipitation = precip,
                cloudCover = cloud,
                freezingLevel = freezing,
                summitElevation = targetElevM,
                weatherCode = code,
                lightningPotential = lightningPot
            )
            if (lRisk > maxLightning) maxLightning = lRisk
            val lightningNowDanger = RiskPolicy.hazardIndex(lRisk) == RiskLevel.DANGER ||
                    capeLevel == RiskLevel.DANGER
            if (lightningNowDanger) lightningDanger = true

            val windSpeed = hourlyWindAt(i)
            val wind10Target = hourlyWind10At(i)
            val windGusts = hourlyGustAt(i, wind10Target, cape)
            val wRisk = if (windSpeed != null && windGusts != null) {
                calculateWindRisk(
                    windSpeed = windSpeed,
                    windGusts = windGusts,
                    altitude = altitudeInt
                )
            } else null
            if (wRisk != null && wRisk > maxWindRisk) maxWindRisk = wRisk
            val windNowDanger = RiskPolicy.windOrNull(windSpeed, windGusts, altitudeInt) == RiskLevel.DANGER ||
                    (wRisk != null && RiskPolicy.hazardIndex(wRisk) == RiskLevel.DANGER)
            if (windNowDanger) windDanger = true

            val vis = resolveVisibilityMeters(hourly.visibility?.getOrNull(i))
            val lowCloud = sanitizeCloudCover(hourly.cloudCoverLow?.getOrNull(i)) ?: cloud
            val midCloud = sanitizeCloudCover(hourly.cloudCoverMid?.getOrNull(i))
            val highCloud = sanitizeCloudCover(hourly.cloudCoverHigh?.getOrNull(i))
            val whiteRisk = if (windSpeed != null && snow != null && code != null) {
                calculateWhiteoutRisk(
                    visibility = vis ?: -1.0,
                    windSpeed = windSpeed,
                    snowfall = snow,
                    cloudCoverLow = lowCloud,
                    cloudCoverTotal = cloud,
                    weatherCode = code,
                    altitude = altitudeInt,
                    cloudCoverMid = midCloud,
                    cloudCoverHigh = highCloud
                )
            } else null
            if (whiteRisk != null && whiteRisk > maxWhiteoutRisk) maxWhiteoutRisk = whiteRisk
            val whiteoutNowDanger = (whiteRisk != null && RiskPolicy.hazardIndex(whiteRisk) == RiskLevel.DANGER) ||
                    (vis != null && RiskPolicy.visibility(vis, cloud) == RiskLevel.DANGER)
            if (whiteoutNowDanger) whiteoutDanger = true

            val isNightHour = hourly.isDay?.getOrNull(i) == 0
            val fRisk = if (temp != null && windSpeed != null) {
                calculateFrostbiteRisk(temp, windSpeed, isNight = isNightHour)
            } else null
            if (fRisk != null && fRisk > maxFrostbiteRisk) maxFrostbiteRisk = fRisk
            val frostbiteNowDanger = fRisk != null && RiskPolicy.hazardIndex(fRisk) == RiskLevel.DANGER
            if (frostbiteNowDanger) frostbiteDanger = true

            if (cape == null || precip == null || snow == null || cloud == null ||
                rawCode == null || temp == null || windSpeed == null || windGusts == null
            ) {
                hasUnknownCritical = true
            }

            if (lightningNowDanger || windNowDanger || whiteoutNowDanger ||
                frostbiteNowDanger || capeLevel == RiskLevel.CAUTION) {
                val offsetMins = if (stepCount == 0) 15 else stepCount * 60
                if (earliestImpactMin == null || offsetMins < earliestImpactMin) {
                    earliestImpactMin = offsetMins
                }
            }
        }

        // ۳. بررسی افت فشار بارومتریک
        val pStart = validPressureHpa(hourly.surfacePressure?.getOrNull(hourlyIndex))
        val pEndIndex = min(hourlyIndex + 3, hourly.time.size - 1)
        val pEnd = validPressureHpa(hourly.surfacePressure?.getOrNull(pEndIndex))
        if (pStart == null || pEnd == null) hasUnknownCritical = true
        val pressureDrop = if (pStart != null && pEnd != null) pStart - pEnd else null
        val pressureDanger = pressureDrop != null &&
            RiskPolicy.pressureTrend3h(pressureDrop) == RiskLevel.DANGER

        if (pressureDanger && earliestImpactMin == null) {
            // A 3-hour pressure drop can only be confirmed at the end of that
            // window; using a shorter arbitrary window would overstate escape time.
            earliestImpactMin = ((pEndIndex - hourlyIndex).coerceAtLeast(1)) * 60
        }

        // ۴. تفکیک سناریوی تخصصی اصلی
        val maxCapeLevel = RiskPolicy.capeOrNull(maxCape)
        val maxSnowLevel = RiskPolicy.snowfallOrNull(maxSnowfall, RiskPolicy.Period.HOURLY)
        val maxPrecipLevel = RiskPolicy.precipitationOrNull(
            probabilityPct = null,
            amountMm = maxPrecip,
            period = RiskPolicy.Period.HOURLY
        )
        val primaryScenario: String
        val scenarioTitle: String

        when {
            lightningDanger || maxCapeLevel == RiskLevel.DANGER -> {
                primaryScenario = "LIGHTNING"
                scenarioTitle = "صاعقه و تخلیه الکتریکی همرفتی"
            }
            (maxSnowLevel != null && maxSnowLevel != RiskLevel.SAFE) || whiteoutDanger || frostbiteDanger -> {
                primaryScenario = "BLIZZARD"
                scenarioTitle = "کولاک برفی، وایت‌اوت و سوزباد"
            }
            windDanger -> {
                primaryScenario = "GALE_WIND"
                scenarioTitle = "تندباد سهمگین و طوفان خط‌الرأس"
            }
            maxPrecipLevel == RiskLevel.DANGER -> {
                primaryScenario = "FLASH_FLOOD"
                scenarioTitle = "بارش رگباری شدید و سیلاب کوهستان"
            }
            else -> {
                primaryScenario = "STABLE"
                scenarioTitle = "شرایط جوی پایدار"
            }
        }

        val hazardTriggers = mutableListOf<String>()
        if (lightningDanger || maxCapeLevel == RiskLevel.DANGER) hazardTriggers.add("صاعقه شدید و ناپایداری همرفتی")
        if (windDanger) hazardTriggers.add("توفان باد سهمگین")
        if (whiteoutDanger || RiskPolicy.hazardIndex(maxWhiteoutRisk) == RiskLevel.DANGER) hazardTriggers.add("وایت‌اوت و دید نامشخص")
        if (frostbiteDanger || RiskPolicy.hazardIndex(maxFrostbiteRisk) == RiskLevel.DANGER) hazardTriggers.add("سوزباد و سرمازدگی آنی")
        if (pressureDanger) hazardTriggers.add("افت شدید فشار بارومتریک (${PersianDateHelper.formatToPersianDigits(String.format(java.util.Locale.US, "%.1f", pressureDrop))} هکتوپاسکال)")
        if (maxSnowLevel != null && maxSnowLevel != RiskLevel.SAFE && windDanger) hazardTriggers.add("کولاک سنگین برف")
        else if (maxPrecipLevel == RiskLevel.DANGER) hazardTriggers.add("بارش رگباری شدید")

        if (hazardTriggers.isNotEmpty()) {
            val hazardText = hazardTriggers.joinToString("، ")
            val midPoint = (summitElevation + baseElevation) / 2.0
            val isAboveMidPoint = currentElevation > midPoint

            val action = if (isAboveMidPoint) "DESCEND_IMMEDIATELY" else "HOLD_POSITION"
            val targetElev = if (isAboveMidPoint) baseElevation else currentElevation

            val timeWindow = earliestImpactMin ?: 30
            val descentMeters = (currentElevation - baseElevation).coerceAtLeast(200.0)
            // فقط کف نرخ فرود (۳۰۰ متر بر ساعت) اعمال می‌شود؛ برای پنجره‌های
            // کوتاه (مثلاً ۱۵ دقیقه) نرخ واقعی موردنیاز می‌تواند از ۱۲۰۰ بیشتر باشد.
            val requiredDescentRateMh = ((descentMeters / (timeWindow / 60.0)).toInt()).coerceAtLeast(300)

            val treelineContextStr = if (currentElevation > 3000) {
                "در تراز بالای ۳۰۰۰ متر (عاری از پوشش جنگلی): پناه گرفتن در دیواره‌های سنگی محکم با فاصله از معابر ریزش سنگ."
            } else {
                "در تراز زیر ۳۰۰۰ متر (پوشش جنگلی/دره‌ای): پناه گرفتن در تراکم درختان کوتاه و دره‌های جانبی پناه‌دار."
            }

            val reason = if (isAboveMidPoint) {
                "ورود هسته اصلی طوفان تا ${PersianDateHelper.formatToPersianDigits(timeWindow)} دقیقه آینده ($hazardText). فرود فوری به تراز پایه (${PersianDateHelper.formatToPersianDigits(baseElevation.toInt())}م) الزامی است!"
            } else {
                "ورود هسته اصلی طوفان تا ${PersianDateHelper.formatToPersianDigits(timeWindow)} دقیقه آینده ($hazardText). توقف و پناه‌گیری در موقعیت فعلی (${PersianDateHelper.formatToPersianDigits(currentElevation.toInt())}م) الزامی است!"
            }

            val tacticalSteps = when (primaryScenario) {
                "LIGHTNING" -> listOf(
                    "۱. خروج فوری از خط‌الرأس و قله (ارتفاع فعلی ${PersianDateHelper.formatToPersianDigits(currentElevation.toInt())}م) به سمت تراز ${PersianDateHelper.formatToPersianDigits(targetElev.toInt())}م.",
                    "۲. تخلیه تجهیزات فلزی: قرار دادن باتون، کلنگ و کرامپون حداقل ۱۵ تا ۲۰ متر دورتر از محل استقرار.",
                    "۳. وضعیت چمباتمه صاعقه (Lightning Position): نشستن روی عایق خشک (کوله‌پشتی/مت)، چسباندن پاها به‌هم و عدم تماس دست با زمین.",
                    "۴. فاصله‌گذاری تیمی: حفظ حداقل ۵ تا ۱۰ متر فاصله بین اعضای تیم در حین فرود و پناه‌گیری.",
                    "۵. جهت پناه‌گیری: دیواره‌های سنگی جبهه $shelterDirStr (پشت به باد $windDirStr) - پرهیز از غارهای کوچک و تک‌درختان."
                )
                "BLIZZARD" -> listOf(
                    "۱. پوشش ۱۰۰٪ پوست بدون درز: عینک طوفان، بالاکلاوا، ۲ لایه دستکش خشک و کاپشن هاردشل گورتکس.",
                    "۲. ساخت پناهگاه برفی: حفر دیواره برفی (Snow Wall) یا برفچال اضطراری در جبهه $shelterDirStr پشت به وزش باد $windDirStr.",
                    "۳. پیمایش کور آفلاین: اتکای ۱۰۰٪ به قطب‌نما و ترک GPS ذخیره‌شده (عدم اتکا به دید بصری مخدوش).",
                    "۴. پایش سرمازدگی: مصرف مایعات گرم قندی و بررسی مداوم لکه‌های سفید روی صورت هم‌نوردان."
                )
                "GALE_WIND" -> listOf(
                    "۱. کاهش مرکز ثقل بدن: حرکت کمین‌کرده یا سینه خیز در تیغه‌های باریک برای جلوگیری از پرت شدن.",
                    "۲. خروج فوری از خط‌الرأس بادگیر $windDirStr به سمت دیواره‌های پناه‌گرفته جبهه $shelterDirStr.",
                    "۳. جمع‌آوری و تثبیت کامل پوشاک، کلاه ایمنی و بند کوله‌پشتی."
                )
                "FLASH_FLOOD" -> listOf(
                    "۱. خروج فوری از بستر دره‌ها، مسیل‌ها و آبراه‌های پایینی به سمت خط‌الرأس‌های فرعی.",
                    "۲. پرهیز قطعی از عبور از رودخانه‌های خروشان و دره‌های تنگ (Gullies)."
                )
                else -> listOf(
                    "۱. توقف صعود و فرود فوری به ارتفاع پایه.",
                    "۲. پناه‌گیری در جبهه $shelterDirStr پشت به باد $windDirStr ($treelineContextStr)"
                )
            }

            return EscapeStrategy(
                action = action,
                targetElevation = targetElev,
                reason = reason,
                timeToImpactMinutes = timeWindow,
                requiredDescentRateMh = if (action == "DESCEND_IMMEDIATELY") requiredDescentRateMh else null,
                windDirectionText = windDirStr,
                shelterDirectionText = shelterDirStr,
                primaryScenario = primaryScenario,
                scenarioTitle = scenarioTitle,
                tacticalSteps = tacticalSteps
            )
        } else if (hasUnknownCritical) {
            return EscapeStrategy(
                action = "CAUTION",
                targetElevation = targetElevM,
                reason = "برخی مشاهدات حیاتی جوی برای ارزیابی پنجره فرار در دسترس نیست؛ صعود تنها با احتیاط شدید و پایش مداوم شرایط جوی مجاز است و در صورت وخامت هوا باید فوراً بازگشت انجام شود.",
                windDirectionText = windDirStr,
                shelterDirectionText = shelterDirStr,
                primaryScenario = "UNKNOWN",
                scenarioTitle = "داده‌های جوی ناکافی",
                tacticalSteps = listOf(
                    "۱. پیش از ادامه صعود، آخرین وضعیت جوی و پیش‌بینی ساعتی معتبر را از منابع محلی بررسی کنید.",
                    "۲. تا روشن شدن روند جوی، در نزدیکی پناهگاه یا مسیر فرار امن بمانید و از صعود به خط‌الرأس و تیغه‌ها پرهیز کنید.",
                    "۳. در صورت مشاهده علائم طوفان، باد شدید یا کاهش دید، بلافاصله فرود یا پناه‌گیری کنید."
                )
            )
        } else {
            return EscapeStrategy(
                action = "CONTINUE",
                targetElevation = summitElevation,
                reason = "شرایط جوی ۳ ساعت آینده برای ادامه صعود ایمن و مساعد است.",
                windDirectionText = windDirStr,
                shelterDirectionText = shelterDirStr,
                primaryScenario = "STABLE",
                scenarioTitle = "شرایط جوی پایدار",
                tacticalSteps = listOf("ادامه صعود طبق برنامه زمانی با رعایت قانون ساعت چرخش (Turnaround Time).")
            )
        }
    }
}
