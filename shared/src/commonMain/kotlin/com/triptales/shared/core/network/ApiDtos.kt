package com.triptales.shared.core.network

import kotlinx.serialization.Serializable

@Serializable
data class ApiEnvelope<T>(
    val success: Boolean = true,
    val data: T? = null,
    val error: ApiErrorDto? = null,
    val demoMode: Boolean = false
)

@Serializable
data class ApiErrorDto(
    val code: String,
    val message: String,
    val details: List<String> = emptyList()
)

@Serializable
data class PagedDto<T>(
    val items: List<T>,
    val page: Int,
    val pageSize: Int,
    val totalCount: Int,
    val hasMore: Boolean
)

@Serializable
data class DemoLoginBody(val username: String = "alex_explorer")

@Serializable
data class AuthSessionDto(
    val token: String,
    val user: UserDto,
    val isDemo: Boolean = true
)

@Serializable
data class UserDto(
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
data class UpdateProfileBody(
    val name: String,
    val bio: String,
    val homeCity: String,
    val avatarUrl: String? = null
)

@Serializable
data class NotificationPreferencesDto(
    val notifyNearbyPosts: Boolean = true,
    val notifyReviews: Boolean = true,
    val notifyRecommendations: Boolean = true
)

@Serializable
data class UserSettingsDto(
    val discoveryRadiusKm: Double = 25.0,
    val locationEnabled: Boolean = true,
    val themeMode: String = "SYSTEM",
    val profilePublic: Boolean = true,
    val showExactDistance: Boolean = true,
    val notifications: NotificationPreferencesDto = NotificationPreferencesDto(),
    val deletionRequested: Boolean = false
)

@Serializable
data class UpdateInterestsBody(val interests: List<String>)

@Serializable
data class PlaceDto(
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
data class PostDto(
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
data class CreatePostBody(
    val title: String,
    val story: String,
    val category: String,
    val tags: List<String> = emptyList(),
    val locationName: String,
    val latitude: Double,
    val longitude: Double,
    val placeId: String? = null,
    val imageUrls: List<String> = emptyList(),
    val rating: Int = 5
)

@Serializable
data class ReviewDto(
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
data class CreateReviewBody(
    val rating: Int,
    val comment: String,
    val placeId: String? = null
)

@Serializable
data class UpdateReviewBody(
    val rating: Int,
    val comment: String
)

@Serializable
data class LikeToggleDto(
    val postId: String,
    val isLiked: Boolean,
    val likesCount: Int
)

@Serializable
data class BookmarkToggleDto(
    val postId: String,
    val isBookmarked: Boolean
)

@Serializable
data class CreateReportBody(
    val targetType: String,
    val targetId: String,
    val reason: String,
    val description: String = "",
    val hidePost: Boolean = false,
    val blockUserId: String? = null
)

@Serializable
data class ReportDto(
    val id: String,
    val reporterId: String,
    val targetType: String,
    val targetId: String,
    val reason: String,
    val description: String,
    val status: String,
    val createdAtEpochMs: Long = 0L
)

@Serializable
data class SearchResultsDto(
    val query: String,
    val places: List<PlaceDto>,
    val posts: List<PostDto>,
    val categories: List<String>,
    val source: String = "DEMO"
)

@Serializable
data class RecommendationResponseDto(
    val nearby: List<PostDto>,
    val trending: List<PostDto>,
    val storiesForYou: List<PostDto>,
    val basedOnInterests: List<String>
)

@Serializable
data class MediaUploadBody(
    val fileName: String,
    val contentType: String = "image/jpeg",
    val base64Data: String
)

@Serializable
data class MediaUploadDto(
    val url: String,
    val storageMode: String
)

@Serializable
data class GeocodeResultDto(
    val name: String,
    val displayAddress: String,
    val latitude: Double,
    val longitude: Double,
    val source: String
)

@Serializable
data class ActionMessageDto(val message: String)
