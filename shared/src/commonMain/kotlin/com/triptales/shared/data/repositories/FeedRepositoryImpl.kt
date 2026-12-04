package com.triptales.shared.data.repositories

import com.triptales.shared.core.common.DistanceCalculator
import com.triptales.shared.core.network.CreatePostBody
import com.triptales.shared.core.network.TripTalesApiClient
import com.triptales.shared.core.network.MediaUploadBody
import com.triptales.shared.core.storage.currentEpochMillis
import com.triptales.shared.core.storage.encodeBase64
import com.triptales.shared.data.local.LocalCacheDataSource
import com.triptales.shared.data.local.LocalSeedData
import com.triptales.shared.data.mappers.toDomain
import com.triptales.shared.domain.models.*
import com.triptales.shared.domain.repositories.AuthRepository
import com.triptales.shared.domain.repositories.DataEnvelope
import com.triptales.shared.domain.repositories.FeedRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.min

@Serializable
private data class PendingPostUpdate(val postId: String, val body: CreatePostBody)

class FeedRepositoryImpl(
    private val api: TripTalesApiClient,
    private val cache: LocalCacheDataSource,
    private val authRepository: AuthRepository
) : FeedRepository {
    private val json = Json { ignoreUnknownKeys = true }

    override fun observeCachedFeed(): Flow<List<Post>> = cache.observePosts()

    override suspend fun loadFeed(
        filter: FeedFilter,
        lat: Double,
        lng: Double,
        radiusKm: Double,
        category: String?,
        page: Int,
        pageSize: Int
    ): DataEnvelope<Pair<List<Post>, Boolean>> {
        cache.seedIfEmpty()
        return runCatching {
            val res = api.getFeed(filter.apiValue, lat, lng, radiusKm, category, page, pageSize)
            val posts = res.items.map { it.toDomain() }
            cache.savePosts(posts)
            DataEnvelope(posts to res.hasMore, isDemoFallback = false, syncStatus = SyncStatus.SYNCED)
        }.getOrElse {
            var local = cache.getCachedPosts()
                .ifEmpty { LocalSeedData.posts }
                .map { it.copy(distanceKm = DistanceCalculator.haversineKm(lat, lng, it.latitude, it.longitude)) }
            if (!category.isNullOrBlank() && !category.equals("All", ignoreCase = true)) {
                local = local.filter { it.category.equals(category, ignoreCase = true) }
            }
            local = when (filter) {
                FeedFilter.NEARBY -> local.sortedBy { it.distanceKm ?: Double.MAX_VALUE }
                FeedFilter.TRENDING -> local.sortedByDescending { it.likesCount * 2 + it.reviewCount * 3 + it.averageRating }
                FeedFilter.RECENT -> local.sortedByDescending { it.createdAtEpochMs }
            }
            val from = ((page - 1) * pageSize).coerceAtLeast(0)
            val paged = if (from < local.size) local.subList(from, min(from + pageSize, local.size)) else emptyList()
            DataEnvelope(
                value = paged to (from + paged.size < local.size),
                isDemoFallback = true,
                syncStatus = SyncStatus.LOCAL_ONLY_DEMO,
                message = "Offline/Demo mode — showing cached local feed"
            )
        }
    }

    override suspend fun getPostDetails(postId: String, lat: Double, lng: Double): DataEnvelope<Post> {
        cache.getPost(postId)?.let { cached ->
            val enriched = cached.copy(
                distanceKm = DistanceCalculator.haversineKm(lat, lng, cached.latitude, cached.longitude)
            )
            return DataEnvelope(enriched, isDemoFallback = false, syncStatus = SyncStatus.SYNCED)
        }
        return runCatching {
            val post = api.getPost(postId, lat, lng).toDomain()
            cache.savePost(post)
            DataEnvelope(post, isDemoFallback = false, syncStatus = SyncStatus.SYNCED)
        }.getOrElse {
            val local = LocalSeedData.posts.firstOrNull { it.id == postId }
                ?: error("Post not found")
            val enriched = local.copy(distanceKm = DistanceCalculator.haversineKm(lat, lng, local.latitude, local.longitude))
            DataEnvelope(enriched, isDemoFallback = true, syncStatus = SyncStatus.LOCAL_ONLY_DEMO)
        }
    }

    override suspend fun toggleLike(postId: String): Result<Post> {
        val current = cache.getPost(postId) ?: return Result.failure(IllegalArgumentException("Post not found"))
        val optimistic = current.copy(
            isLiked = !current.isLiked,
            likesCount = if (current.isLiked) (current.likesCount - 1).coerceAtLeast(0) else current.likesCount + 1
        )
        cache.savePost(optimistic)
        return runCatching {
            val res = api.toggleLike(postId)
            val synced = optimistic.copy(isLiked = res.isLiked, likesCount = res.likesCount)
            cache.savePost(synced)
            synced
        }.recover {
            optimistic
        }
    }

    override suspend fun toggleBookmark(postId: String): Result<Boolean> {
        val current = cache.getPost(postId) ?: return Result.failure(IllegalArgumentException("Post not found"))
        val target = !current.isBookmarked
        cache.setBookmark(postId, target, "PENDING_SYNC")
        return runCatching {
            val res = api.toggleBookmark(postId)
            cache.setBookmark(postId, res.isBookmarked, "SYNCED")
            res.isBookmarked
        }.recoverCatching {
            cache.enqueueSyncAction("bm-$postId", "TOGGLE_BOOKMARK", postId)
            target
        }
    }

    override suspend fun createPost(draft: PostDraft, uploadedImageUrls: List<String>): Result<Post> {
        val tags = draft.tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val images = (draft.imageUrls + uploadedImageUrls).distinct()
        val body = CreatePostBody(
            title = draft.title.trim(),
            story = draft.story.trim(),
            category = draft.category,
            tags = tags,
            locationName = draft.locationName.trim(),
            latitude = draft.latitude,
            longitude = draft.longitude,
            placeId = draft.placeId,
            imageUrls = images,
            rating = draft.rating
        )
        return runCatching {
            val created = api.createPost(body).toDomain()
            cache.savePost(created)
            cache.clearDraft()
            created
        }.recoverCatching { err ->
            val user = authRepository.currentUser.value ?: LocalSeedData.demoUser
            val now = currentEpochMillis()
            val localId = "local-post-$now"
            val localPost = Post(
                id = localId,
                authorId = user.id,
                authorName = user.name,
                authorUsername = user.username,
                authorAvatarUrl = user.avatarUrl,
                placeId = draft.placeId,
                title = body.title,
                story = body.story,
                category = body.category,
                tags = tags,
                locationName = body.locationName,
                latitude = body.latitude,
                longitude = body.longitude,
                imageUrls = images,
                rating = body.rating,
                averageRating = body.rating.toDouble(),
                reviewCount = 0,
                likesCount = 0,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
            cache.savePost(localPost)
            cache.enqueueSyncAction(localId, "CREATE_POST", json.encodeToString(body))
            cache.clearDraft()
            localPost
        }
    }

    override suspend fun updatePost(postId: String, draft: PostDraft, uploadedImageUrls: List<String>): Result<Post> {
        val tags = draft.tagsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val images = (draft.imageUrls + uploadedImageUrls).distinct()
        val body = CreatePostBody(
            title = draft.title.trim(),
            story = draft.story.trim(),
            category = draft.category,
            tags = tags,
            locationName = draft.locationName.trim(),
            latitude = draft.latitude,
            longitude = draft.longitude,
            placeId = draft.placeId,
            imageUrls = images,
            rating = draft.rating
        )
        return runCatching {
            val updated = api.updatePost(postId, body).toDomain()
            cache.savePost(updated)
            cache.clearDraft()
            updated
        }.recoverCatching { err ->
            val base = cache.getPost(postId) ?: throw err
            val now = currentEpochMillis()
            val optimistic = base.copy(
                title = body.title,
                story = body.story,
                category = body.category,
                tags = tags,
                locationName = body.locationName,
                latitude = body.latitude,
                longitude = body.longitude,
                placeId = body.placeId,
                imageUrls = images,
                rating = body.rating,
                updatedAtEpochMs = now
            )
            cache.savePost(optimistic)
            cache.clearDraft()
            if (!postId.startsWith("local-post-")) {
                cache.enqueueSyncAction(
                    "upd-$postId-$now",
                    "UPDATE_POST",
                    json.encodeToString(PendingPostUpdate(postId, body))
                )
            }
            optimistic
        }
    }

    override suspend fun deletePost(postId: String): Result<Unit> {
        return runCatching {
            if (!postId.startsWith("local-post-")) {
                api.deletePost(postId)
            }
            cache.deletePost(postId)
        }.recoverCatching { err ->
            if (cache.getPost(postId) == null) throw err
            cache.deletePost(postId)
            if (!postId.startsWith("local-post-")) {
                cache.getPendingSyncActions()
                    .firstOrNull { it.id == postId && it.action_type == "CREATE_POST" }
                    ?.let { cache.deletePendingSyncAction(it.id) }
                cache.enqueueSyncAction("del-$postId", "DELETE_POST", postId)
            }
        }
    }

    override suspend fun uploadImage(image: PickedImage): Result<String> {
        return runCatching {
            val res = api.uploadMedia(
                MediaUploadBody(
                    fileName = image.fileName,
                    contentType = image.contentType,
                    base64Data = encodeBase64(image.bytes)
                )
            )
            res.url
        }.recoverCatching {
            image.previewUri ?: throw it
        }
    }

    override suspend fun saveDraft(draft: PostDraft) = cache.saveDraft(draft)
    override suspend fun loadDraft(): PostDraft? = cache.loadDraft()
    override suspend fun clearDraft() = cache.clearDraft()

    override suspend fun retryPendingSync(): Int {
        val pending = cache.getPendingSyncActions()
        var syncedCount = 0
        for (item in pending) {
            when (item.action_type) {
                "CREATE_POST" -> {
                    val body = runCatching { json.decodeFromString<CreatePostBody>(item.payload_json) }.getOrNull()
                    if (body != null) {
                        runCatching { api.createPost(body).toDomain() }.onSuccess { remotePost ->
                            cache.deletePost(item.id)
                            cache.savePost(remotePost)
                            cache.deletePendingSyncAction(item.id)
                            syncedCount++
                        }
                    }
                }
                "UPDATE_POST" -> {
                    val pending = runCatching { json.decodeFromString<PendingPostUpdate>(item.payload_json) }.getOrNull()
                    if (pending != null) {
                        runCatching { api.updatePost(pending.postId, pending.body).toDomain() }.onSuccess { remote ->
                            cache.savePost(remote)
                            cache.deletePendingSyncAction(item.id)
                            syncedCount++
                        }
                    }
                }
                "DELETE_POST" -> {
                    runCatching { api.deletePost(item.payload_json) }.onSuccess {
                        cache.deletePost(item.payload_json)
                        cache.deletePendingSyncAction(item.id)
                        syncedCount++
                    }
                }
                "TOGGLE_BOOKMARK" -> {
                    runCatching { api.toggleBookmark(item.payload_json) }.onSuccess { res ->
                        cache.setBookmark(item.payload_json, res.isBookmarked, "SYNCED")
                        cache.deletePendingSyncAction(item.id)
                        syncedCount++
                    }
                }
            }
        }
        return syncedCount
    }
}
