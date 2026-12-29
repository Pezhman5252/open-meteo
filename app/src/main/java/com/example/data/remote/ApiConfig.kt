package com.example.data.remote

/**
 * Single source of truth for every backend endpoint used by the app.
 *
 * Release builds talk to the v2 Cloudflare Worker hostnames so the already
 * published v1 clients keep working on the old hostnames without interference.
 */
object ApiConfig {
    const val WEATHER_PROXY_BASE_URL = "https://mountain-weather-api-v2.iranmountainweather.ir/"
    const val ATLAS_SYNC_URL = "https://mountain-api-v2.iranmountainweather.ir/"
    const val BILLING_BASE_URL = "https://ir-mountain-weather-billing-v2.iranmountainweather.ir/"
    const val ACTIVATION_BASE_URL = "https://activation-codes-admin-v2.iranmountainweather.ir/"
    const val DIRECT_OPEN_METEO_BASE_URL = "https://api.open-meteo.com/"

    /**
     * Every hostname that has shipped as a built-in default for a backend.
     * Any saved URL pointing at one of these is rewritten to the current
     * default below, so changing a default (for example moving from the v2
     * Cloudflare Workers to an Express host) automatically migrates settings
     * saved by older releases.
     *
     * When a default constant above changes, add the previous host here too.
     */
    private val WEATHER_PROXY_MANAGED_HOSTS = listOf(
        "mountain-weather-api.iranmountainweather.ir",
        "mountain-weather-api-v2.iranmountainweather.ir"
    )
    private val ATLAS_MANAGED_HOSTS = listOf(
        "mountain-api.iranmountainweather.ir",
        "mountain-api-v2.iranmountainweather.ir"
    )
    private val BILLING_MANAGED_HOSTS = listOf(
        "ir-mountain-weather-billing.iranmountainweather.ir",
        "ir-mountain-weather-billing-v2.iranmountainweather.ir"
    )
    private val ACTIVATION_MANAGED_HOSTS = listOf(
        "activation-codes-admin.iranmountainweather.ir",
        "activation-codes-admin-v2.iranmountainweather.ir"
    )

    /**
     * Resolves the weather proxy base URL.
     *
     * The primary request must always go through the configured proxy. Direct
     * Open-Meteo is reserved for the repository's failover path only, so an
     * unset placeholder, a direct Open-Meteo URL, or a previous built-in
     * Worker hostname all resolve to the current proxy default.
     */
    fun resolveWeatherProxyBaseUrl(rawConfig: String?): String {
        val trimmed = rawConfig?.trim().orEmpty()
        if (trimmed.isBlank() || trimmed == "OPEN_METEO_BASE_URL" || trimmed.contains("MY_")) {
            return WEATHER_PROXY_BASE_URL
        }
        val normalized = ensureTrailingSlash(trimmed)
        if (normalized.equals(DIRECT_OPEN_METEO_BASE_URL, ignoreCase = true) ||
            isManagedUrl(normalized, WEATHER_PROXY_MANAGED_HOSTS)
        ) {
            return WEATHER_PROXY_BASE_URL
        }
        return normalized
    }

    fun resolveAtlasSyncUrl(rawUrl: String?): String =
        resolveManagedWorkerUrl(rawUrl, ATLAS_SYNC_URL, ATLAS_MANAGED_HOSTS)

    fun resolveBillingUrl(rawUrl: String?): String =
        resolveManagedWorkerUrl(rawUrl, BILLING_BASE_URL, BILLING_MANAGED_HOSTS)

    fun resolveActivationUrl(rawUrl: String?): String =
        resolveManagedWorkerUrl(rawUrl, ACTIVATION_BASE_URL, ACTIVATION_MANAGED_HOSTS)

    fun activationUrl(path: String): String = ACTIVATION_BASE_URL + path.trimStart('/')

    private fun resolveManagedWorkerUrl(
        rawUrl: String?,
        defaultUrl: String,
        managedHosts: List<String>
    ): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isBlank()) return defaultUrl
        val normalized = ensureTrailingSlash(trimmed)
        if (isManagedUrl(normalized, managedHosts)) return defaultUrl
        return normalized
    }

    private fun isManagedUrl(normalizedUrl: String, managedHosts: List<String>): Boolean =
        managedHosts.any { normalizedUrl.contains(it, ignoreCase = true) }

    private fun ensureTrailingSlash(url: String): String =
        if (url.endsWith("/")) url else "$url/"
}
