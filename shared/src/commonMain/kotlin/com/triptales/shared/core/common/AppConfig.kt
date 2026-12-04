package com.triptales.shared.core.common

enum class EnvironmentMode {
    DEMO,
    DEV,
    PROD
}

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK
}

data class AppConfig(
    val environment: EnvironmentMode = EnvironmentMode.DEV,
    val baseUrl: String = defaultPlatformBaseUrl(),
    val mapStyleUrl: String = "https://tiles.openfreemap.org/styles/liberty",
    val mapAttribution: String = "© OpenStreetMap contributors • OpenFreeMap",
    val enableExternalOsm: Boolean = false,
    val overpassEndpoint: String = "https://overpass-api.de/api/interpreter",
    val photonEndpoint: String = "https://photon.komoot.io/api",
    val defaultLat: Double = 37.7749,
    val defaultLng: Double = -122.4194,
    val requestTimeoutMs: Long = 10_000L
)

expect fun defaultPlatformBaseUrl(): String
