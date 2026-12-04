package com.triptales.shared.data.repositories

import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.common.DistanceCalculator
import com.triptales.shared.core.network.TripTalesApiClient
import com.triptales.shared.data.local.LocalCacheDataSource
import com.triptales.shared.data.local.LocalSeedData
import com.triptales.shared.data.mappers.toDomain
import com.triptales.shared.domain.models.*
import com.triptales.shared.domain.repositories.*
import kotlinx.coroutines.flow.Flow

class LocalDemoDiscoveryProvider(
    private val cache: LocalCacheDataSource
) : DiscoveryProvider {
    override val providerName: String = "Local Demo Seed Provider"

    override suspend fun discoverNearbyPlaces(
        lat: Double,
        lng: Double,
        radiusKm: Double,
        category: String?
    ): DataEnvelope<List<Place>> {
        cache.seedIfEmpty()
        val places = cache.getPlaces().ifEmpty { LocalSeedData.places }
            .filter { category.isNullOrBlank() || it.category.equals(category, ignoreCase = true) }
            .map { it.copy(distanceKm = DistanceCalculator.haversineKm(lat, lng, it.latitude, it.longitude)) }
            .sortedBy { it.distanceKm }
        return DataEnvelope(places, isDemoFallback = true, syncStatus = SyncStatus.LOCAL_ONLY_DEMO)
    }

    override suspend fun search(
        query: String,
        category: String?,
        lat: Double,
        lng: Double
    ): DataEnvelope<SearchResultBundle> {
        cache.seedIfEmpty()
        val q = query.trim().lowercase()
        val places = cache.getPlaces().ifEmpty { LocalSeedData.places }
            .filter {
                (category.isNullOrBlank() || it.category.equals(category, ignoreCase = true)) &&
                    (q.isEmpty() || it.name.lowercase().contains(q) || it.description.lowercase().contains(q) || it.category.lowercase().contains(q))
            }
            .map { it.copy(distanceKm = DistanceCalculator.haversineKm(lat, lng, it.latitude, it.longitude)) }
        val posts = cache.getCachedPosts().ifEmpty { LocalSeedData.posts }
            .filter {
                (category.isNullOrBlank() || it.category.equals(category, ignoreCase = true)) &&
                    (q.isEmpty() || it.title.lowercase().contains(q) || it.story.lowercase().contains(q) || it.locationName.lowercase().contains(q))
            }
            .map { it.copy(distanceKm = DistanceCalculator.haversineKm(lat, lng, it.latitude, it.longitude)) }
        val cats = InterestCatalog.allCategories.filter { q.isEmpty() || it.lowercase().contains(q) }
        return DataEnvelope(
            SearchResultBundle(query, places, posts, cats, "DEMO"),
            isDemoFallback = true,
            syncStatus = SyncStatus.LOCAL_ONLY_DEMO
        )
    }
}

class ConfigurableDiscoveryProvider(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource,
    private val demoFallback: LocalDemoDiscoveryProvider,
    private val config: AppConfig
) : DiscoveryProvider {
    override val providerName: String
        get() = if (config.enableExternalOsm) "Backend + OSM Overpass" else "Backend + Demo Places"

    override suspend fun discoverNearbyPlaces(
        lat: Double,
        lng: Double,
        radiusKm: Double,
        category: String?
    ): DataEnvelope<List<Place>> {
        return runCatching {
            val places = api.getNearbyPlaces(lat, lng, radiusKm, category).map { it.toDomain() }
            cache.savePlaces(places)
            DataEnvelope(places, isDemoFallback = !config.enableExternalOsm, syncStatus = SyncStatus.SYNCED)
        }.getOrElse {
            demoFallback.discoverNearbyPlaces(lat, lng, radiusKm, category)
        }
    }

    override suspend fun search(
        query: String,
        category: String?,
        lat: Double,
        lng: Double
    ): DataEnvelope<SearchResultBundle> {
        return runCatching {
            val dto = api.search(query, category, lat, lng)
            val bundle = SearchResultBundle(
                query = dto.query,
                places = dto.places.map { it.toDomain() },
                posts = dto.posts.map { it.toDomain() },
                categories = dto.categories,
                source = dto.source
            )
            cache.savePlaces(bundle.places)
            cache.savePosts(bundle.posts)
            DataEnvelope(bundle, isDemoFallback = dto.source == "DEMO", syncStatus = SyncStatus.SYNCED)
        }.getOrElse {
            demoFallback.search(query, category, lat, lng)
        }
    }
}

class ConfigurableGeocodingProvider(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource,
    private val config: AppConfig
) : GeocodingProvider {
    override val providerName: String
        get() = if (config.enableExternalOsm) "Photon OSM Geocoder" else "Local Demo Geocoder"

    override suspend fun geocode(query: String): DataEnvelope<List<GeocodeSuggestion>> {
        val q = query.trim()
        if (q.length < 2) return DataEnvelope(emptyList(), isDemoFallback = true)
        return runCatching {
            val list = api.geocode(q).map { it.toDomain() }
            DataEnvelope(list, isDemoFallback = list.all { it.source == "DEMO" })
        }.getOrElse {
            val local = cache.getPlaces().ifEmpty { LocalSeedData.places }
                .filter { it.name.contains(q, ignoreCase = true) || it.address.contains(q, ignoreCase = true) }
                .map { GeocodeSuggestion(it.name, it.address, it.latitude, it.longitude, "DEMO") }
                .ifEmpty {
                    listOf(GeocodeSuggestion(q, "$q (Demo Bay Area)", 37.7749, -122.4194, "DEMO"))
                }
            DataEnvelope(local, isDemoFallback = true, syncStatus = SyncStatus.LOCAL_ONLY_DEMO)
        }
    }
}

class PlaceRepositoryImpl(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource
) : PlaceRepository {
    override suspend fun getPlaceDetails(placeId: String, lat: Double, lng: Double): DataEnvelope<Place> {
        return runCatching {
            val p = api.getPlace(placeId, lat, lng).toDomain()
            cache.savePlace(p)
            DataEnvelope(p, isDemoFallback = p.source == "DEMO")
        }.getOrElse {
            val local = cache.getPlaces().firstOrNull { it.id == placeId }
                ?: LocalSeedData.places.firstOrNull { it.id == placeId }
                ?: error("Place not found")
            DataEnvelope(
                local.copy(distanceKm = DistanceCalculator.haversineKm(lat, lng, local.latitude, local.longitude)),
                isDemoFallback = true,
                syncStatus = SyncStatus.LOCAL_ONLY_DEMO
            )
        }
    }

    override suspend fun getStoriesForPlace(placeId: String, lat: Double, lng: Double): DataEnvelope<List<Post>> {
        return runCatching {
            val list = api.getPlacePosts(placeId, lat, lng).map { it.toDomain() }
            cache.savePosts(list)
            DataEnvelope(list, isDemoFallback = false)
        }.getOrElse {
            val local = cache.getCachedPosts().ifEmpty { LocalSeedData.posts }.filter { it.placeId == placeId }
            DataEnvelope(local, isDemoFallback = true, syncStatus = SyncStatus.LOCAL_ONLY_DEMO)
        }
    }

    override fun observeSearchHistory(): Flow<List<String>> = cache.observeSearchHistory()
    override suspend fun recordSearchQuery(query: String) = cache.addSearchHistory(query)
    override suspend fun clearSearchHistory() = cache.clearSearchHistory()
}
