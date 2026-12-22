package com.example

import com.example.data.remote.ApiConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class ApiConfigTest {

    @Test
    fun `weather proxy resolves blank placeholder and direct Open-Meteo to v2 worker`() {
        assertEquals(ApiConfig.WEATHER_PROXY_BASE_URL, ApiConfig.resolveWeatherProxyBaseUrl(null))
        assertEquals(ApiConfig.WEATHER_PROXY_BASE_URL, ApiConfig.resolveWeatherProxyBaseUrl(""))
        assertEquals(ApiConfig.WEATHER_PROXY_BASE_URL, ApiConfig.resolveWeatherProxyBaseUrl("OPEN_METEO_BASE_URL"))
        assertEquals(ApiConfig.WEATHER_PROXY_BASE_URL, ApiConfig.resolveWeatherProxyBaseUrl("MY_OPEN_METEO_BASE_URL"))
        assertEquals(ApiConfig.WEATHER_PROXY_BASE_URL, ApiConfig.resolveWeatherProxyBaseUrl("https://api.open-meteo.com/"))
        assertEquals(ApiConfig.WEATHER_PROXY_BASE_URL, ApiConfig.resolveWeatherProxyBaseUrl("https://api.open-meteo.com"))
        assertEquals(
            ApiConfig.WEATHER_PROXY_BASE_URL,
            ApiConfig.resolveWeatherProxyBaseUrl("https://mountain-weather-api.iranmountainweather.ir/")
        )
        // Previous built-in v2 worker hostname must also follow future default changes.
        assertEquals(
            ApiConfig.WEATHER_PROXY_BASE_URL,
            ApiConfig.resolveWeatherProxyBaseUrl("https://mountain-weather-api-v2.iranmountainweather.ir/")
        )
        assertEquals(
            ApiConfig.WEATHER_PROXY_BASE_URL,
            ApiConfig.resolveWeatherProxyBaseUrl("https://MOUNTAIN-WEATHER-API-V2.iranmountainweather.ir")
        )
    }

    @Test
    fun `weather proxy preserves an explicit custom proxy and normalizes trailing slash`() {
        assertEquals(
            "https://custom-proxy.example.com/",
            ApiConfig.resolveWeatherProxyBaseUrl("https://custom-proxy.example.com")
        )
        assertEquals(
            ApiConfig.WEATHER_PROXY_BASE_URL,
            ApiConfig.resolveWeatherProxyBaseUrl(ApiConfig.WEATHER_PROXY_BASE_URL)
        )
    }

    @Test
    fun `legacy atlas and billing defaults migrate to v2 workers`() {
        assertEquals(ApiConfig.ATLAS_SYNC_URL, ApiConfig.resolveAtlasSyncUrl(null))
        assertEquals(
            ApiConfig.ATLAS_SYNC_URL,
            ApiConfig.resolveAtlasSyncUrl("https://mountain-api.iranmountainweather.ir/")
        )
        assertEquals(ApiConfig.BILLING_BASE_URL, ApiConfig.resolveBillingUrl(null))
        assertEquals(
            ApiConfig.BILLING_BASE_URL,
            ApiConfig.resolveBillingUrl("https://ir-mountain-weather-billing.iranmountainweather.ir/")
        )
        assertEquals(
            ApiConfig.ACTIVATION_BASE_URL,
            ApiConfig.resolveActivationUrl("https://activation-codes-admin.iranmountainweather.ir/")
        )
        // Previously shipped v2 worker hostnames must keep resolving to the
        // current default when the defaults are moved to a new host in future.
        assertEquals(
            ApiConfig.ATLAS_SYNC_URL,
            ApiConfig.resolveAtlasSyncUrl("https://mountain-api-v2.iranmountainweather.ir/")
        )
        assertEquals(
            ApiConfig.ATLAS_SYNC_URL,
            ApiConfig.resolveAtlasSyncUrl("https://mountain-api-v2.iranmountainweather.ir")
        )
        assertEquals(
            ApiConfig.BILLING_BASE_URL,
            ApiConfig.resolveBillingUrl("https://ir-mountain-weather-billing-v2.iranmountainweather.ir/")
        )
        assertEquals(
            ApiConfig.ACTIVATION_BASE_URL,
            ApiConfig.resolveActivationUrl("https://activation-codes-admin-v2.iranmountainweather.ir/")
        )
    }

    @Test
    fun `explicit custom sync and billing urls are kept`() {
        assertEquals(
            "https://sync.example.com/",
            ApiConfig.resolveAtlasSyncUrl("https://sync.example.com")
        )
        assertEquals(
            "https://billing.example.com/",
            ApiConfig.resolveBillingUrl("https://billing.example.com/")
        )
    }

    @Test
    fun `activation url builder joins base and path with one slash`() {
        assertEquals(
            "${ApiConfig.ACTIVATION_BASE_URL}api/verify",
            ApiConfig.activationUrl("api/verify")
        )
        assertEquals(
            "${ApiConfig.ACTIVATION_BASE_URL}api/verify",
            ApiConfig.activationUrl("/api/verify")
        )
        assertEquals(
            "${ApiConfig.ACTIVATION_BASE_URL}api/tickets/abc123",
            ApiConfig.activationUrl("api/tickets/abc123")
        )
    }
}
