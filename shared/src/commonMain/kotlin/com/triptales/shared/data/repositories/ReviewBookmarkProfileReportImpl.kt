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

class CommentRepositoryImpl(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource,
    private val authRepository: AuthRepository
) : CommentRepository {
    override suspend fun getComments(postId: String): DataEnvelope<List<Comment>> {
        return runCatching {
            val remote = api.getComments(postId).map { it.toDomain() }
            cache.saveComments(remote)
            DataEnvelope(remote, isDemoFallback = false)
        }.getOrElse {
            val cached = runCatching { cache.getComments(postId) }.getOrDefault(emptyList())
            DataEnvelope(
                cached,
                isDemoFallback = true,
                syncStatus = SyncStatus.LOCAL_ONLY_DEMO
            )
        }
    }

    override suspend fun addComment(postId: String, placeId: String?, body: String): Result<Comment> {
        return runCatching {
            val created = api.createComment(postId, CreateCommentBody(body.trim(), placeId)).toDomain()
            cache.saveComment(created)
            created
        }.recoverCatching {
            val user = authRepository.currentUser.value ?: LocalSeedData.demoUser
            val now = currentEpochMillis()
            val comment = Comment(
                id = "local-comment-$now",
                postId = postId,
                placeId = placeId,
                authorId = user.id,
                authorName = user.name,
                authorUsername = user.username,
                authorAvatarUrl = user.avatarUrl,
                body = body.trim(),
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            cache.saveComment(comment, "LOCAL_ONLY_DEMO")
            comment
        }
    }

    override suspend fun editComment(postId: String, commentId: String, body: String): Result<Comment> {
        return runCatching {
            val updated = api.updateComment(postId, commentId, UpdateCommentBody(body.trim())).toDomain()
            cache.saveComment(updated)
            updated
        }.recoverCatching {
            val current = cache.getComments(postId).firstOrNull { it.id == commentId } ?: throw it
            val updated = current.copy(body = body.trim(), updatedAtEpochMs = currentEpochMillis())
            cache.saveComment(updated, "LOCAL_ONLY_DEMO")
            updated
        }
    }

    override suspend fun deleteComment(postId: String, commentId: String): Result<Unit> {
        return runCatching {
            api.deleteComment(postId, commentId)
            cache.deleteComment(commentId)
            Unit
        }.recoverCatching {
            cache.deleteComment(commentId)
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
