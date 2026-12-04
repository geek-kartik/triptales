package com.triptales.server.repositories

import com.triptales.server.api.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

class DomainException(
    val code: String,
    override val message: String,
    val statusCode: Int = 400,
    val details: List<String> = emptyList()
) : RuntimeException(message)

interface TripTalesStore {
    val modeName: String

    fun getUser(userId: String): UserDto?
    fun demoLogin(username: String): AuthSessionDto
    fun updateProfile(userId: String, request: UpdateProfileRequest): UserDto
    fun getSettings(userId: String): UserSettingsDto
    fun updateSettings(userId: String, settings: UserSettingsDto): UserSettingsDto
    fun updateNotificationPreferences(userId: String, prefs: NotificationPreferencesDto): UserSettingsDto
    fun updateInterests(userId: String, interests: List<String>): UserDto
    fun requestAccountDeletion(userId: String): ActionMessageDto

    fun getFeed(
        viewerId: String?,
        filter: String,
        lat: Double,
        lng: Double,
        radiusKm: Double,
        category: String?,
        page: Int,
        pageSize: Int
    ): PagedResponse<PostDto>

    fun getPost(postId: String, viewerId: String?, lat: Double, lng: Double): PostDto?
    fun createPost(userId: String, request: CreatePostRequest): PostDto
    fun updatePost(userId: String, postId: String, request: UpdatePostRequest): PostDto
    fun deletePost(userId: String, postId: String)
    fun toggleLike(userId: String, postId: String): LikeToggleResponse
    fun toggleBookmark(userId: String, postId: String): BookmarkToggleResponse
    fun getBookmarks(userId: String, lat: Double, lng: Double): List<PostDto>

    fun getNearbyPlaces(lat: Double, lng: Double, radiusKm: Double, category: String?): List<PlaceDto>
    fun getPlace(placeId: String, lat: Double, lng: Double): PlaceDto?
    fun getPostsForPlace(placeId: String, viewerId: String?, lat: Double, lng: Double): List<PostDto>
    fun search(viewerId: String?, query: String, category: String?, lat: Double, lng: Double): SearchResultsDto

    fun getReviewsForPost(postId: String): List<ReviewDto>
    fun createReview(userId: String, postId: String, request: CreateReviewRequest): ReviewDto
    fun updateReview(userId: String, postId: String, reviewId: String, request: UpdateReviewRequest): ReviewDto
    fun deleteReview(userId: String, postId: String, reviewId: String)

    fun getRecommendations(userId: String?, lat: Double, lng: Double, radiusKm: Double): RecommendationResponseDto

    fun submitReport(userId: String, request: CreateReportRequest): ReportDto
    fun getMyReports(userId: String): List<ReportDto>
}

object GeoMath {
    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return (r * c * 100.0).roundToInt() / 100.0
    }
}

object PostValidator {
    fun validateCreateOrUpdate(
        title: String,
        story: String,
        category: String,
        locationName: String,
        latitude: Double,
        longitude: Double,
        rating: Int
    ) {
        val errors = mutableListOf<String>()
        if (title.trim().length < 3) errors += "Title must be at least 3 characters."
        if (story.trim().length < 10) errors += "Story must be at least 10 characters."
        if (category.isBlank()) errors += "Category is required."
        if (locationName.isBlank()) errors += "Location name is required."
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
            errors += "Coordinates must be valid latitude/longitude."
        }
        if (rating !in 1..5) errors += "Rating must be between 1 and 5."
        if (errors.isNotEmpty()) {
            throw DomainException("VALIDATION_ERROR", errors.first(), 400, errors)
        }
    }
}

class InMemoryTripTalesStore : TripTalesStore {
    override val modeName: String = "in-memory-demo"

    private val users = ConcurrentHashMap<String, UserDto>()
    private val settings = ConcurrentHashMap<String, UserSettingsDto>()
    private val places = ConcurrentHashMap<String, PlaceDto>()
    private val posts = ConcurrentHashMap<String, PostDto>()
    private val reviews = ConcurrentHashMap<String, ReviewDto>()
    private val likes = ConcurrentHashMap<String, MutableSet<String>>() // postId -> userIds
    private val bookmarks = ConcurrentHashMap<String, MutableSet<String>>() // userId -> postIds
    private val hiddenPosts = ConcurrentHashMap<String, MutableSet<String>>() // userId -> postIds
    private val blockedUsers = ConcurrentHashMap<String, MutableSet<String>>() // userId -> blockedIds
    private val reports = ConcurrentHashMap<String, ReportDto>()

    init {
        ServerSeedData.users.forEach { user ->
            users[user.id] = user
            settings[user.id] = UserSettingsDto()
        }
        ServerSeedData.places.forEach { places[it.id] = it }
        ServerSeedData.posts.forEach { post ->
            posts[post.id] = post
            likes[post.id] = mutableSetOf()
        }
        ServerSeedData.reviews.forEach { reviews[it.id] = it }
        bookmarks["user-alex"] = mutableSetOf("post-1", "post-6")
    }

    private fun enrichUser(user: UserDto): UserDto {
        val pCount = posts.values.count { it.authorId == user.id }
        val rCount = reviews.values.count { it.authorId == user.id }
        val bCount = bookmarks[user.id]?.size ?: 0
        return user.copy(postsCount = pCount, reviewsCount = rCount, bookmarksCount = bCount)
    }

    private fun enrichPost(post: PostDto, viewerId: String?, lat: Double, lng: Double): PostDto {
        val postLikes = likes[post.id] ?: emptySet()
        val isLiked = viewerId != null && postLikes.contains(viewerId)
        val isBookmarked = viewerId != null && (bookmarks[viewerId]?.contains(post.id) == true)
        val postReviews = reviews.values.filter { it.postId == post.id }
        val avg = if (postReviews.isNotEmpty()) {
            (postReviews.map { it.rating }.average() * 10.0).roundToInt() / 10.0
        } else {
            post.rating.toDouble()
        }
        val dist = GeoMath.haversineKm(lat, lng, post.latitude, post.longitude)
        return post.copy(
            distanceKm = dist,
            likesCount = post.likesCount.coerceAtLeast(postLikes.size),
            isLiked = isLiked,
            isBookmarked = isBookmarked,
            averageRating = avg,
            reviewCount = postReviews.size.coerceAtLeast(post.reviewCount)
        )
    }

    override fun getUser(userId: String): UserDto? = users[userId]?.let(::enrichUser)

    override fun demoLogin(username: String): AuthSessionDto {
        val clean = username.trim().lowercase().ifBlank { "alex_explorer" }
        val existing = users.values.firstOrNull { it.username.lowercase() == clean }
            ?: users.values.firstOrNull { it.id == "user-alex" }
            ?: UserDto(
                id = "user-$clean",
                name = clean.replace('_', ' ').replaceFirstChar { it.uppercase() },
                username = clean,
                email = "$clean@triptales.local",
                bio = "Exploring local gems with TripTales.",
                homeCity = "San Francisco, CA",
                interests = listOf("Hidden Gems", "Food", "Travel"),
                createdAtEpochMs = System.currentTimeMillis()
            ).also {
                users[it.id] = it
                settings[it.id] = UserSettingsDto()
            }
        return AuthSessionDto(
            token = "demo-token-${existing.id}",
            user = enrichUser(existing),
            isDemo = true
        )
    }

    override fun updateProfile(userId: String, request: UpdateProfileRequest): UserDto {
        val current = users[userId] ?: throw DomainException("NOT_FOUND", "User not found", 404)
        if (request.name.trim().length < 2) {
            throw DomainException("VALIDATION_ERROR", "Display name must be at least 2 characters.", 400)
        }
        val updated = current.copy(
            name = request.name.trim(),
            bio = request.bio.trim(),
            homeCity = request.homeCity.trim(),
            avatarUrl = request.avatarUrl ?: current.avatarUrl
        )
        users[userId] = updated
        return enrichUser(updated)
    }

    override fun getSettings(userId: String): UserSettingsDto =
        settings[userId] ?: UserSettingsDto().also { settings[userId] = it }

    override fun updateSettings(userId: String, settings: UserSettingsDto): UserSettingsDto {
        val clamped = settings.copy(discoveryRadiusKm = settings.discoveryRadiusKm.coerceIn(1.0, 200.0))
        this.settings[userId] = clamped
        return clamped
    }

    override fun updateNotificationPreferences(userId: String, prefs: NotificationPreferencesDto): UserSettingsDto {
        val current = getSettings(userId)
        val updated = current.copy(notifications = prefs)
        settings[userId] = updated
        return updated
    }

    override fun updateInterests(userId: String, interests: List<String>): UserDto {
        val current = users[userId] ?: throw DomainException("NOT_FOUND", "User not found", 404)
        val updated = current.copy(interests = interests.map { it.trim() }.filter { it.isNotBlank() }.distinct())
        users[userId] = updated
        return enrichUser(updated)
    }

    override fun requestAccountDeletion(userId: String): ActionMessageDto {
        val current = getSettings(userId)
        settings[userId] = current.copy(deletionRequested = true)
        return ActionMessageDto("Account deletion request recorded (demo scaffold; data retained in local demo mode).")
    }

    private fun visiblePosts(viewerId: String?, lat: Double, lng: Double): List<PostDto> {
        val hidden = if (viewerId != null) hiddenPosts[viewerId].orEmpty() else emptySet()
        val blocked = if (viewerId != null) blockedUsers[viewerId].orEmpty() else emptySet()
        return posts.values
            .filter { it.id !in hidden && it.authorId !in blocked }
            .map { enrichPost(it, viewerId, lat, lng) }
    }

    override fun getFeed(
        viewerId: String?,
        filter: String,
        lat: Double,
        lng: Double,
        radiusKm: Double,
        category: String?,
        page: Int,
        pageSize: Int
    ): PagedResponse<PostDto> {
        var list = visiblePosts(viewerId, lat, lng)
        if (!category.isNullOrBlank() && !category.equals("All", ignoreCase = true)) {
            list = list.filter { it.category.equals(category, ignoreCase = true) }
        }
        if (filter.equals("nearby", ignoreCase = true)) {
            val within = list.filter { (it.distanceKm ?: 0.0) <= radiusKm }
            list = (if (within.isNotEmpty()) within else list).sortedBy { it.distanceKm ?: Double.MAX_VALUE }
        } else if (filter.equals("trending", ignoreCase = true)) {
            list = list.sortedByDescending { it.likesCount * 2 + it.reviewCount * 3 + it.averageRating }
        } else {
            list = list.sortedByDescending { it.createdAtEpochMs }
        }
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 50)
        val from = (safePage - 1) * safeSize
        val paged = if (from < list.size) list.subList(from, min(from + safeSize, list.size)) else emptyList()
        return PagedResponse(
            items = paged,
            page = safePage,
            pageSize = safeSize,
            totalCount = list.size,
            hasMore = from + paged.size < list.size
        )
    }

    override fun getPost(postId: String, viewerId: String?, lat: Double, lng: Double): PostDto? =
        posts[postId]?.let { enrichPost(it, viewerId, lat, lng) }

    override fun createPost(userId: String, request: CreatePostRequest): PostDto {
        PostValidator.validateCreateOrUpdate(
            request.title, request.story, request.category,
            request.locationName, request.latitude, request.longitude, request.rating
        )
        val user = users[userId] ?: throw DomainException("NOT_FOUND", "User not found", 404)
        val now = System.currentTimeMillis()
        val id = "post-${UUID.randomUUID().toString().take(8)}"
        val post = PostDto(
            id = id,
            authorId = user.id,
            authorName = user.name,
            authorUsername = user.username,
            authorAvatarUrl = user.avatarUrl,
            placeId = request.placeId,
            title = request.title.trim(),
            story = request.story.trim(),
            category = request.category.trim(),
            tags = request.tags.map { it.trim() }.filter { it.isNotBlank() },
            locationName = request.locationName.trim(),
            latitude = request.latitude,
            longitude = request.longitude,
            imageUrls = request.imageUrls,
            rating = request.rating,
            averageRating = request.rating.toDouble(),
            reviewCount = 0,
            likesCount = 0,
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        posts[id] = post
        likes[id] = mutableSetOf()
        return enrichPost(post, userId, request.latitude, request.longitude)
    }

    override fun updatePost(userId: String, postId: String, request: UpdatePostRequest): PostDto {
        val existing = posts[postId] ?: throw DomainException("NOT_FOUND", "Post not found", 404)
        if (existing.authorId != userId) {
            throw DomainException("FORBIDDEN", "Only the post author can edit this post.", 403)
        }
        PostValidator.validateCreateOrUpdate(
            request.title, request.story, request.category,
            request.locationName, request.latitude, request.longitude, request.rating
        )
        val updated = existing.copy(
            placeId = request.placeId,
            title = request.title.trim(),
            story = request.story.trim(),
            category = request.category.trim(),
            tags = request.tags.map { it.trim() }.filter { it.isNotBlank() },
            locationName = request.locationName.trim(),
            latitude = request.latitude,
            longitude = request.longitude,
            imageUrls = request.imageUrls,
            rating = request.rating,
            updatedAtEpochMs = System.currentTimeMillis()
        )
        posts[postId] = updated
        return enrichPost(updated, userId, request.latitude, request.longitude)
    }

    override fun deletePost(userId: String, postId: String) {
        val existing = posts[postId] ?: throw DomainException("NOT_FOUND", "Post not found", 404)
        if (existing.authorId != userId) {
            throw DomainException("FORBIDDEN", "Only the post author can delete this post.", 403)
        }
        posts.remove(postId)
        likes.remove(postId)
        reviews.entries.removeIf { it.value.postId == postId }
        bookmarks.values.forEach { it.remove(postId) }
    }

    override fun toggleLike(userId: String, postId: String): LikeToggleResponse {
        val existing = posts[postId] ?: throw DomainException("NOT_FOUND", "Post not found", 404)
        val set = likes.getOrPut(postId) { mutableSetOf() }
        val liked = if (set.contains(userId)) {
            set.remove(userId)
            posts[postId] = existing.copy(likesCount = (existing.likesCount - 1).coerceAtLeast(0))
            false
        } else {
            set.add(userId)
            posts[postId] = existing.copy(likesCount = existing.likesCount + 1)
            true
        }
        return LikeToggleResponse(postId, liked, posts[postId]?.likesCount ?: 0)
    }

    override fun toggleBookmark(userId: String, postId: String): BookmarkToggleResponse {
        if (!posts.containsKey(postId)) {
            throw DomainException("NOT_FOUND", "Post not found", 404)
        }
        val set = bookmarks.getOrPut(userId) { mutableSetOf() }
        val bookmarked = if (set.contains(postId)) {
            set.remove(postId)
            false
        } else {
            set.add(postId)
            true
        }
        return BookmarkToggleResponse(postId, bookmarked)
    }

    override fun getBookmarks(userId: String, lat: Double, lng: Double): List<PostDto> {
        val ids = bookmarks[userId].orEmpty()
        return ids.mapNotNull { posts[it] }
            .map { enrichPost(it, userId, lat, lng) }
            .sortedByDescending { it.createdAtEpochMs }
    }

    override fun getNearbyPlaces(lat: Double, lng: Double, radiusKm: Double, category: String?): List<PlaceDto> {
        return places.values
            .filter { category.isNullOrBlank() || it.category.equals(category, ignoreCase = true) }
            .map { it.copy(distanceKm = GeoMath.haversineKm(lat, lng, it.latitude, it.longitude)) }
            .filter { (it.distanceKm ?: 0.0) <= radiusKm || places.size <= 6 }
            .sortedBy { it.distanceKm }
    }

    override fun getPlace(placeId: String, lat: Double, lng: Double): PlaceDto? =
        places[placeId]?.let { it.copy(distanceKm = GeoMath.haversineKm(lat, lng, it.latitude, it.longitude)) }

    override fun getPostsForPlace(placeId: String, viewerId: String?, lat: Double, lng: Double): List<PostDto> =
        visiblePosts(viewerId, lat, lng)
            .filter { it.placeId == placeId }
            .sortedByDescending { it.createdAtEpochMs }

    override fun search(viewerId: String?, query: String, category: String?, lat: Double, lng: Double): SearchResultsDto {
        val q = query.trim().lowercase()
        val matchedPlaces = places.values
            .filter {
                (category.isNullOrBlank() || it.category.equals(category, ignoreCase = true)) &&
                    (q.isEmpty() || it.name.lowercase().contains(q) || it.description.lowercase().contains(q) || it.category.lowercase().contains(q))
            }
            .map { it.copy(distanceKm = GeoMath.haversineKm(lat, lng, it.latitude, it.longitude)) }
            .sortedBy { it.distanceKm }
        val matchedPosts = visiblePosts(viewerId, lat, lng)
            .filter {
                (category.isNullOrBlank() || it.category.equals(category, ignoreCase = true)) &&
                    (q.isEmpty() || it.title.lowercase().contains(q) || it.story.lowercase().contains(q) ||
                        it.locationName.lowercase().contains(q) || it.tags.any { t -> t.lowercase().contains(q) })
            }
        val matchedCats = ServerSeedData.categories.filter { q.isEmpty() || it.lowercase().contains(q) }
        return SearchResultsDto(
            query = query,
            places = matchedPlaces,
            posts = matchedPosts,
            categories = matchedCats,
            source = "DEMO"
        )
    }

    override fun getReviewsForPost(postId: String): List<ReviewDto> =
        reviews.values.filter { it.postId == postId }.sortedByDescending { it.createdAtEpochMs }

    override fun createReview(userId: String, postId: String, request: CreateReviewRequest): ReviewDto {
        if (!posts.containsKey(postId)) throw DomainException("NOT_FOUND", "Post not found", 404)
        if (request.rating !in 1..5) throw DomainException("VALIDATION_ERROR", "Rating must be 1 to 5.", 400)
        if (request.comment.trim().length < 3) {
            throw DomainException("VALIDATION_ERROR", "Review comment must be at least 3 characters.", 400)
        }
        val duplicate = reviews.values.any { it.postId == postId && it.authorId == userId }
        if (duplicate) {
            throw DomainException("DUPLICATE_REVIEW", "You already reviewed this post. Edit your existing review instead.", 409)
        }
        val user = users[userId] ?: throw DomainException("NOT_FOUND", "User not found", 404)
        val now = System.currentTimeMillis()
        val review = ReviewDto(
            id = "rev-${UUID.randomUUID().toString().take(8)}",
            postId = postId,
            placeId = request.placeId ?: posts[postId]?.placeId,
            authorId = user.id,
            authorName = user.name,
            authorUsername = user.username,
            authorAvatarUrl = user.avatarUrl,
            rating = request.rating,
            comment = request.comment.trim(),
            createdAtEpochMs = now,
            updatedAtEpochMs = now
        )
        reviews[review.id] = review
        return review
    }

    override fun updateReview(userId: String, postId: String, reviewId: String, request: UpdateReviewRequest): ReviewDto {
        val existing = reviews[reviewId] ?: throw DomainException("NOT_FOUND", "Review not found", 404)
        if (existing.postId != postId) throw DomainException("NOT_FOUND", "Review not found for post", 404)
        if (existing.authorId != userId) throw DomainException("FORBIDDEN", "Only review author can edit.", 403)
        if (request.rating !in 1..5) throw DomainException("VALIDATION_ERROR", "Rating must be 1 to 5.", 400)
        val updated = existing.copy(
            rating = request.rating,
            comment = request.comment.trim(),
            updatedAtEpochMs = System.currentTimeMillis()
        )
        reviews[reviewId] = updated
        return updated
    }

    override fun deleteReview(userId: String, postId: String, reviewId: String) {
        val existing = reviews[reviewId] ?: throw DomainException("NOT_FOUND", "Review not found", 404)
        if (existing.postId != postId) throw DomainException("NOT_FOUND", "Review not found for post", 404)
        if (existing.authorId != userId) throw DomainException("FORBIDDEN", "Only review author can delete.", 403)
        reviews.remove(reviewId)
    }

    override fun getRecommendations(userId: String?, lat: Double, lng: Double, radiusKm: Double): RecommendationResponseDto {
        val interests = userId?.let { users[it]?.interests } ?: listOf("Hidden Gems", "Food", "Photography")
        val all = visiblePosts(userId, lat, lng)
        val now = System.currentTimeMillis()
        fun score(post: PostDto): Double {
            val interestBonus = if (interests.any { it.equals(post.category, ignoreCase = true) }) 35.0 else 0.0
            val distScore = (25.0 - (post.distanceKm ?: 10.0)).coerceAtLeast(0.0)
            val ratingScore = post.averageRating * 6.0
            val popularityScore = min(post.likesCount.toDouble(), 100.0) * 0.25
            val ageHours = ((now - post.createdAtEpochMs).coerceAtLeast(0L)) / 3_600_000.0
            val recencyScore = (20.0 - ageHours * 0.2).coerceAtLeast(0.0)
            return interestBonus + distScore + ratingScore + popularityScore + recencyScore
        }
        val ranked = all.sortedByDescending(::score)
        val nearby = all.filter { (it.distanceKm ?: 0.0) <= radiusKm }.sortedBy { it.distanceKm }
        val trending = all.sortedByDescending { it.likesCount + it.reviewCount * 5 }
        return RecommendationResponseDto(
            nearby = nearby.take(5),
            trending = trending.take(5),
            storiesForYou = ranked.take(6),
            basedOnInterests = interests
        )
    }

    override fun submitReport(userId: String, request: CreateReportRequest): ReportDto {
        if (request.targetId.isBlank() || request.reason.isBlank()) {
            throw DomainException("VALIDATION_ERROR", "Target and reason are required.", 400)
        }
        val report = ReportDto(
            id = "rep-${UUID.randomUUID().toString().take(8)}",
            reporterId = userId,
            targetType = request.targetType,
            targetId = request.targetId,
            reason = request.reason,
            description = request.description.trim(),
            status = "SUBMITTED",
            createdAtEpochMs = System.currentTimeMillis()
        )
        reports[report.id] = report
        if (request.hidePost && request.targetType.equals("POST", ignoreCase = true)) {
            hiddenPosts.getOrPut(userId) { mutableSetOf() }.add(request.targetId)
        }
        if (!request.blockUserId.isNullOrBlank()) {
            blockedUsers.getOrPut(userId) { mutableSetOf() }.add(request.blockUserId)
        }
        return report
    }

    override fun getMyReports(userId: String): List<ReportDto> =
        reports.values.filter { it.reporterId == userId }.sortedByDescending { it.createdAtEpochMs }
}
