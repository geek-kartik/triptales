package com.triptales.shared.domain.models

import com.triptales.shared.core.common.ThemePreference
import kotlinx.serialization.Serializable

enum class FeedFilter(val apiValue: String, val label: String) {
    NEARBY("nearby", "Nearby"),
    RECENT("recent", "Recent"),
    TRENDING("trending", "Trending")
}

enum class SyncStatus {
    SYNCED,
    PENDING_SYNC,
    LOCAL_ONLY_DEMO,
    SYNC_FAILED
}

enum class ReportReason(val code: String, val label: String) {
    OFFENSIVE_CONTENT("OFFENSIVE_CONTENT", "Offensive content"),
    HARASSMENT("HARASSMENT", "Harassment"),
    DANGEROUS_LOCATION("DANGEROUS_LOCATION", "Dangerous/unsafe location"),
    SPAM("SPAM", "Spam"),
    MISLEADING_INFO("MISLEADING_INFO", "Misleading information"),
    INAPPROPRIATE_IMAGES("INAPPROPRIATE_IMAGES", "Inappropriate images"),
    HATE_SPEECH("HATE_SPEECH", "Hate speech"),
    PRIVACY_VIOLATION("PRIVACY_VIOLATION", "Privacy violation"),
    OTHER("OTHER", "Other")
}

enum class ReportStatus {
    SUBMITTED,
    UNDER_REVIEW,
    RESOLVED
}

object InterestCatalog {
    val allCategories = listOf(
        "Food",
        "Travel",
        "Nature",
        "Adventure",
        "Photography",
        "Culture",
        "Hidden Gems",
        "Art",
        "Shopping",
        "Nightlife",
        "History",
        "Relaxation"
    )
}

@Serializable
data class UserProfile(
    val id: String,
    val name: String,
    val username: String,
    val email: String = "",
    val bio: String = "",
    val avatarUrl: String = "",
    val homeCity: String = "",
    val interests: List<String> = emptyList(),
    val postsCount: Int = 0,
    val reviewsCount: Int = 0,
    val bookmarksCount: Int = 0,
    val createdAtEpochMs: Long = 0L
)

@Serializable
data class Place(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val imageUrl: String = "",
    val source: String = "DEMO",
    val distanceKm: Double? = null,
    val averageRating: Double = 0.0,
    val reviewCount: Int = 0
)

@Serializable
data class Post(
    val id: String,
    val authorId: String,
    val authorName: String,
    val authorUsername: String,
    val authorAvatarUrl: String = "",
    val placeId: String? = null,
    val title: String,
    val story: String,
    val category: String,
    val tags: List<String> = emptyList(),
    val locationName: String,
    val latitude: Double,
    val longitude: Double,
    val distanceKm: Double? = null,
    val imageUrls: List<String> = emptyList(),
    val rating: Int = 5,
    val averageRating: Double = 5.0,
    val reviewCount: Int = 0,
    val likesCount: Int = 0,
    val isLiked: Boolean = false,
    val isBookmarked: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L
)

@Serializable
data class PostDraft(
    val id: String = "active_draft",
    val editingPostId: String? = null,
    val title: String = "",
    val story: String = "",
    val category: String = "Hidden Gems",
    val tagsCsv: String = "",
    val locationName: String = "",
    val latitude: Double = 37.7749,
    val longitude: Double = -122.4194,
    val placeId: String? = null,
    val imageUrls: List<String> = emptyList(),
    val rating: Int = 5,
    val updatedAtEpochMs: Long = 0L
)

@Serializable
data class Review(
    val id: String,
    val postId: String,
    val placeId: String? = null,
    val authorId: String,
    val authorName: String,
    val authorUsername: String,
    val authorAvatarUrl: String = "",
    val rating: Int,
    val comment: String,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L
)

@Serializable
data class NotificationPreferences(
    val notifyNearbyPosts: Boolean = true,
    val notifyReviews: Boolean = true,
    val notifyRecommendations: Boolean = true
)

@Serializable
data class UserSettings(
    val discoveryRadiusKm: Double = 25.0,
    val locationEnabled: Boolean = true,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val profilePublic: Boolean = true,
    val showExactDistance: Boolean = true,
    val notifications: NotificationPreferences = NotificationPreferences(),
    val deletionRequested: Boolean = false
)

@Serializable
data class ReportSubmission(
    val targetType: String,
    val targetId: String,
    val reason: ReportReason,
    val description: String = "",
    val hidePost: Boolean = false,
    val blockUserId: String? = null
)

@Serializable
data class ReportRecord(
    val id: String,
    val reporterId: String,
    val targetType: String,
    val targetId: String,
    val reason: String,
    val description: String,
    val status: ReportStatus = ReportStatus.SUBMITTED,
    val createdAtEpochMs: Long = 0L
)

@Serializable
data class GeocodeSuggestion(
    val name: String,
    val displayAddress: String,
    val latitude: Double,
    val longitude: Double,
    val source: String
)

@Serializable
data class SearchResultBundle(
    val query: String,
    val places: List<Place>,
    val posts: List<Post>,
    val categories: List<String>,
    val source: String
)

@Serializable
data class RecommendationsBundle(
    val nearby: List<Post>,
    val trending: List<Post>,
    val storiesForYou: List<Post>,
    val basedOnInterests: List<String>
)

@Serializable
data class GeoPoint(
    val latitude: Double,
    val longitude: Double
)

data class PickedImage(
    val fileName: String,
    val contentType: String,
    val bytes: ByteArray,
    val previewUri: String? = null
)
