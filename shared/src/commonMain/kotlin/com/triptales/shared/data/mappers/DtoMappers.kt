package com.triptales.shared.data.mappers

import com.triptales.shared.core.common.ThemePreference
import com.triptales.shared.core.network.*
import com.triptales.shared.domain.models.*

fun UserDto.toDomain(): UserProfile = UserProfile(
    id = id,
    name = name,
    username = username,
    email = email,
    bio = bio,
    avatarUrl = avatarUrl,
    homeCity = homeCity,
    interests = interests,
    postsCount = postsCount,
    reviewsCount = reviewsCount,
    bookmarksCount = bookmarksCount,
    createdAtEpochMs = createdAtEpochMs
)

fun PlaceDto.toDomain(): Place = Place(
    id = id,
    name = name,
    category = category,
    description = description,
    address = address,
    latitude = latitude,
    longitude = longitude,
    imageUrl = imageUrl,
    source = source,
    distanceKm = distanceKm,
    averageRating = averageRating,
    reviewCount = reviewCount
)

fun PostDto.toDomain(): Post = Post(
    id = id,
    authorId = authorId,
    authorName = authorName,
    authorUsername = authorUsername,
    authorAvatarUrl = authorAvatarUrl,
    placeId = placeId,
    title = title,
    story = story,
    category = category,
    tags = tags,
    locationName = locationName,
    latitude = latitude,
    longitude = longitude,
    distanceKm = distanceKm,
    imageUrls = imageUrls,
    rating = rating,
    averageRating = averageRating,
    reviewCount = reviewCount,
    likesCount = likesCount,
    isLiked = isLiked,
    isBookmarked = isBookmarked,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun ReviewDto.toDomain(): Review = Review(
    id = id,
    postId = postId,
    placeId = placeId,
    authorId = authorId,
    authorName = authorName,
    authorUsername = authorUsername,
    authorAvatarUrl = authorAvatarUrl,
    rating = rating,
    comment = comment,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

fun UserSettingsDto.toDomain(): UserSettings = UserSettings(
    discoveryRadiusKm = discoveryRadiusKm,
    locationEnabled = locationEnabled,
    themePreference = runCatching { ThemePreference.valueOf(themeMode) }.getOrDefault(ThemePreference.SYSTEM),
    profilePublic = profilePublic,
    showExactDistance = showExactDistance,
    notifications = NotificationPreferences(
        notifyNearbyPosts = notifications.notifyNearbyPosts,
        notifyReviews = notifications.notifyReviews,
        notifyRecommendations = notifications.notifyRecommendations
    ),
    deletionRequested = deletionRequested
)

fun UserSettings.toDto(): UserSettingsDto = UserSettingsDto(
    discoveryRadiusKm = discoveryRadiusKm,
    locationEnabled = locationEnabled,
    themeMode = themePreference.name,
    profilePublic = profilePublic,
    showExactDistance = showExactDistance,
    notifications = NotificationPreferencesDto(
        notifyNearbyPosts = notifications.notifyNearbyPosts,
        notifyReviews = notifications.notifyReviews,
        notifyRecommendations = notifications.notifyRecommendations
    ),
    deletionRequested = deletionRequested
)

fun ReportDto.toDomain(): ReportRecord = ReportRecord(
    id = id,
    reporterId = reporterId,
    targetType = targetType,
    targetId = targetId,
    reason = reason,
    description = description,
    status = runCatching { ReportStatus.valueOf(status) }.getOrDefault(ReportStatus.SUBMITTED),
    createdAtEpochMs = createdAtEpochMs
)

fun GeocodeResultDto.toDomain(): GeocodeSuggestion = GeocodeSuggestion(
    name = name,
    displayAddress = displayAddress,
    latitude = latitude,
    longitude = longitude,
    source = source
)
