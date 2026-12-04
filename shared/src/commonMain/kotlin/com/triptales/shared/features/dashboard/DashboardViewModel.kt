package com.triptales.shared.features.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.domain.models.FeedFilter
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.Post
import com.triptales.shared.domain.repositories.FeedRepository
import com.triptales.shared.domain.repositories.ProfileRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class DashboardUiState(
    val posts: List<Post> = emptyList(),
    val selectedFilter: FeedFilter = FeedFilter.NEARBY,
    val selectedCategory: String? = null,
    val isMapMode: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val page: Int = 1,
    val isDemoMode: Boolean = false,
    val statusBanner: String? = null,
    val errorMessage: String? = null,
    val currentLocation: GeoPoint = GeoPoint(37.7749, -122.4194),
    val discoveryRadiusKm: Double = 25.0
)

class DashboardViewModel(
    private val feedRepository: FeedRepository,
    private val profileRepository: ProfileRepository,
    private val locationService: LocationService,
    val appConfig: AppConfig
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        DashboardUiState(currentLocation = locationService.locationState.value.point)
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            feedRepository.observeCachedFeed().collect { cached ->
                if (cached.isNotEmpty() && _uiState.value.posts.isEmpty()) {
                    _uiState.update { it.copy(posts = cached, isLoading = false) }
                }
            }
        }
        viewModelScope.launch {
            profileRepository.observeSettings().collect { settings ->
                _uiState.update { it.copy(discoveryRadiusKm = settings.discoveryRadiusKm) }
            }
        }
        viewModelScope.launch {
            locationService.locationState.collect { snap ->
                _uiState.update { it.copy(currentLocation = snap.point) }
            }
        }
        loadFeed(reset = true)
    }

    fun selectFilter(filter: FeedFilter) {
        if (_uiState.value.selectedFilter == filter) return
        _uiState.update { it.copy(selectedFilter = filter) }
        loadFeed(reset = true)
    }

    fun selectCategory(category: String?) {
        _uiState.update { it.copy(selectedCategory = category) }
        loadFeed(reset = true)
    }

    fun toggleMapMode() {
        _uiState.update { it.copy(isMapMode = !it.isMapMode) }
    }

    fun refresh() {
        _uiState.update { it.copy(isRefreshing = true) }
        viewModelScope.launch {
            feedRepository.retryPendingSync()
            loadFeedInternal(reset = true)
        }
    }

    fun loadMore() {
        val st = _uiState.value
        if (st.isLoadingMore || !st.hasMore) return
        _uiState.update { it.copy(isLoadingMore = true) }
        viewModelScope.launch {
            loadFeedInternal(reset = false)
        }
    }

    fun loadFeed(reset: Boolean = true) {
        _uiState.update { it.copy(isLoading = reset, errorMessage = null) }
        viewModelScope.launch {
            loadFeedInternal(reset = reset)
        }
    }

    private suspend fun loadFeedInternal(reset: Boolean) {
        val st = _uiState.value
        val nextPage = if (reset) 1 else st.page + 1
        runCatching {
            val env = feedRepository.loadFeed(
                filter = st.selectedFilter,
                lat = st.currentLocation.latitude,
                lng = st.currentLocation.longitude,
                radiusKm = st.discoveryRadiusKm,
                category = st.selectedCategory,
                page = nextPage,
                pageSize = 6
            )
             val (items, hasMore) = env.value
             val merged = if (reset) items else (st.posts + items).distinctBy { it.id }
            _uiState.update {
                it.copy(
                    posts = merged,
                    page = nextPage,
                    hasMore = hasMore,
                    isLoading = false,
                    isRefreshing = false,
                    isLoadingMore = false,
                    isDemoMode = env.isDemoFallback,
                    statusBanner = env.message,
                    errorMessage = null
                )
            }
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isRefreshing = false,
                    isLoadingMore = false,
                    errorMessage = err.message ?: "Unable to load feed."
                )
            }
        }
    }

    fun toggleLike(postId: String) {
        val current = _uiState.value.posts.firstOrNull { it.id == postId } ?: return
        val nextLiked = !current.isLiked
        _uiState.update { st ->
            st.copy(posts = st.posts.map {
                if (it.id == postId) {
                    it.copy(
                        isLiked = nextLiked,
                        likesCount = (it.likesCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
                    )
                } else it
            })
        }
        viewModelScope.launch {
            feedRepository.toggleLike(postId)
                .onSuccess { updated ->
                    _uiState.update { st ->
                        st.copy(posts = st.posts.map { if (it.id == postId) updated else it })
                    }
                }
                .onFailure { err ->
                    _uiState.update { st ->
                        st.copy(
                            posts = st.posts.map { if (it.id == postId) current else it },
                            errorMessage = err.message ?: "Failed to update like"
                        )
                    }
                }
        }
    }

    fun toggleBookmark(postId: String) {
        val current = _uiState.value.posts.firstOrNull { it.id == postId } ?: return
        val nextSaved = !current.isBookmarked
        _uiState.update { st ->
            st.copy(posts = st.posts.map { if (it.id == postId) it.copy(isBookmarked = nextSaved) else it })
        }
        viewModelScope.launch {
            feedRepository.toggleBookmark(postId)
                .onSuccess { bookmarked ->
                    _uiState.update { st ->
                        st.copy(posts = st.posts.map { if (it.id == postId) it.copy(isBookmarked = bookmarked) else it })
                    }
                }
                .onFailure { err ->
                    _uiState.update { st ->
                        st.copy(
                            posts = st.posts.map { if (it.id == postId) current else it },
                            errorMessage = err.message ?: "Failed to update save"
                        )
                    }
                }
        }
    }
}
