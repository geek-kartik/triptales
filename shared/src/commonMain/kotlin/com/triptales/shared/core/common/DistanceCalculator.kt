package com.triptales.shared.core.common

import kotlin.math.*

object DistanceCalculator {
    private const val EARTH_RADIUS_KM = 6371.0

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = (lat2 - lat1) * PI / 180.0
        val dLon = (lon2 - lon1) * PI / 180.0
        val rLat1 = lat1 * PI / 180.0
        val rLat2 = lat2 * PI / 180.0

        val a = sin(dLat / 2).pow(2) + cos(rLat1) * cos(rLat2) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (EARTH_RADIUS_KM * c * 100.0).roundToInt() / 100.0
    }

    fun formatKm(distanceKm: Double?): String {
        if (distanceKm == null) return "Nearby"
        return if (distanceKm < 1.0) {
            "${(distanceKm * 1000).roundToInt()} m away"
        } else {
            val rounded = (distanceKm * 10).roundToInt() / 10.0
            "$rounded km away"
        }
    }
}
