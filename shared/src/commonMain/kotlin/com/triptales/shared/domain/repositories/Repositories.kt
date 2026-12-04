package com.triptales.shared.domain.repositories

import com.triptales.shared.domain.models.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class DataEnvelope<T>(
    val value: T,
    val isDemoFallback: Boolean = false,
    val syncStatus: SyncStatus = SyncStatus.SYNCED,
    val message: String? = null
)

interface DiscoveryProvider {
    val providerName: String
    suspend fun discoverNearbyPlaces(lat: Double, lng: Double, radiusKm: Double, category: String?): DataEnvelope<List<Place>>
    suspend fun search(query: String, category: String?, lat: Double, lng: Double): DataEnvelope<SearchResultBundle>
}

interface GeocodingProvider {
    val providerName: String
    suspend fun geocode(query: String): DataEnvelope<List<GeocodeSuggestion>>
}

interface AuthRepository {
    val currentUser: StateFlow<UserProfile?>
    val authToken: StateFlow<String?>
    val isDemoMode: StateFlow<Boolean>
    suspend fun demoLogin(username: String = "alex_explorer"): Result<UserProfile>
    suspend fun restoreOrAutoDemoLogin(): UserProfile
    suspend fun logout()
}

interface FeedRepository {
    fun observeCachedFeed(): Flow<List<Post>>
    suspend fun loadFeed(
        filter: FeedFilter,
        lat: Double,
        lng: Double,
        radiusKm: Double,
        category: String?,
        page: Int,
        pageSize: Int
    ): DataEnvelope<Pair<List<Post>, Boolean>>

    suspend fun getPostDetails(postId: String, lat: Double, lng: Double): DataEnvelope<Post>
    suspend fun toggleLike(postId: String): Result<Post>
    suspend fun toggleBookmark(postId: String): Result<Boolean>
    suspend fun createPost(draft: PostDraft, uploadedImageUrls: List<String>): Result<Post>
    suspend fun updatePost(postId: String, draft: PostDraft, uploadedImageUrls: List<String>): Result<Post>
    suspend fun deletePost(postId: String): Result<Unit>
    suspend fun uploadImage(image: PickedImage): Result<String>
    suspend fun saveDraft(draft: PostDraft)
    suspend fun loadDraft(): PostDraft?
    suspend fun clearDraft()
    suspend fun retryPendingSync(): Int
}

interface PlaceRepository {
    suspend fun getPlaceDetails(placeId: String, lat: Double, lng: Double): DataEnvelope<Place>
    suspend fun getStoriesForPlace(placeId: String, lat: Double, lng: Double): DataEnvelope<List<Post>>
    fun observeSearchHistory(): Flow<List<String>>
    suspend fun recordSearchQuery(query: String)
    suspend fun clearSearchHistory()
}

interface ReviewRepository {
    suspend fun getReviews(postId: String): DataEnvelope<List<Review>>
    suspend fun addReview(postId: String, placeId: String?, rating: Int, comment: String): Result<Review>
    suspend fun editReview(postId: String, reviewId: String, rating: Int, comment: String): Result<Review>
    suspend fun deleteReview(postId: String, reviewId: String): Result<Unit>
}

interface BookmarkRepository {
    fun observeBookmarks(): Flow<List<Pair<Post, SyncStatus>>>
    suspend fun refreshBookmarks(lat: Double, lng: Double): DataEnvelope<List<Post>>
    suspend fun toggleBookmark(post: Post): Result<Boolean>
}

interface ProfileRepository {
    fun observeSettings(): Flow<UserSettings>
    suspend fun refreshProfile(): Result<UserProfile>
    suspend fun updateProfile(name: String, bio: String, homeCity: String): Result<UserProfile>
    suspend fun updateInterests(interests: List<String>): Result<UserProfile>
    suspend fun updateSettings(settings: UserSettings): Result<UserSettings>
    suspend fun requestAccountDeletion(): Result<String>
    suspend fun getRecommendations(lat: Double, lng: Double, radiusKm: Double): DataEnvelope<RecommendationsBundle>
}

interface ReportRepository {
    suspend fun submitReport(submission: ReportSubmission): Result<ReportRecord>
    suspend fun getMyReports(): DataEnvelope<List<ReportRecord>>
    suspend fun hidePostLocally(postId: String)
    suspend fun blockUserLocally(userId: String)
}
