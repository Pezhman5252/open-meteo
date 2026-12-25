package com.example.ui.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

object WeatherCodeHelper {

    /** Explicit unknown-condition sentinel used when a code is missing/corrupt. */
    const val UNKNOWN_CODE = -1

    /** Returns the valid WMO code or [UNKNOWN_CODE] for missing/out-of-range data. */
    fun normalizeWeatherCode(code: Int?): Int = code?.takeIf { it in 0..99 } ?: UNKNOWN_CODE

    // WMO codes that represent snow or freezing/ice precipitation.
    private val snowOrIceCodes = setOf(56, 57, 66, 67, 71, 73, 75, 77, 85, 86)

    // WMO codes that represent liquid rain/showers (may turn to snow when temperature is <= 0°C).
    // Thunderstorms (95/96/99) are deliberately excluded: they keep their storm/hail
    // glyph even below freezing instead of being relabeled as snow.
    private val rainCodes = setOf(51, 53, 55, 61, 63, 65, 80, 81, 82)

    fun isSnowOrIcePrecipitation(weatherCode: Int?, temperatureC: Double? = null): Boolean {
        val code = weatherCode ?: return false
        if (code in snowOrIceCodes) return true
        return temperatureC != null && temperatureC <= 0.0 && code in rainCodes
    }

    /** True when the WMO code itself describes a precipitation phenomenon. */
    fun isPrecipitationCode(weatherCode: Int?): Boolean {
        val code = weatherCode ?: return false
        return code in snowOrIceCodes || code in rainCodes || code == 95 || code == 96 || code == 99
    }

    /**
     * Converts a liquid-rain WMO code to its snowfall equivalent at/below freezing
     * and vice versa above +2°C. Keeps the precipitation phase consistent with the
     * selected climbing altitude before choosing the rain/snow probability icon.
     */
    fun normalizePrecipitationCode(weatherCode: Int, temperatureC: Double?): Int {
        val temp = temperatureC ?: return weatherCode
        return when {
            temp <= 0.0 -> when (weatherCode) {
                51, 61, 80 -> 71
                53, 63, 81 -> 73
                55, 65, 82 -> 75
                else -> weatherCode
            }
            temp > 2.0 -> when (weatherCode) {
                71, 85 -> 61
                73, 86 -> 63
                75 -> 65
                else -> weatherCode
            }
            else -> weatherCode
        }
    }

    /**
     * Chooses the precipitation-probability icon from the same condition core
     * as [getIcon]: freezing precipitation uses the mixed rain/snow glyph,
     * snow uses the snowy glyph (heavy for intense codes), and liquid rain uses
     * the matching rain glyph. Intensity stays aligned with the WMO code and
     * day/night has no effect because precipitation glyphs are neutral.
     */
    fun getPrecipitationTypeIcon(
        weatherCode: Int?,
        temperatureC: Double? = null,
        snowOverride: Boolean = false
    ): ImageVector {
        val code = weatherCode
        // Storm/hail phenomena are never re-labeled as snow, even below freezing.
        if (code == 95) return WeatherMetricIcons.Thunderstorm
        if (code == 96 || code == 99) return WeatherMetricIcons.Hail

        val isSnow = snowOverride || isSnowOrIcePrecipitation(weatherCode, temperatureC)
        if (isSnow) {
            if (code in setOf(56, 57, 66, 67)) return WeatherMetricIcons.Mix
            if (code in setOf(55, 65, 75, 82, 86)) {
                return WeatherMetricIcons.HeavySnow
            }
            return WeatherMetricIcons.Snow
        }
        return when (code) {
            55, 65, 82 -> WeatherMetricIcons.HeavyRain
            51, 80 -> WeatherMetricIcons.LightRain
            else -> WeatherMetricIcons.Rain
        }
    }

    fun getDescription(code: Int, isDay: Int? = 1): String {
        val isNight = isDay == 0
        return when (code) {
            0 -> if (isNight) "آسمان کاملاً صاف و ستاره‌باران" else "آسمان کاملاً صاف و آفتابی"
            1 -> if (isNight) "عمدتاً صاف (ابر تکه‌ای پراکنده)" else "عمدتاً صاف تا کمی ابری"
            2 -> if (isNight) "نیمه ابری با کاهش دید شبانه" else "نیمه ابری (رشد ابرهای محلی)"
            3 -> "تمام ابری (اورکست پوششی کامل)"
            45 -> "مه‌گرفتگی کوهستان (کاهش عمق دید)"
            48 -> "مه یخ‌زن (خطر تشکیل لایه ریم و یخ)"
            51 -> "بارش ریزش نم‌نم (دریزل سبک)"
            53 -> "بارش دریزل متوسط (تداوم رطوبت)"
            55 -> "دریزل متراکم و اشباع رطوبت سطحی"
            56 -> "دریزل یخ‌زن سبک (تشکیل بلور یخ)"
            57 -> "دریزل یخ‌زن متراکم و خطر لغزش"
            61 -> "بارش ملایم باران کوهستانی"
            63 -> "بارش مداوم و متوسط باران"
            65 -> "بارش شدید باران و خطر سیلاب"
            66 -> "باران یخ‌زن ملایم (یخ‌بندان سطحی)"
            67 -> "باران یخ‌زن شدید (خطر حاد لغزندگی)"
            71 -> "بارش برف سبک (دانه‌های پراکنده)"
            73 -> "بارش برف متوسط و کوبنده"
            75 -> "بارش برف سنگین و خطر ریزش بهمن"
            77 -> "دانه‌های ریز برف (Snow grains)"
            80 -> "رگبار پراکنده و موقتی باران"
            81 -> "رگبار شدید باران کوهستانی"
            82 -> "رگبار سیل‌آسای باران (سیلاب آنی)"
            85 -> "رگبار ناگهانی و سبک برف"
            86 -> "رگبار شدید و کولاک موقتی برف"
            // کدهای ۸۷ و ۸۹ در جدول استاندارد WMO و Open-Meteo وجود ندارند (تگرگ منحصراً در کدهای ۹۶ و ۹۹ پشتیبانی می‌شود)
            // 87 -> "بارش تگرگ سبک (Slight hail)"
            // 89 -> "بارش تگرگ شدید (Heavy hail)"
            95 -> "طوفان تندری (صاعقه و رعدوبرق)"
            96 -> "طوفان تندری همراه با ریزش تگرگ سبک"
            99 -> "طوفان تندری حاد و بارش تگرگ سنگین"
            else -> "شرایط جوی متغیر و نامشخص"
        }
    }

    /**
     * Accent color for a WMO weather condition in the active theme.
     *
     * The palette is tied to the weather phenomenon (clear, cloud, fog, rain,
     * snow/ice, thunderstorm) rather than temperature, so two different
     * conditions at the same temperature stay visually distinguishable and
     * match the icon/description shown beside them. Light-theme tones are deep
     * enough to keep readable contrast on white cards; dark-theme tones are
     * tuned for the app's near-black surfaces.
     */
    fun getConditionAccentColor(code: Int, isDay: Int? = 1, isDark: Boolean): Color {
        val isNight = isDay == 0
        return when (code) {
            0 -> if (isNight) {
                if (isDark) Color(0xFFC4B5FD) else Color(0xFF4338CA)
            } else {
                if (isDark) Color(0xFFFFD166) else Color(0xFFB45309)
            }
            1, 2 -> if (isNight) {
                if (isDark) Color(0xFF93C5FD) else Color(0xFF1E40AF)
            } else {
                if (isDark) Color(0xFF7DD3FC) else Color(0xFF0369A1)
            }
            3 -> if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)
            45, 48 -> if (isDark) Color(0xFF9FB0C4) else Color(0xFF475569)
            56, 57, 66, 67, 71, 73, 75, 77, 85, 86 ->
                if (isDark) Color(0xFF67E8F9) else Color(0xFF0E7490)
            51, 53, 55, 61, 63, 65, 80, 81, 82 ->
                if (isDark) Color(0xFF7FB8FF) else Color(0xFF1D4ED8)
            95, 96, 99 -> if (isDark) Color(0xFFC084FC) else Color(0xFF6D28D9)
            else -> if (isDark) Color(0xFF94A3B8) else Color(0xFF475569)
        }
    }

    /**
     * Day/night-aware weather glyph for every WMO code.
     *
     * Clear sky and partly cloudy conditions use dedicated day/night glyphs
     * (sun vs moon). Cloud, fog, rain, snow, sleet and thunderstorm glyphs are
     * astronomical-neutral (they contain no sun) so they stay correct at night.
     */
    fun getIcon(code: Int, isDay: Int? = 1): ImageVector {
        val isNight = isDay == 0
        val iconName = when (code) {
            // Clear sky
            0 -> if (isNight) "clear_night" else "clear_day"
            // Mainly clear / partly cloudy
            1, 2 -> if (isNight) "partly_cloudy_night" else "partly_cloudy_day"
            // Overcast
            3 -> "cloudy"
            // Fog / freezing fog
            45, 48 -> "foggy"
            // Drizzle (light / moderate / dense)
            51 -> "rainy_light"
            53 -> "rainy"
            55 -> "rainy_heavy"
            // Freezing drizzle
            56, 57 -> "weather_mix"
            // Rain (slight / moderate / heavy)
            61, 63 -> "rainy"
            65 -> "rainy_heavy"
            // Freezing rain
            66, 67 -> "weather_mix"
            // Snowfall / snow grains
            71, 73, 77 -> "weather_snowy"
            75 -> "snowing_heavy"
            // Rain showers
            80 -> "rainy_light"
            81 -> "rainy"
            82 -> "rainy_heavy"
            // Snow showers
            85 -> "weather_snowy"
            86 -> "snowing_heavy"
            // Thunderstorm
            95 -> "thunderstorm"
            // Thunderstorm with light / heavy hail
            96, 99 -> "weather_hail"
            // Unknown / variable conditions
            else -> "cloudy"
        }
        return WeatherIconVectors.get(iconName)
    }
}

