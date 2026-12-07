package com.triptales.shared.navigation

import kotlinx.serialization.Serializable

sealed interface AppRoute {
    // Bottom navigation tabs
    @Serializable data object Home : AppRoute
    @Serializable data object Explore : AppRoute
    @Serializable data class CreatePost(val editingPostId: String? = null) : AppRoute
    @Serializable data object Bookmarks : AppRoute
    @Serializable data object Profile : AppRoute

    // Nested routes
    @Serializable data class PostDetails(val postId: String) : AppRoute
    @Serializable data class PlaceDetails(val placeId: String) : AppRoute
    @Serializable data class Comments(val postId: String, val placeId: String? = null) : AppRoute
    @Serializable data object Recommendations : AppRoute
    @Serializable data object Interests : AppRoute
    @Serializable data object Settings : AppRoute
    @Serializable data object EditProfile : AppRoute
    @Serializable data class Report(val targetType: String, val targetId: String, val targetAuthorId: String? = null) : AppRoute
}

object DeepLinkParser {
    fun parse(uri: String?): AppRoute? {
        if (uri.isNullOrBlank()) return null
        val cleaned = uri.substringAfter("triptales://app/").trim('/')
        val parts = cleaned.split("/")
        return when (parts.firstOrNull()) {
            "home" -> AppRoute.Home
            "explore" -> AppRoute.Explore
            "create" -> AppRoute.CreatePost()
            "bookmarks" -> AppRoute.Bookmarks
            "profile" -> AppRoute.Profile
            "posts" -> parts.getOrNull(1)?.let { AppRoute.PostDetails(it) }
            "places" -> parts.getOrNull(1)?.let { AppRoute.PlaceDetails(it) }
            "settings" -> AppRoute.Settings
            "recommendations" -> AppRoute.Recommendations
            else -> null
        }
    }
}
