package com.triptales.server.services

import com.triptales.server.api.GeocodeResultDto
import com.triptales.server.api.PlaceDto
import com.triptales.server.config.ServerConfig
import com.triptales.server.repositories.GeoMath
import com.triptales.server.repositories.TripTalesStore
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

class OsmProviderService(
    private val config: ServerConfig,
    private val store: TripTalesStore
) {
    private val client = HttpClient(CIO) {
        engine { requestTimeout = 6_000 }
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val throttleMutex = Mutex()
    private var lastExternalCallMs: Long = 0L

    private data class CacheEntry<T>(val value: T, val expiresAtMs: Long)
    private val placesCache = ConcurrentHashMap<String, CacheEntry<List<PlaceDto>>>()
    private val geocodeCache = ConcurrentHashMap<String, CacheEntry<List<GeocodeResultDto>>>()

    suspend fun discoverNearbyPlaces(lat: Double, lng: Double, radiusKm: Double, category: String?): List<PlaceDto> {
        val local = store.getNearbyPlaces(lat, lng, radiusKm, category)
        if (!config.enableExternalOsm) return local

        val key = "${(lat * 100).toInt()}_${(lng * 100).toInt()}_${radiusKm.toInt()}_${category.orEmpty()}"
        val now = System.currentTimeMillis()
        placesCache[key]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            return (local + cached.value).distinctBy { it.name.lowercase() }
        }

        val fetched = runCatching {
            throttle()
            val radiusMeters = (radiusKm * 1000).toInt().coerceIn(500, 10_000)
            val query = "[out:json][timeout:6];node(around:$radiusMeters,$lat,$lng)[tourism];out 12;"
            val text = client.post(config.overpassUrl) {
                contentType(ContentType.Text.Plain)
                setBody(query)
            }.bodyAsText()
            parseOverpassNodes(text, lat, lng)
        }.getOrElse { emptyList() }

        if (fetched.isNotEmpty()) {
            placesCache[key] = CacheEntry(fetched, now + 600_000L)
        }
        return (local + fetched).distinctBy { it.name.lowercase() }
    }

    suspend fun geocode(query: String): List<GeocodeResultDto> {
        val q = query.trim()
        if (q.length < 2) return emptyList()

        val cacheKey = q.lowercase()
        val now = System.currentTimeMillis()
        geocodeCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { return it.value }

        val localMatches = store.getNearbyPlaces(37.7749, -122.4194, 1000.0, null)
            .filter { it.name.contains(q, ignoreCase = true) || it.address.contains(q, ignoreCase = true) }
            .map {
                GeocodeResultDto(
                    name = it.name,
                    displayAddress = it.address,
                    latitude = it.latitude,
                    longitude = it.longitude,
                    source = "DEMO"
                )
            }

        if (!config.enableExternalOsm) {
            return localMatches.ifEmpty {
                listOf(
                    GeocodeResultDto(
                        name = q,
                        displayAddress = "$q (Demo Location — San Francisco Bay Area)",
                        latitude = 37.7749,
                        longitude = -122.4194,
                        source = "DEMO"
                    )
                )
            }
        }

        val remote = runCatching {
            throttle()
            val text = client.get(config.photonUrl) {
                parameter("q", q)
                parameter("limit", 5)
            }.bodyAsText()
            parsePhotonFeatures(text)
        }.getOrElse { emptyList() }

        val merged = (remote + localMatches).ifEmpty {
            listOf(GeocodeResultDto(q, "$q (Fallback Demo)", 37.7749, -122.4194, "DEMO"))
        }
        geocodeCache[cacheKey] = CacheEntry(merged, now + 600_000L)
        return merged
    }

    private suspend fun throttle() {
        throttleMutex.withLock {
            val elapsed = System.currentTimeMillis() - lastExternalCallMs
            if (elapsed < 1500L) {
                kotlinx.coroutines.delay(1500L - elapsed)
            }
            lastExternalCallMs = System.currentTimeMillis()
        }
    }

    private fun parseOverpassNodes(rawJson: String, userLat: Double, userLng: Double): List<PlaceDto> {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val elements = root["elements"]?.jsonArray ?: return emptyList()
        return elements.mapNotNull { el ->
            val obj = el.jsonObject
            val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val lat = obj["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lon = obj["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val tags = obj["tags"]?.jsonObject ?: return@mapNotNull null
            val name = tags["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val tourism = tags["tourism"]?.jsonPrimitive?.content ?: "Culture"
            PlaceDto(
                id = "osm-$id",
                name = name,
                category = tourism.replaceFirstChar { it.uppercase() },
                description = tags["description"]?.jsonPrimitive?.content ?: "OpenStreetMap point of interest",
                address = tags["addr:street"]?.jsonPrimitive?.content ?: "OpenStreetMap POI",
                latitude = lat,
                longitude = lon,
                source = "OSM",
                distanceKm = GeoMath.haversineKm(userLat, userLng, lat, lon)
            )
        }
    }

    private fun parsePhotonFeatures(rawJson: String): List<GeocodeResultDto> {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val features = root["features"]?.jsonArray ?: return emptyList()
        return features.mapNotNull { feat ->
            val obj = feat.jsonObject
            val coords = obj["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return@mapNotNull null
            val lon = coords.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lat = coords.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val props = obj["properties"]?.jsonObject ?: return@mapNotNull null
            val name = props["name"]?.jsonPrimitive?.content ?: props["city"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val city = props["city"]?.jsonPrimitive?.content.orEmpty()
            val country = props["country"]?.jsonPrimitive?.content.orEmpty()
            val address = listOf(name, city, country).filter { it.isNotBlank() }.joinToString(", ")
            GeocodeResultDto(
                name = name,
                displayAddress = address,
                latitude = lat,
                longitude = lon,
                source = "PHOTON_OSM"
            )
        }
    }
}
