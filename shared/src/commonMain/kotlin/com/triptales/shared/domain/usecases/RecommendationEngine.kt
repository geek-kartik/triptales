package com.triptales.shared.domain.usecases

import com.triptales.shared.core.common.DistanceCalculator
import com.triptales.shared.domain.models.Post
import com.triptales.shared.domain.models.RecommendationsBundle
import kotlin.math.min

/**
 * Deterministic, explainable recommendation engine without external AI dependencies.
 */
object RecommendationEngine {
    fun recommend(
        posts: List<Post>,
        userInterests: List<String>,
        userLat: Double,
        userLng: Double,
        radiusKm: Double,
        nowEpochMs: Long
    ): RecommendationsBundle {
        val withDistance = posts.map { post ->
            val d = post.distanceKm ?: DistanceCalculator.haversineKm(userLat, userLng, post.latitude, post.longitude)
            post.copy(distanceKm = d)
        }

        val scored = withDistance.sortedByDescending { post ->
            scorePost(post, userInterests, nowEpochMs)
        }

        val nearby = withDistance
            .filter { (it.distanceKm ?: 0.0) <= radiusKm }
            .sortedBy { it.distanceKm ?: Double.MAX_VALUE }
            .ifEmpty { withDistance.sortedBy { it.distanceKm ?: Double.MAX_VALUE } }

        val trending = withDistance.sortedByDescending {
            it.likesCount * 2.0 + it.reviewCount * 3.0 + it.averageRating * 2.0
        }

        return RecommendationsBundle(
            nearby = nearby.take(5),
            trending = trending.take(5),
            storiesForYou = scored.take(8),
            basedOnInterests = userInterests
        )
    }

    fun scorePost(post: Post, userInterests: List<String>, nowEpochMs: Long): Double {
        val interestMatch = if (userInterests.any { it.equals(post.category, ignoreCase = true) }) 35.0 else 0.0
        val tagBonus = post.tags.count { tag ->
            userInterests.any { interest -> tag.contains(interest, ignoreCase = true) }
        } * 4.0
        val distanceScore = (25.0 - (post.distanceKm ?: 12.0)).coerceAtLeast(0.0)
        val ratingScore = post.averageRating * 6.0
        val popularityScore = min(post.likesCount.toDouble(), 100.0) * 0.25 + post.reviewCount * 1.5
        val ageHours = ((nowEpochMs - post.createdAtEpochMs).coerceAtLeast(0L)) / 3_600_000.0
        val recencyScore = (20.0 - ageHours * 0.2).coerceAtLeast(0.0)
        return interestMatch + tagBonus + distanceScore + ratingScore + popularityScore + recencyScore
    }
}
