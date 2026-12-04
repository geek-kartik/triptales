package com.triptales.shared.data.repositories

import com.triptales.shared.core.network.*
import com.triptales.shared.core.storage.currentEpochMillis
import com.triptales.shared.data.local.LocalCacheDataSource
import com.triptales.shared.data.local.LocalSeedData
import com.triptales.shared.data.mappers.toDomain
import com.triptales.shared.data.mappers.toDto
import com.triptales.shared.domain.models.*
import com.triptales.shared.domain.repositories.*
import com.triptales.shared.domain.usecases.RecommendationEngine
import kotlinx.coroutines.flow.Flow

class ReviewRepositoryImpl(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource,
    private val authRepository: AuthRepository
) : ReviewRepository {
    override suspend fun getReviews(postId: String): DataEnvelope<List<Review>> {
        return runCatching {
            val remote = api.getReviews(postId).map { it.toDomain() }
            cache.saveReviews(remote)
            DataEnvelope(remote, isDemoFallback = false)
        }.getOrElse {
            DataEnvelope(
                cache.getReviews(postId),
                isDemoFallback = true,
                syncStatus = SyncStatus.LOCAL_ONLY_DEMO
            )
        }
    }

    override suspend fun addReview(postId: String, placeId: String?, rating: Int, comment: String): Result<Review> {
        return runCatching {
            val created = api.createReview(postId, CreateReviewBody(rating, comment.trim(), placeId)).toDomain()
            cache.saveReview(created)
            created
        }.recoverCatching { err ->
            if (err is ApiException && err.code == "DUPLICATE_REVIEW") throw err
            val user = authRepository.currentUser.value ?: LocalSeedData.demoUser
            if (cache.getReviews(postId).any { it.authorId == user.id }) {
                throw IllegalStateException("You already reviewed this post.")
            }
            val now = currentEpochMillis()
            val rev = Review(
                id = "local-rev-$now",
                postId = postId,
                placeId = placeId,
                authorId = user.id,
                authorName = user.name,
                authorUsername = user.username,
                authorAvatarUrl = user.avatarUrl,
                rating = rating,
                comment = comment.trim(),
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            cache.saveReview(rev, "LOCAL_ONLY_DEMO")
            rev
        }
    }

    override suspend fun editReview(postId: String, reviewId: String, rating: Int, comment: String): Result<Review> {
        return runCatching {
            val updated = api.updateReview(postId, reviewId, UpdateReviewBody(rating, comment.trim())).toDomain()
            cache.saveReview(updated)
            updated
        }.recoverCatching {
            val current = cache.getReviews(postId).firstOrNull { it.id == reviewId } ?: throw it
            val updated = current.copy(rating = rating, comment = comment.trim(), updatedAtEpochMs = currentEpochMillis())
            cache.saveReview(updated, "LOCAL_ONLY_DEMO")
            updated
        }
    }

    override suspend fun deleteReview(postId: String, reviewId: String): Result<Unit> {
        return runCatching {
            api.deleteReview(postId, reviewId)
            cache.deleteReview(reviewId)
            Unit
        }.recoverCatching {
            cache.deleteReview(reviewId)
        }
    }
}

class BookmarkRepositoryImpl(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource
) : BookmarkRepository {
    override fun observeBookmarks(): Flow<List<Pair<Post, SyncStatus>>> = cache.observeBookmarks()

    override suspend fun refreshBookmarks(lat: Double, lng: Double): DataEnvelope<List<Post>> {
        cache.seedIfEmpty()
        return runCatching {
            val list = api.getBookmarks(lat, lng).map { it.toDomain() }
            cache.replaceSyncedBookmarks(list)
            DataEnvelope(list, isDemoFallback = false, syncStatus = SyncStatus.SYNCED)
        }.getOrElse {
            val local = cache.getCachedPosts().filter { it.isBookmarked }
            DataEnvelope(local, isDemoFallback = true, syncStatus = SyncStatus.LOCAL_ONLY_DEMO)
        }
    }

    override suspend fun toggleBookmark(post: Post): Result<Boolean> {
        val next = !post.isBookmarked
        cache.savePost(post.copy(isBookmarked = next))
        cache.setBookmark(post.id, next, "PENDING_SYNC")
        return runCatching {
            val res = api.toggleBookmark(post.id)
            cache.setBookmark(post.id, res.isBookmarked, "SYNCED")
            res.isBookmarked
        }.recoverCatching {
            cache.enqueueSyncAction("bm-${post.id}", "TOGGLE_BOOKMARK", post.id)
            next
        }
    }
}

class ProfileRepositoryImpl(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource,
    private val authRepository: AuthRepository
) : ProfileRepository {
    override fun observeSettings(): Flow<UserSettings> = cache.observePreferences()

    override suspend fun refreshProfile(): Result<UserProfile> {
        return runCatching {
            val user = api.getMe().toDomain()
            cache.saveProfile(user)
            user
        }.recoverCatching {
            cache.getProfile() ?: authRepository.currentUser.value ?: LocalSeedData.demoUser
        }
    }

    override suspend fun updateProfile(name: String, bio: String, homeCity: String): Result<UserProfile> {
        val base = cache.getProfile() ?: LocalSeedData.demoUser
        val optimistic = base.copy(name = name.trim(), bio = bio.trim(), homeCity = homeCity.trim())
        cache.saveProfile(optimistic)
        return runCatching {
            val updated = api.updateProfile(UpdateProfileBody(name.trim(), bio.trim(), homeCity.trim())).toDomain()
            cache.saveProfile(updated)
            updated
        }.recover {
            optimistic
        }
    }

    override suspend fun updateInterests(interests: List<String>): Result<UserProfile> {
        cache.saveInterests(interests)
        val base = cache.getProfile() ?: LocalSeedData.demoUser
        val optimistic = base.copy(interests = interests)
        cache.saveProfile(optimistic)
        return runCatching {
            val updated = api.updateInterests(interests).toDomain()
            cache.saveProfile(updated)
            updated
        }.recover {
            optimistic
        }
    }

    override suspend fun updateSettings(settings: UserSettings): Result<UserSettings> {
        cache.savePreferences(settings, "PENDING_SYNC")
        return runCatching {
            val remote = api.updateSettings(settings.toDto()).toDomain()
            cache.savePreferences(remote, "SYNCED")
            remote
        }.recover {
            settings
        }
    }

    override suspend fun requestAccountDeletion(): Result<String> {
        val current = cache.getPreferences()
        cache.savePreferences(current.copy(deletionRequested = true), "PENDING_SYNC")
        return runCatching {
            api.deleteAccount().message
        }.recover {
            "Account deletion request saved locally (demo scaffold)."
        }
    }

    override suspend fun getRecommendations(lat: Double, lng: Double, radiusKm: Double): DataEnvelope<RecommendationsBundle> {
        return runCatching {
            val dto = api.getRecommendations(lat, lng, radiusKm)
            val bundle = RecommendationsBundle(
                nearby = dto.nearby.map { it.toDomain() },
                trending = dto.trending.map { it.toDomain() },
                storiesForYou = dto.storiesForYou.map { it.toDomain() },
                basedOnInterests = dto.basedOnInterests
            )
            DataEnvelope(bundle, isDemoFallback = false)
        }.getOrElse {
            val posts = cache.getCachedPosts().ifEmpty { LocalSeedData.posts }
            val interests = cache.getInterests().ifEmpty { LocalSeedData.demoUser.interests }
            val bundle = RecommendationEngine.recommend(posts, interests, lat, lng, radiusKm, currentEpochMillis())
            DataEnvelope(bundle, isDemoFallback = true, syncStatus = SyncStatus.LOCAL_ONLY_DEMO)
        }
    }
}

class ReportRepositoryImpl(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource,
    private val authRepository: AuthRepository
) : ReportRepository {
    override suspend fun submitReport(submission: ReportSubmission): Result<ReportRecord> {
        if (submission.hidePost && submission.targetType.equals("POST", ignoreCase = true)) {
            cache.hidePostLocally(submission.targetId)
        }
        if (!submission.blockUserId.isNullOrBlank()) {
            cache.blockUserLocally(submission.blockUserId)
        }
        return runCatching {
            val dto = api.submitReport(
                CreateReportBody(
                    targetType = submission.targetType,
                    targetId = submission.targetId,
                    reason = submission.reason.code,
                    description = submission.description,
                    hidePost = submission.hidePost,
                    blockUserId = submission.blockUserId
                )
            )
            val rec = dto.toDomain()
            cache.saveReport(rec)
            rec
        }.recoverCatching {
            val userId = authRepository.currentUser.value?.id ?: "user-alex"
            val rec = ReportRecord(
                id = "local-rep-${currentEpochMillis()}",
                reporterId = userId,
                targetType = submission.targetType,
                targetId = submission.targetId,
                reason = submission.reason.code,
                description = submission.description,
                status = ReportStatus.SUBMITTED,
                createdAtEpochMs = currentEpochMillis()
            )
            cache.saveReport(rec, "LOCAL_ONLY_DEMO")
            rec
        }
    }

    override suspend fun getMyReports(): DataEnvelope<List<ReportRecord>> {
        return runCatching {
            val remote = api.getMyReports().map { it.toDomain() }
            remote.forEach { cache.saveReport(it) }
            DataEnvelope(remote, isDemoFallback = false)
        }.getOrElse {
            DataEnvelope(cache.getReports(), isDemoFallback = true, syncStatus = SyncStatus.LOCAL_ONLY_DEMO)
        }
    }

    override suspend fun hidePostLocally(postId: String) = cache.hidePostLocally(postId)
    override suspend fun blockUserLocally(userId: String) = cache.blockUserLocally(userId)
}
