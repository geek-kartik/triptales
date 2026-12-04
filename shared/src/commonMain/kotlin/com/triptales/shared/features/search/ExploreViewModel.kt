package com.triptales.shared.features.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.InterestCatalog
import com.triptales.shared.domain.models.Place
import com.triptales.shared.domain.models.Post
import com.triptales.shared.domain.repositories.DiscoveryProvider
import com.triptales.shared.domain.repositories.PlaceRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ExploreUiState(
    val query: String = "",
    val selectedCategory: String? = null,
    val places: List<Place> = emptyList(),
    val posts: List<Post> = emptyList(),
    val popularCategories: List<String> = InterestCatalog.allCategories.take(6),
    val searchHistory: List<String> = emptyList(),
    val isLoading: Boolean = true,
    val isMapView: Boolean = false,
    val isDemoSource: Boolean = true,
    val providerLabel: String = "",
    val errorMessage: String? = null,
    val currentLocation: GeoPoint = GeoPoint(37.7749, -122.4194)
)

@OptIn(FlowPreview::class)
class ExploreViewModel(
    private val discoveryProvider: DiscoveryProvider,
    private val placeRepository: PlaceRepository,
    private val locationService: LocationService,
    val appConfig: AppConfig
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val _uiState = MutableStateFlow(
        ExploreUiState(
            providerLabel = discoveryProvider.providerName,
            currentLocation = locationService.locationState.value.point
        )
    )
    val uiState: StateFlow<ExploreUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            placeRepository.observeSearchHistory().collect { history ->
                _uiState.update { it.copy(searchHistory = history) }
            }
        }
        viewModelScope.launch {
            locationService.locationState.collect { snap ->
                _uiState.update { it.copy(currentLocation = snap.point) }
            }
        }
        viewModelScope.launch {
            queryFlow
                .debounce(350)
                .distinctUntilChanged()
                .collect { q ->
                    executeSearch(q, _uiState.value.selectedCategory)
                }
        }
    }

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        queryFlow.value = newQuery
    }

    fun submitQuery(query: String) {
        val clean = query.trim()
        if (clean.isNotEmpty()) {
            viewModelScope.launch { placeRepository.recordSearchQuery(clean) }
        }
        _uiState.update { it.copy(query = query) }
        queryFlow.value = query
        viewModelScope.launch { executeSearch(query, _uiState.value.selectedCategory) }
    }

    fun selectCategory(category: String?) {
        _uiState.update { it.copy(selectedCategory = category) }
        viewModelScope.launch { executeSearch(_uiState.value.query, category) }
    }

    fun toggleMapView() {
        _uiState.update { it.copy(isMapView = !it.isMapView) }
    }

    fun clearHistory() {
        viewModelScope.launch { placeRepository.clearSearchHistory() }
    }

    fun refresh() {
        viewModelScope.launch { executeSearch(_uiState.value.query, _uiState.value.selectedCategory) }
    }

    private suspend fun executeSearch(query: String, category: String?) {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        val loc = _uiState.value.currentLocation
        runCatching {
            if (query.isBlank()) {
                val nearbyEnv = discoveryProvider.discoverNearbyPlaces(loc.latitude, loc.longitude, 30.0, category)
                val searchEnv = discoveryProvider.search("", category, loc.latitude, loc.longitude)
                _uiState.update {
                    it.copy(
                        places = nearbyEnv.value,
                        posts = searchEnv.value.posts,
                        isLoading = false,
                        isDemoSource = nearbyEnv.isDemoFallback
                    )
                }
            } else {
                val env = discoveryProvider.search(query, category, loc.latitude, loc.longitude)
                _uiState.update {
                    it.copy(
                        places = env.value.places,
                        posts = env.value.posts,
                        isLoading = false,
                        isDemoSource = env.isDemoFallback
                    )
                }
            }
        }.onFailure { err ->
            _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Search failed") }
        }
    }
}

data class PlaceDetailsUiState(
    val place: Place? = null,
    val stories: List<Post> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null
)

class PlaceDetailsViewModel(
    private val placeRepository: PlaceRepository,
    private val locationService: LocationService
) : ViewModel() {
    private val _uiState = MutableStateFlow(PlaceDetailsUiState())
    val uiState: StateFlow<PlaceDetailsUiState> = _uiState.asStateFlow()

    fun load(placeId: String) {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        val loc = locationService.locationState.value.point
        viewModelScope.launch {
            runCatching {
                val place = placeRepository.getPlaceDetails(placeId, loc.latitude, loc.longitude).value
                val stories = placeRepository.getStoriesForPlace(placeId, loc.latitude, loc.longitude).value
                _uiState.update { it.copy(place = place, stories = stories, isLoading = false) }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Unable to load place") }
            }
        }
    }
}
