package com.triptales.shared.data.local

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import com.triptales.shared.core.common.ThemePreference
import com.triptales.shared.core.storage.currentEpochMillis
import com.triptales.shared.db.Cached_places
import com.triptales.shared.db.Cached_posts
import com.triptales.shared.db.Cached_preferences
import com.triptales.shared.db.Cached_profile
import com.triptales.shared.db.Cached_reviews
import com.triptales.shared.db.TripTalesDatabase
import com.triptales.shared.db.Local_reports
import com.triptales.shared.db.Pending_sync_actions
import com.triptales.shared.domain.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

class LocalCacheDataSource(private val db: TripTalesDatabase) {
    private val queries = db.tripTalesQueries
    private val json = Json { ignoreUnknownKeys = true }

    fun seedIfEmpty() {
        val existingPosts = queries.selectAllPosts().executeAsList()
        if (existingPosts.isEmpty()) {
            LocalSeedData.places.forEach { savePlace(it) }
            LocalSeedData.posts.forEach { savePost(it) }
            LocalSeedData.reviews.forEach { saveReview(it) }
            LocalSeedData.posts.filter { it.isBookmarked }.forEach {
                queries.upsertBookmark(it.id, "SYNCED", currentEpochMillis())
            }
        }
        if (queries.selectProfile().executeAsOneOrNull() == null) {
            saveProfile(LocalSeedData.demoUser)
            saveInterests(LocalSeedData.demoUser.interests)
        }
        if (queries.selectPreferences().executeAsOneOrNull() == null) {
            savePreferences(UserSettings(), "SYNCED")
        }
    }

    fun observePosts(): Flow<List<Post>> =
        queries.selectAllPosts().asFlow().mapToList(Dispatchers.Default).map { rows -> rows.map(::mapPost) }

    fun getCachedPosts(): List<Post> = queries.selectAllPosts().executeAsList().map(::mapPost)

    fun getPost(postId: String): Post? = queries.selectPostById(postId).executeAsOneOrNull()?.let(::mapPost)

    fun savePosts(posts: List<Post>) {
        db.transaction {
            posts.forEach { savePost(it) }
        }
    }

    fun savePost(post: Post) {
        queries.upsertPost(
            id = post.id,
            author_id = post.authorId,
            author_name = post.authorName,
            author_username = post.authorUsername,
            author_avatar_url = post.authorAvatarUrl,
            place_id = post.placeId,
            title = post.title,
            story = post.story,
            category = post.category,
            tags_csv = post.tags.joinToString(","),
            location_name = post.locationName,
            latitude = post.latitude,
            longitude = post.longitude,
            distance_km = post.distanceKm,
            image_urls_json = json.encodeToString(post.imageUrls),
            rating = post.rating.toLong(),
            average_rating = post.averageRating,
            review_count = post.reviewCount.toLong(),
            likes_count = post.likesCount.toLong(),
            is_liked = if (post.isLiked) 1L else 0L,
            is_bookmarked = if (post.isBookmarked) 1L else 0L,
            created_at_epoch_ms = post.createdAtEpochMs,
            updated_at_epoch_ms = post.updatedAtEpochMs,
            cached_at_epoch_ms = currentEpochMillis()
        )
    }

    fun deletePost(postId: String) {
        queries.deletePostById(postId)
        queries.deleteBookmark(postId)
    }

    fun savePlaces(places: List<Place>) {
        db.transaction { places.forEach { savePlace(it) } }
    }

    fun savePlace(place: Place) {
        queries.upsertPlace(
            id = place.id,
            name = place.name,
            category = place.category,
            description = place.description,
            address = place.address,
            latitude = place.latitude,
            longitude = place.longitude,
            image_url = place.imageUrl,
            source = place.source,
            distance_km = place.distanceKm,
            average_rating = place.averageRating,
            review_count = place.reviewCount.toLong()
        )
    }

    fun getPlaces(): List<Place> = queries.selectAllPlaces().executeAsList().map(::mapPlace)

    fun observeBookmarks(): Flow<List<Pair<Post, SyncStatus>>> =
        queries.selectBookmarks().asFlow().mapToList(Dispatchers.Default).map { rows ->
            rows.map { r ->
                val post = Post(
                    id = r.id,
                    authorId = r.author_id,
                    authorName = r.author_name,
                    authorUsername = r.author_username,
                    authorAvatarUrl = r.author_avatar_url,
                    placeId = r.place_id,
                    title = r.title,
                    story = r.story,
                    category = r.category,
                    tags = r.tags_csv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
                    locationName = r.location_name,
                    latitude = r.latitude,
                    longitude = r.longitude,
                    distanceKm = r.distance_km,
                    imageUrls = runCatching { json.decodeFromString<List<String>>(r.image_urls_json) }.getOrDefault(emptyList()),
                    rating = r.rating.toInt(),
                    averageRating = r.average_rating,
                    reviewCount = r.review_count.toInt(),
                    likesCount = r.likes_count.toInt(),
                    isLiked = r.is_liked == 1L,
                    isBookmarked = true,
                    createdAtEpochMs = r.created_at_epoch_ms,
                    updatedAtEpochMs = r.updated_at_epoch_ms
                )
                val status = if (r.sync_status == "SYNCED") SyncStatus.SYNCED else SyncStatus.PENDING_SYNC
                post to status
            }
        }

    fun setBookmark(postId: String, bookmarked: Boolean, syncStatus: String) {
        val now = currentEpochMillis()
        if (bookmarked) {
            queries.upsertBookmark(postId, syncStatus, now)
        } else if (syncStatus == "SYNCED") {
            queries.deleteBookmark(postId)
        } else {
            queries.upsertBookmark(postId, "PENDING_REMOVE", now)
        }
        getPost(postId)?.let { savePost(it.copy(isBookmarked = bookmarked)) }
    }

    fun replaceSyncedBookmarks(posts: List<Post>) {
        db.transaction {
            val existing = queries.selectAllBookmarkEntries().executeAsList()
            existing.filter { it.sync_status == "SYNCED" }.forEach { queries.deleteBookmark(it.post_id) }
            posts.forEach { p ->
                savePost(p.copy(isBookmarked = true))
                queries.upsertBookmark(p.id, "SYNCED", currentEpochMillis())
            }
        }
    }

    fun saveProfile(profile: UserProfile) {
        queries.upsertProfile(
            id = profile.id,
            name = profile.name,
            username = profile.username,
            email = profile.email,
            bio = profile.bio,
            avatar_url = profile.avatarUrl,
            home_city = profile.homeCity,
            posts_count = profile.postsCount.toLong(),
            reviews_count = profile.reviewsCount.toLong(),
            bookmarks_count = profile.bookmarksCount.toLong(),
            created_at_epoch_ms = profile.createdAtEpochMs
        )
        saveInterests(profile.interests)
    }

    fun getProfile(): UserProfile? {
        val row = queries.selectProfile().executeAsOneOrNull() ?: return null
        val interests = queries.selectInterests().executeAsList()
        return mapProfile(row, interests)
    }

    fun clearProfile() = queries.clearProfile()

    fun saveInterests(interests: List<String>) {
        db.transaction {
            queries.clearInterests()
            interests.distinct().forEach { queries.insertInterest(it) }
        }
    }

    fun getInterests(): List<String> = queries.selectInterests().executeAsList()

    fun observePreferences(): Flow<UserSettings> =
        queries.selectPreferences().asFlow().mapToOneOrNull(Dispatchers.Default).map { row ->
            row?.let(::mapPreferences) ?: UserSettings()
        }

    fun getPreferences(): UserSettings =
        queries.selectPreferences().executeAsOneOrNull()?.let(::mapPreferences) ?: UserSettings()

    fun savePreferences(settings: UserSettings, syncStatus: String) {
        queries.upsertPreferences(
            discovery_radius_km = settings.discoveryRadiusKm,
            location_enabled = if (settings.locationEnabled) 1L else 0L,
            theme_mode = settings.themePreference.name,
            profile_public = if (settings.profilePublic) 1L else 0L,
            show_exact_distance = if (settings.showExactDistance) 1L else 0L,
            notify_nearby_posts = if (settings.notifications.notifyNearbyPosts) 1L else 0L,
            notify_reviews = if (settings.notifications.notifyReviews) 1L else 0L,
            notify_recommendations = if (settings.notifications.notifyRecommendations) 1L else 0L,
            deletion_requested = if (settings.deletionRequested) 1L else 0L,
            sync_status = syncStatus
        )
    }

    fun saveDraft(draft: PostDraft) {
        queries.upsertDraft(
            id = draft.id,
            editing_post_id = draft.editingPostId,
            title = draft.title,
            story = draft.story,
            category = draft.category,
            tags_csv = draft.tagsCsv,
            location_name = draft.locationName,
            latitude = draft.latitude,
            longitude = draft.longitude,
            place_id = draft.placeId,
            image_urls_json = json.encodeToString(draft.imageUrls),
            rating = draft.rating.toLong(),
            updated_at_epoch_ms = currentEpochMillis()
        )
    }

    fun loadDraft(id: String = "active_draft"): PostDraft? {
        val d = queries.selectDraft(id).executeAsOneOrNull() ?: return null
        return PostDraft(
            id = d.id,
            editingPostId = d.editing_post_id,
            title = d.title,
            story = d.story,
            category = d.category,
            tagsCsv = d.tags_csv,
            locationName = d.location_name,
            latitude = d.latitude,
            longitude = d.longitude,
            placeId = d.place_id,
            imageUrls = runCatching { json.decodeFromString<List<String>>(d.image_urls_json) }.getOrDefault(emptyList()),
            rating = d.rating.toInt(),
            updatedAtEpochMs = d.updated_at_epoch_ms
        )
    }

    fun clearDraft(id: String = "active_draft") {
        queries.deleteDraft(id)
    }

    fun observeSearchHistory(): Flow<List<String>> =
        queries.selectSearchHistory().asFlow().mapToList(Dispatchers.Default).map { rows -> rows.map { it.query } }

    fun addSearchHistory(query: String) {
        val clean = query.trim()
        if (clean.isNotEmpty()) queries.upsertSearchHistory(clean, currentEpochMillis())
    }

    fun clearSearchHistory() {
        queries.clearSearchHistory()
    }

    fun hidePostLocally(postId: String) {
        queries.insertHiddenPost(postId)
    }

    fun blockUserLocally(userId: String) {
        queries.insertBlockedUser(userId)
    }

    fun enqueueSyncAction(id: String, type: String, payloadJson: String) {
        queries.insertPendingSyncAction(id, type, payloadJson, currentEpochMillis(), 0L)
    }

    fun getPendingSyncActions(): List<Pending_sync_actions> = queries.selectPendingSyncActions().executeAsList()
    fun deletePendingSyncAction(id: String) = queries.deletePendingSyncAction(id)

    fun getReviews(postId: String): List<Review> = queries.selectReviewsForPost(postId).executeAsList().map(::mapReview)

    fun saveReviews(reviews: List<Review>) {
        db.transaction { reviews.forEach { saveReview(it) } }
    }

    fun saveReview(review: Review, syncStatus: String = "SYNCED") {
        queries.upsertReview(
            id = review.id,
            post_id = review.postId,
            place_id = review.placeId,
            author_id = review.authorId,
            author_name = review.authorName,
            author_username = review.authorUsername,
            author_avatar_url = review.authorAvatarUrl,
            rating = review.rating.toLong(),
            comment = review.comment,
            created_at_epoch_ms = review.createdAtEpochMs,
            updated_at_epoch_ms = review.updatedAtEpochMs,
            sync_status = syncStatus
        )
    }

    fun deleteReview(reviewId: String) = queries.deleteReviewById(reviewId)

    fun getReports(): List<ReportRecord> = queries.selectAllReports().executeAsList().map(::mapReport)

    fun saveReport(record: ReportRecord, syncStatus: String = "SYNCED") {
        queries.upsertReport(
            id = record.id,
            reporter_id = record.reporterId,
            target_type = record.targetType,
            target_id = record.targetId,
            reason = record.reason,
            description = record.description,
            status = record.status.name,
            created_at_epoch_ms = record.createdAtEpochMs,
            sync_status = syncStatus
        )
    }

    private fun mapReview(row: Cached_reviews): Review = Review(
        id = row.id,
        postId = row.post_id,
        placeId = row.place_id,
        authorId = row.author_id,
        authorName = row.author_name,
        authorUsername = row.author_username,
        authorAvatarUrl = row.author_avatar_url,
        rating = row.rating.toInt(),
        comment = row.comment,
        createdAtEpochMs = row.created_at_epoch_ms,
        updatedAtEpochMs = row.updated_at_epoch_ms
    )

    private fun mapReport(row: Local_reports): ReportRecord = ReportRecord(
        id = row.id,
        reporterId = row.reporter_id,
        targetType = row.target_type,
        targetId = row.target_id,
        reason = row.reason,
        description = row.description,
        status = runCatching { ReportStatus.valueOf(row.status) }.getOrDefault(ReportStatus.SUBMITTED),
        createdAtEpochMs = row.created_at_epoch_ms
    )

    private fun mapPost(row: Cached_posts): Post = Post(
        id = row.id,
        authorId = row.author_id,
        authorName = row.author_name,
        authorUsername = row.author_username,
        authorAvatarUrl = row.author_avatar_url,
        placeId = row.place_id,
        title = row.title,
        story = row.story,
        category = row.category,
        tags = row.tags_csv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        locationName = row.location_name,
        latitude = row.latitude,
        longitude = row.longitude,
        distanceKm = row.distance_km,
        imageUrls = runCatching { json.decodeFromString<List<String>>(row.image_urls_json) }.getOrDefault(emptyList()),
        rating = row.rating.toInt(),
        averageRating = row.average_rating,
        reviewCount = row.review_count.toInt(),
        likesCount = row.likes_count.toInt(),
        isLiked = row.is_liked == 1L,
        isBookmarked = row.is_bookmarked == 1L,
        createdAtEpochMs = row.created_at_epoch_ms,
        updatedAtEpochMs = row.updated_at_epoch_ms
    )

    private fun mapPlace(row: Cached_places): Place = Place(
        id = row.id,
        name = row.name,
        category = row.category,
        description = row.description,
        address = row.address,
        latitude = row.latitude,
        longitude = row.longitude,
        imageUrl = row.image_url,
        source = row.source,
        distanceKm = row.distance_km,
        averageRating = row.average_rating,
        reviewCount = row.review_count.toInt()
    )

    private fun mapProfile(row: Cached_profile, interests: List<String>): UserProfile = UserProfile(
        id = row.id,
        name = row.name,
        username = row.username,
        email = row.email,
        bio = row.bio,
        avatarUrl = row.avatar_url,
        homeCity = row.home_city,
        interests = interests,
        postsCount = row.posts_count.toInt(),
        reviewsCount = row.reviews_count.toInt(),
        bookmarksCount = row.bookmarks_count.toInt(),
        createdAtEpochMs = row.created_at_epoch_ms
    )

    private fun mapPreferences(row: Cached_preferences): UserSettings = UserSettings(
        discoveryRadiusKm = row.discovery_radius_km,
        locationEnabled = row.location_enabled == 1L,
        themePreference = runCatching { ThemePreference.valueOf(row.theme_mode) }.getOrDefault(ThemePreference.SYSTEM),
        profilePublic = row.profile_public == 1L,
        showExactDistance = row.show_exact_distance == 1L,
        notifications = NotificationPreferences(
            notifyNearbyPosts = row.notify_nearby_posts == 1L,
            notifyReviews = row.notify_reviews == 1L,
            notifyRecommendations = row.notify_recommendations == 1L
        ),
        deletionRequested = row.deletion_requested == 1L
    )
}
