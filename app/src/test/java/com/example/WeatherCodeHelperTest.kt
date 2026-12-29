package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.util.WeatherCodeHelper
import com.example.ui.util.WeatherMetricIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherCodeHelperTest {

    @Test
    fun conditionAccentDistinguishesPhenomenaInsteadOfTemperature() {
        val clearDay = WeatherCodeHelper.getConditionAccentColor(0, isDay = 1, isDark = true)
        val clearNight = WeatherCodeHelper.getConditionAccentColor(0, isDay = 0, isDark = true)
        val partlyCloudy = WeatherCodeHelper.getConditionAccentColor(2, isDay = 1, isDark = true)
        val fog = WeatherCodeHelper.getConditionAccentColor(45, isDay = 1, isDark = true)
        val rain = WeatherCodeHelper.getConditionAccentColor(63, isDay = 1, isDark = true)
        val snow = WeatherCodeHelper.getConditionAccentColor(73, isDay = 1, isDark = true)
        val freezingRain = WeatherCodeHelper.getConditionAccentColor(67, isDay = 1, isDark = true)
        val thunder = WeatherCodeHelper.getConditionAccentColor(95, isDay = 1, isDark = true)

        assertEquals(Color(0xFFFFD166), clearDay)
        assertEquals(Color(0xFFC4B5FD), clearNight)
        assertEquals(Color(0xFF7DD3FC), partlyCloudy)
        assertEquals(Color(0xFF9FB0C4), fog)
        assertEquals(Color(0xFF7FB8FF), rain)
        assertEquals(Color(0xFF67E8F9), snow)
        assertEquals(Color(0xFFC084FC), thunder)
        assertEquals(snow, freezingRain)

        val distinct = listOf(clearDay, clearNight, partlyCloudy, fog, rain, snow, thunder)
        assertEquals(distinct.size, distinct.toSet().size)
    }

    @Test
    fun conditionAccentUsesDeepAccessibleTonesInLightTheme() {
        val clearDay = WeatherCodeHelper.getConditionAccentColor(0, isDay = 1, isDark = false)
        val clearNight = WeatherCodeHelper.getConditionAccentColor(0, isDay = 0, isDark = false)
        val rain = WeatherCodeHelper.getConditionAccentColor(61, isDay = 1, isDark = false)
        val snow = WeatherCodeHelper.getConditionAccentColor(71, isDay = 1, isDark = false)
        val thunder = WeatherCodeHelper.getConditionAccentColor(99, isDay = 1, isDark = false)

        assertEquals(Color(0xFFB45309), clearDay)
        assertEquals(Color(0xFF4338CA), clearNight)
        assertEquals(Color(0xFF1D4ED8), rain)
        assertEquals(Color(0xFF0E7490), snow)
        assertEquals(Color(0xFF6D28D9), thunder)
        assertNotEquals(rain, snow)
    }

    @Test
    fun conditionAccentsMeetWcagAaOnCardSurfaces() {
        val darkSurface = Color(0xFF10141D)
        val lightSurface = Color(0xFFFFFFFF)
        val codes = listOf(0, 1, 2, 3, 45, 48, 51, 56, 61, 66, 71, 75, 80, 85, 95, 96, 99, 999)

        for (code in codes) {
            for (isDay in listOf(0, 1)) {
                val dark = WeatherCodeHelper.getConditionAccentColor(code, isDay, isDark = true)
                val light = WeatherCodeHelper.getConditionAccentColor(code, isDay, isDark = false)
                assertTrue(
                    "Dark accent for code $code day=$isDay must meet AA",
                    contrastRatio(dark, darkSurface) >= 4.5
                )
                assertTrue(
                    "Light accent for code $code day=$isDay must meet AA",
                    contrastRatio(light, lightSurface) >= 4.5
                )
            }
        }
    }

    @Test
    fun everyWmoCodeMapsToItsConditionSpecificIcon() {
        val expected = mapOf(
            0 to "clear_day",
            1 to "partly_cloudy_day",
            2 to "partly_cloudy_day",
            3 to "cloudy",
            45 to "foggy",
            48 to "foggy",
            51 to "rainy_light",
            53 to "rainy",
            55 to "rainy_heavy",
            56 to "weather_mix",
            57 to "weather_mix",
            61 to "rainy",
            63 to "rainy",
            65 to "rainy_heavy",
            66 to "weather_mix",
            67 to "weather_mix",
            71 to "weather_snowy",
            73 to "weather_snowy",
            75 to "snowing_heavy",
            77 to "weather_snowy",
            80 to "rainy_light",
            81 to "rainy",
            82 to "rainy_heavy",
            85 to "weather_snowy",
            86 to "snowing_heavy",
            95 to "thunderstorm",
            96 to "weather_hail",
            99 to "weather_hail"
        )

        for ((code, iconName) in expected) {
            assertEquals(
                "Unexpected day icon for WMO code $code",
                "WeatherIcon.$iconName",
                WeatherCodeHelper.getIcon(code, isDay = 1).name
            )
        }
        assertEquals(
            "Unknown WMO codes must fall back to the neutral cloud glyph",
            "WeatherIcon.cloudy",
            WeatherCodeHelper.getIcon(999, isDay = 1).name
        )
    }

    @Test
    fun dayAndNightUseDistinctGlyphsOnlyWhereAstronomyMatters() {
        assertEquals("WeatherIcon.clear_day", WeatherCodeHelper.getIcon(0, isDay = 1).name)
        assertEquals("WeatherIcon.clear_night", WeatherCodeHelper.getIcon(0, isDay = 0).name)
        assertEquals("WeatherIcon.partly_cloudy_day", WeatherCodeHelper.getIcon(1, isDay = 1).name)
        assertEquals("WeatherIcon.partly_cloudy_night", WeatherCodeHelper.getIcon(1, isDay = 0).name)
        assertEquals("WeatherIcon.partly_cloudy_day", WeatherCodeHelper.getIcon(2, isDay = 1).name)
        assertEquals("WeatherIcon.partly_cloudy_night", WeatherCodeHelper.getIcon(2, isDay = 0).name)

        // Rain, snow, fog and storm glyphs contain no sun, so they stay valid
        // unchanged at night instead of pretending the sky is clear/cloudy-day.
        val neutralCodes = listOf(
            3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67,
            71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 99
        )
        for (code in neutralCodes) {
            assertEquals(
                "Day/night-neutral glyph expected for WMO code $code",
                WeatherCodeHelper.getIcon(code, isDay = 1).name,
                WeatherCodeHelper.getIcon(code, isDay = 0).name
            )
        }
    }

    @Test
    fun precipitationProbabilityUsesTheSameCoreGlyphsAsConditions() {
        assertEquals("WeatherIcon.weather_snowy", WeatherCodeHelper.getPrecipitationTypeIcon(71).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(75).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(86).name)
        assertEquals("WeatherIcon.weather_mix", WeatherCodeHelper.getPrecipitationTypeIcon(56).name)
        assertEquals("WeatherIcon.weather_mix", WeatherCodeHelper.getPrecipitationTypeIcon(66).name)
        assertEquals("WeatherIcon.rainy_light", WeatherCodeHelper.getPrecipitationTypeIcon(51).name)
        assertEquals("WeatherIcon.rainy_light", WeatherCodeHelper.getPrecipitationTypeIcon(80).name)
        assertEquals("WeatherIcon.rainy", WeatherCodeHelper.getPrecipitationTypeIcon(61).name)
        assertEquals("WeatherIcon.rainy_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(65).name)
        assertEquals("WeatherIcon.rainy_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(82).name)

        // Temperature/snow overrides stay inside the same snow family.
        assertEquals("WeatherIcon.weather_snowy", WeatherCodeHelper.getPrecipitationTypeIcon(61, temperatureC = -2.0).name)
        assertEquals("WeatherIcon.weather_snowy", WeatherCodeHelper.getPrecipitationTypeIcon(53, temperatureC = -2.0).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(65, snowOverride = true).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(55, temperatureC = -2.0).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(65, temperatureC = -2.0).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(82, temperatureC = -2.0).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(55, snowOverride = true).name)
        assertEquals("WeatherIcon.snowing_heavy", WeatherCodeHelper.getPrecipitationTypeIcon(82, snowOverride = true).name)
        assertEquals("WeatherIcon.weather_snowy", WeatherCodeHelper.getPrecipitationTypeIcon(null, snowOverride = true).name)
        assertEquals("WeatherIcon.rainy", WeatherCodeHelper.getPrecipitationTypeIcon(null).name)

        // Thunderstorms and hail stay storms/hail at any temperature or snow override.
        assertEquals("WeatherIcon.thunderstorm", WeatherCodeHelper.getPrecipitationTypeIcon(95).name)
        assertEquals("WeatherIcon.thunderstorm", WeatherCodeHelper.getPrecipitationTypeIcon(95, temperatureC = -5.0).name)
        assertEquals("WeatherIcon.thunderstorm", WeatherCodeHelper.getPrecipitationTypeIcon(95, snowOverride = true).name)
        assertEquals("WeatherIcon.weather_hail", WeatherCodeHelper.getPrecipitationTypeIcon(96).name)
        assertEquals("WeatherIcon.weather_hail", WeatherCodeHelper.getPrecipitationTypeIcon(99, temperatureC = -5.0).name)
        assertEquals("WeatherIcon.weather_hail", WeatherCodeHelper.getPrecipitationTypeIcon(96, snowOverride = true).name)

        // Freezing drizzle/rain use the mixed glyph regardless of the snow branch.
        assertEquals("WeatherIcon.weather_mix", WeatherCodeHelper.getPrecipitationTypeIcon(57, snowOverride = true).name)
        assertEquals("WeatherIcon.weather_mix", WeatherCodeHelper.getPrecipitationTypeIcon(67, temperatureC = -3.0).name)

        // Cold-phase normalization aligns the condition glyph with the precipitation glyph.
        assertEquals(71, WeatherCodeHelper.normalizePrecipitationCode(51, -2.0))
        assertEquals(73, WeatherCodeHelper.normalizePrecipitationCode(53, -2.0))
        assertEquals(75, WeatherCodeHelper.normalizePrecipitationCode(55, -2.0))
        assertEquals(71, WeatherCodeHelper.normalizePrecipitationCode(61, -2.0))
        assertEquals(73, WeatherCodeHelper.normalizePrecipitationCode(81, -2.0))
        assertEquals(75, WeatherCodeHelper.normalizePrecipitationCode(82, -2.0))
        assertEquals(65, WeatherCodeHelper.normalizePrecipitationCode(75, 5.0))
        assertEquals(95, WeatherCodeHelper.normalizePrecipitationCode(95, -5.0))
        assertEquals(99, WeatherCodeHelper.normalizePrecipitationCode(99, -5.0))
    }

    @Test
    fun stormsAndHailAreNotClassifiedAsSnow() {
        for (code in listOf(95, 96, 99)) {
            assertTrue(!WeatherCodeHelper.isSnowOrIcePrecipitation(code))
            assertTrue(!WeatherCodeHelper.isSnowOrIcePrecipitation(code, temperatureC = -10.0))
        }
        assertTrue(WeatherCodeHelper.isSnowOrIcePrecipitation(51, temperatureC = -2.0))
        assertTrue(WeatherCodeHelper.isSnowOrIcePrecipitation(65, temperatureC = -2.0))
        assertTrue(WeatherCodeHelper.isSnowOrIcePrecipitation(86))
    }

    @Test
    fun sharedMetricIconsComeFromOneSemanticRegistry() {
        assertSame(WeatherMetricIcons.Wind, WeatherMetricIcons.Gust)
        assertSame(WeatherMetricIcons.Snow, WeatherMetricIcons.Snowfall)
        assertSame(WeatherMetricIcons.Rain, WeatherMetricIcons.Rainfall)
        assertSame(WeatherMetricIcons.Thunderstorm, WeatherMetricIcons.Lightning)
        assertSame(WeatherMetricIcons.Sun, WeatherMetricIcons.Uv)
        assertSame(WeatherMetricIcons.HorizonSun, WeatherMetricIcons.Sunrise)
        assertSame(WeatherMetricIcons.HorizonSun, WeatherMetricIcons.Sunset)

        assertEquals("WeatherIcon.air", WeatherMetricIcons.Wind.name)
        assertEquals("WeatherIcon.weather_snowy", WeatherMetricIcons.Snow.name)
        assertEquals("WeatherIcon.rainy", WeatherMetricIcons.Rain.name)
        assertEquals("WeatherIcon.weather_mix", WeatherMetricIcons.Mix.name)
        assertEquals("WeatherIcon.thunderstorm", WeatherMetricIcons.Thunderstorm.name)
        assertEquals("WeatherIcon.weather_hail", WeatherMetricIcons.Hail.name)
        assertEquals("WeatherIcon.cloudy", WeatherMetricIcons.Cloud.name)
        assertEquals("WeatherIcon.foggy", WeatherMetricIcons.Fog.name)
        assertEquals("WeatherIcon.severe_cold", WeatherMetricIcons.WindChill.name)
        assertEquals("WeatherIcon.thermostat", WeatherMetricIcons.Temperature.name)
        assertEquals("WeatherIcon.water_drop", WeatherMetricIcons.Humidity.name)
        assertEquals("WeatherIcon.ac_unit", WeatherMetricIcons.Frost.name)
        assertEquals("WeatherIcon.clear_day", WeatherMetricIcons.Sun.name)
        assertEquals("WeatherIcon.clear_night", WeatherMetricIcons.Moon.name)
    }

    @Test
    fun sharedMetricIconsMatchConditionCoreForTheSamePhenomenon() {
        assertEquals(WeatherCodeHelper.getIcon(3, isDay = 1).name, WeatherMetricIcons.Cloud.name)
        assertEquals(WeatherCodeHelper.getIcon(45, isDay = 0).name, WeatherMetricIcons.Fog.name)
        assertEquals(WeatherCodeHelper.getIcon(63, isDay = 0).name, WeatherMetricIcons.Rain.name)
        assertEquals(WeatherCodeHelper.getIcon(75, isDay = 0).name, WeatherMetricIcons.HeavySnow.name)
        assertEquals(WeatherCodeHelper.getIcon(73, isDay = 0).name, WeatherMetricIcons.Snow.name)
        assertEquals(WeatherCodeHelper.getIcon(67, isDay = 0).name, WeatherMetricIcons.Mix.name)
        assertEquals(WeatherCodeHelper.getIcon(95, isDay = 0).name, WeatherMetricIcons.Thunderstorm.name)
        assertEquals(WeatherCodeHelper.getIcon(99, isDay = 0).name, WeatherMetricIcons.Hail.name)
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val a = relativeLuminance(foreground)
        val b = relativeLuminance(background)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun channel(component: Float): Double {
            val value = component.toDouble()
            return if (value <= 0.03928) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}
