package com.example.ui.util

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Single source of truth for every weather metric glyph used across the app.
 *
 * Each semantic category maps to exactly one glyph so identical metrics (for
 * example wind speed, wind gusts, precipitation probability, UV, wind chill,
 * humidity or cloud cover) never render with different legacy Material icons
 * in different cards. All glyphs come from [WeatherIconVectors], the same
 * day/night-aware core used by [WeatherCodeHelper.getIcon].
 */
object WeatherMetricIcons {
    // Sky conditions
    val Sun: ImageVector = WeatherIconVectors.get("clear_day")
    val Moon: ImageVector = WeatherIconVectors.get("clear_night")
    val HorizonSun: ImageVector = WeatherIconVectors.get("wb_twilight")
    val Cloud: ImageVector = WeatherIconVectors.get("cloudy")
    val Fog: ImageVector = WeatherIconVectors.get("foggy")
    val Rain: ImageVector = WeatherIconVectors.get("rainy")
    val LightRain: ImageVector = WeatherIconVectors.get("rainy_light")
    val HeavyRain: ImageVector = WeatherIconVectors.get("rainy_heavy")
    val Snow: ImageVector = WeatherIconVectors.get("weather_snowy")
    val HeavySnow: ImageVector = WeatherIconVectors.get("snowing_heavy")
    val Mix: ImageVector = WeatherIconVectors.get("weather_mix")
    val Thunderstorm: ImageVector = WeatherIconVectors.get("thunderstorm")
    val Hail: ImageVector = WeatherIconVectors.get("weather_hail")

    // Shared atmospheric metrics
    val Wind: ImageVector = WeatherIconVectors.get("air")
    val Gust: ImageVector = Wind
    val WindDirection: ImageVector = WeatherIconVectors.get("navigation")
    val WindChill: ImageVector = WeatherIconVectors.get("severe_cold")
    val Temperature: ImageVector = WeatherIconVectors.get("thermostat")
    val Humidity: ImageVector = WeatherIconVectors.get("water_drop")
    val Pressure: ImageVector = WeatherIconVectors.get("speed")
    val Frost: ImageVector = WeatherIconVectors.get("ac_unit")
    val Oxygen: ImageVector = WeatherIconVectors.get("pulmonology")
    val RapidChange: ImageVector = WeatherIconVectors.get("bolt")
    val Nowcast: ImageVector = WeatherIconVectors.get("radar")

    // Semantic aliases used by multiple cards
    val Lightning: ImageVector = Thunderstorm
    val Snowfall: ImageVector = Snow
    val Rainfall: ImageVector = Rain
    val Uv: ImageVector = Sun
    val Sunrise: ImageVector = HorizonSun
    val Sunset: ImageVector = HorizonSun
}
