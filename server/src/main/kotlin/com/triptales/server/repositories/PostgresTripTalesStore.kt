package com.triptales.server.repositories

import com.triptales.server.api.*
import kotlinx.serialization.json.Json
import java.sql.ResultSet
import java.util.UUID
import javax.sql.DataSource
import kotlin.math.min
import kotlin.math.roundToInt

class PostgresTripTalesStore(private val dataSource: DataSource) : TripTalesStore {
    override val modeName: String = "postgres-postgis"
    private val json = Json { ignoreUnknownKeys = true }

    fun seedIfEmpty() {
        dataSource.connection.use { conn ->
            val count = conn.createStatement().use { st ->
                st.executeQuery("SELECT COUNT(*) FROM users").use { rs ->
                    rs.next()
                    rs.getInt(1)
                }
            }
            if (count > 0) return

            ServerSeedData.users.forEach { u ->
                conn.prepareStatement(
                    "INSERT INTO users(id, name, username, email, bio, avatar_url, home_city, created_at_epoch_ms) VALUES (?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING"
                ).use { ps ->
                    ps.setString(1, u.id)
                    ps.setString(2, u.name)
                    ps.setString(3, u.username)
                    ps.setString(4, u.email)
                    ps.setString(5, u.bio)
                    ps.setString(6, u.avatarUrl)
                    ps.setString(7, u.homeCity)
                    ps.setLong(8, u.createdAtEpochMs)
                    ps.executeUpdate()
                }
                u.interests.forEach { cat ->
                    conn.prepareStatement(
                        "INSERT INTO user_interests(user_id, category) VALUES (?,?) ON CONFLICT DO NOTHING"
                    ).use { ps ->
                        ps.setString(1, u.id)
                        ps.setString(2, cat)
                        ps.executeUpdate()
                    }
                }
                conn.prepareStatement(
                    "INSERT INTO user_settings(user_id) VALUES (?) ON CONFLICT DO NOTHING"
                ).use { ps ->
                    ps.setString(1, u.id)
                    ps.executeUpdate()
                }
            }

            ServerSeedData.places.forEach { p ->
                conn.prepareStatement(
                    "INSERT INTO places(id, name, category, description, address, latitude, longitude, image_url, source, average_rating, review_count, created_at_epoch_ms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING"
                ).use { ps ->
                    ps.setString(1, p.id)
                    ps.setString(2, p.name)
                    ps.setString(3, p.category)
                    ps.setString(4, p.description)
                    ps.setString(5, p.address)
                    ps.setDouble(6, p.latitude)
                    ps.setDouble(7, p.longitude)
                    ps.setString(8, p.imageUrl)
                    ps.setString(9, p.source)
                    ps.setDouble(10, p.averageRating)
                    ps.setInt(11, p.reviewCount)
                    ps.setLong(12, System.currentTimeMillis())
                    ps.executeUpdate()
                }
            }

            ServerSeedData.posts.forEach { post ->
                conn.prepareStatement(
                    "INSERT INTO posts(id, author_id, place_id, title, story, category, tags_csv, location_name, latitude, longitude, image_urls_json, rating, likes_count, average_rating, review_count, created_at_epoch_ms, updated_at_epoch_ms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING"
                ).use { ps ->
                    ps.setString(1, post.id)
                    ps.setString(2, post.authorId)
                    ps.setString(3, post.placeId)
                    ps.setString(4, post.title)
                    ps.setString(5, post.story)
                    ps.setString(6, post.category)
                    ps.setString(7, post.tags.joinToString(","))
                    ps.setString(8, post.locationName)
                    ps.setDouble(9, post.latitude)
                    ps.setDouble(10, post.longitude)
                    ps.setString(11, json.encodeToString(post.imageUrls))
                    ps.setInt(12, post.rating)
                    ps.setInt(13, post.likesCount)
                    ps.setDouble(14, post.averageRating)
                    ps.setInt(15, post.reviewCount)
                    ps.setLong(16, post.createdAtEpochMs)
                    ps.setLong(17, post.updatedAtEpochMs)
                    ps.executeUpdate()
                }
            }

            ServerSeedData.reviews.forEach { rev ->
                conn.prepareStatement(
                    "INSERT INTO reviews(id, post_id, place_id, author_id, rating, comment, created_at_epoch_ms, updated_at_epoch_ms) VALUES (?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING"
                ).use { ps ->
                    ps.setString(1, rev.id)
                    ps.setString(2, rev.postId)
                    ps.setString(3, rev.placeId)
                    ps.setString(4, rev.authorId)
                    ps.setInt(5, rev.rating)
                    ps.setString(6, rev.comment)
                    ps.setLong(7, rev.createdAtEpochMs)
                    ps.setLong(8, rev.updatedAtEpochMs)
                    ps.executeUpdate()
                }
            }

            conn.prepareStatement(
                "INSERT INTO bookmarks(user_id, post_id, created_at_epoch_ms) VALUES ('user-alex', 'post-1', ?), ('user-alex', 'post-6', ?) ON CONFLICT DO NOTHING"
            ).use { ps ->
                val t = System.currentTimeMillis()
                ps.setLong(1, t)
                ps.setLong(2, t)
                ps.executeUpdate()
            }
        }
    }

    override fun getUser(userId: String): UserDto? {
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                """
                SELECT u.*,
                  (SELECT COUNT(*) FROM posts p WHERE p.author_id = u.id) AS posts_count,
                  (SELECT COUNT(*) FROM reviews r WHERE r.author_id = u.id) AS reviews_count,
                  (SELECT COUNT(*) FROM bookmarks b WHERE b.user_id = u.id) AS bookmarks_count
                FROM users u WHERE u.id = ?
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, userId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    val interests = mutableListOf<String>()
                    conn.prepareStatement("SELECT category FROM user_interests WHERE user_id = ?").use { ips ->
                        ips.setString(1, userId)
                        ips.executeQuery().use { irs -> while (irs.next()) interests += irs.getString(1) }
                    }
                    return UserDto(
                        id = rs.getString("id"),
                        name = rs.getString("name"),
                        username = rs.getString("username"),
                        email = rs.getString("email"),
                        bio = rs.getString("bio"),
                        avatarUrl = rs.getString("avatar_url"),
                        homeCity = rs.getString("home_city"),
                        interests = interests,
                        postsCount = rs.getInt("posts_count"),
                        reviewsCount = rs.getInt("reviews_count"),
                        bookmarksCount = rs.getInt("bookmarks_count"),
                        createdAtEpochMs = rs.getLong("created_at_epoch_ms")
                    )
                }
            }
        }
    }

    override fun demoLogin(username: String): AuthSessionDto {
        val clean = username.trim().lowercase().ifBlank { "alex_explorer" }
        dataSource.connection.use { conn ->
            conn.prepareStatement("SELECT id FROM users WHERE LOWER(username) = ?").use { ps ->
                ps.setString(1, clean)
                ps.executeQuery().use { rs ->
                    if (rs.next()) {
                        val id = rs.getString(1)
                        return AuthSessionDto("demo-token-$id", getUser(id)!!, isDemo = true)
                    }
                }
            }
        }
        val fallback = getUser("user-alex") ?: error("Seeded demo user missing")
        return AuthSessionDto("demo-token-${fallback.id}", fallback, isDemo = true)
    }

    override fun updateProfile(userId: String, request: UpdateProfileRequest): UserDto {
        if (request.name.trim().length < 2) {
            throw DomainException("VALIDATION_ERROR", "Display name must be at least 2 characters.", 400)
        }
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                "UPDATE users SET name = ?, bio = ?, home_city = ?, avatar_url = COALESCE(?, avatar_url) WHERE id = ?"
            ).use { ps ->
                ps.setString(1, request.name.trim())
                ps.setString(2, request.bio.trim())
                ps.setString(3, request.homeCity.trim())
                ps.setString(4, request.avatarUrl)
                ps.setString(5, userId)
                if (ps.executeUpdate() == 0) throw DomainException("NOT_FOUND", "User not found", 404)
            }
        }
        return getUser(userId)!!
    }

    override fun getSettings(userId: String): UserSettingsDto {
        dataSource.connection.use { conn ->
            conn.prepareStatement("SELECT * FROM user_settings WHERE user_id = ?").use { ps ->
                ps.setString(1, userId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return UserSettingsDto()
                    return UserSettingsDto(
                        discoveryRadiusKm = rs.getDouble("discovery_radius_km"),
                        locationEnabled = rs.getBoolean("location_enabled"),
                        themeMode = rs.getString("theme_mode"),
                        profilePublic = rs.getBoolean("profile_public"),
                        showExactDistance = rs.getBoolean("show_exact_distance"),
                        notifications = NotificationPreferencesDto(
                            notifyNearbyPosts = rs.getBoolean("notify_nearby_posts"),
                            notifyReviews = rs.getBoolean("notify_reviews"),
                            notifyRecommendations = rs.getBoolean("notify_recommendations")
                        ),
                        deletionRequested = rs.getBoolean("deletion_requested")
                    )
                }
            }
        }
    }

    override fun updateSettings(userId: String, settings: UserSettingsDto): UserSettingsDto {
        val clamped = settings.copy(discoveryRadiusKm = settings.discoveryRadiusKm.coerceIn(1.0, 200.0))
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                """
                INSERT INTO user_settings(user_id, discovery_radius_km, location_enabled, theme_mode, profile_public, show_exact_distance, notify_nearby_posts, notify_reviews, notify_recommendations, deletion_requested)
                VALUES (?,?,?,?,?,?,?,?,?,?)
                ON CONFLICT (user_id) DO UPDATE SET
                    discovery_radius_km = EXCLUDED.discovery_radius_km,
                    location_enabled = EXCLUDED.location_enabled,
                    theme_mode = EXCLUDED.theme_mode,
                    profile_public = EXCLUDED.profile_public,
                    show_exact_distance = EXCLUDED.show_exact_distance,
                    notify_nearby_posts = EXCLUDED.notify_nearby_posts,
                    notify_reviews = EXCLUDED.notify_reviews,
                    notify_recommendations = EXCLUDED.notify_recommendations,
                    deletion_requested = EXCLUDED.deletion_requested
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, userId)
                ps.setDouble(2, clamped.discoveryRadiusKm)
                ps.setBoolean(3, clamped.locationEnabled)
                ps.setString(4, clamped.themeMode)
                ps.setBoolean(5, clamped.profilePublic)
                ps.setBoolean(6, clamped.showExactDistance)
                ps.setBoolean(7, clamped.notifications.notifyNearbyPosts)
                ps.setBoolean(8, clamped.notifications.notifyReviews)
                ps.setBoolean(9, clamped.notifications.notifyRecommendations)
                ps.setBoolean(10, clamped.deletionRequested)
                ps.executeUpdate()
            }
        }
        return clamped
    }

    override fun updateNotificationPreferences(userId: String, prefs: NotificationPreferencesDto): UserSettingsDto =
        updateSettings(userId, getSettings(userId).copy(notifications = prefs))

    override fun updateInterests(userId: String, interests: List<String>): UserDto {
        val clean = interests.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        dataSource.connection.use { conn ->
            conn.prepareStatement("DELETE FROM user_interests WHERE user_id = ?").use { ps ->
                ps.setString(1, userId)
                ps.executeUpdate()
            }
            clean.forEach { cat ->
                conn.prepareStatement("INSERT INTO user_interests(user_id, category) VALUES (?,?) ON CONFLICT DO NOTHING").use { ps ->
                    ps.setString(1, userId)
                    ps.setString(2, cat)
                    ps.executeUpdate()
                }
            }
        }
        return getUser(userId) ?: throw DomainException("NOT_FOUND", "User not found", 404)
    }

    override fun requestAccountDeletion(userId: String): ActionMessageDto {
        updateSettings(userId, getSettings(userId).copy(deletionRequested = true))
        return ActionMessageDto("Account deletion request recorded.")
    }

    private fun mapPost(rs: ResultSet): PostDto {
        val imgs = runCatching { json.decodeFromString<List<String>>(rs.getString("image_urls_json")) }
            .getOrDefault(emptyList())
        val tags = rs.getString("tags_csv").split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return PostDto(
            id = rs.getString("id"),
            authorId = rs.getString("author_id"),
            authorName = rs.getString("author_name"),
            authorUsername = rs.getString("author_username"),
            authorAvatarUrl = rs.getString("author_avatar_url"),
            placeId = rs.getString("place_id"),
            title = rs.getString("title"),
            story = rs.getString("story"),
            category = rs.getString("category"),
            tags = tags,
            locationName = rs.getString("location_name"),
            latitude = rs.getDouble("latitude"),
            longitude = rs.getDouble("longitude"),
            distanceKm = (rs.getDouble("distance_km") * 100.0).roundToInt() / 100.0,
            imageUrls = imgs,
            rating = rs.getInt("rating"),
            averageRating = rs.getDouble("average_rating"),
            reviewCount = rs.getInt("review_count"),
            likesCount = rs.getInt("likes_count"),
            isLiked = rs.getBoolean("is_liked"),
            isBookmarked = rs.getBoolean("is_bookmarked"),
            createdAtEpochMs = rs.getLong("created_at_epoch_ms"),
            updatedAtEpochMs = rs.getLong("updated_at_epoch_ms")
        )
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
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 50)
        val offset = (safePage - 1) * safeSize
        val orderClause = when (filter.lowercase()) {
            "nearby" -> "distance_km ASC"
            "trending" -> "(p.likes_count * 2 + p.review_count * 3 + p.average_rating) DESC"
            else -> "p.created_at_epoch_ms DESC"
        }
        val useRadius = filter.equals("nearby", ignoreCase = true)
        val hasCategory = !category.isNullOrBlank() && !category.equals("All", ignoreCase = true)

        dataSource.connection.use { conn ->
            val sql = """
                SELECT p.*, u.name AS author_name, u.username AS author_username, u.avatar_url AS author_avatar_url,
                    (ST_Distance(p.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) / 1000.0) AS distance_km,
                    EXISTS(SELECT 1 FROM post_likes pl WHERE pl.post_id = p.id AND pl.user_id = ?) AS is_liked,
                    EXISTS(SELECT 1 FROM bookmarks b WHERE b.post_id = p.id AND b.user_id = ?) AS is_bookmarked
                FROM posts p
                JOIN users u ON u.id = p.author_id
                WHERE NOT EXISTS (SELECT 1 FROM hidden_posts hp WHERE hp.post_id = p.id AND hp.user_id = ?)
                  AND NOT EXISTS (SELECT 1 FROM blocked_users bu WHERE bu.blocked_user_id = p.author_id AND bu.user_id = ?)
                  ${if (hasCategory) "AND LOWER(p.category) = LOWER(?)" else ""}
                  ${if (useRadius) "AND ST_DWithin(p.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)" else ""}
                ORDER BY $orderClause
            """.trimIndent()

            conn.prepareStatement(sql).use { ps ->
                var idx = 1
                ps.setDouble(idx++, lng)
                ps.setDouble(idx++, lat)
                ps.setString(idx++, viewerId ?: "")
                ps.setString(idx++, viewerId ?: "")
                ps.setString(idx++, viewerId ?: "")
                ps.setString(idx++, viewerId ?: "")
                if (hasCategory) ps.setString(idx++, category!!)
                if (useRadius) {
                    ps.setDouble(idx++, lng)
                    ps.setDouble(idx++, lat)
                    ps.setDouble(idx, radiusKm * 1000.0)
                }
                val all = mutableListOf<PostDto>()
                ps.executeQuery().use { rs -> while (rs.next()) all += mapPost(rs) }
                val slice = if (offset < all.size) all.subList(offset, min(offset + safeSize, all.size)) else emptyList()
                return PagedResponse(slice, safePage, safeSize, all.size, offset + slice.size < all.size)
            }
        }
    }

    override fun getPost(postId: String, viewerId: String?, lat: Double, lng: Double): PostDto? {
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                """
                SELECT p.*, u.name AS author_name, u.username AS author_username, u.avatar_url AS author_avatar_url,
                    (ST_Distance(p.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) / 1000.0) AS distance_km,
                    EXISTS(SELECT 1 FROM post_likes pl WHERE pl.post_id = p.id AND pl.user_id = ?) AS is_liked,
                    EXISTS(SELECT 1 FROM bookmarks b WHERE b.post_id = p.id AND b.user_id = ?) AS is_bookmarked
                FROM posts p
                JOIN users u ON u.id = p.author_id
                WHERE p.id = ?
                """.trimIndent()
            ).use { ps ->
                ps.setDouble(1, lng)
                ps.setDouble(2, lat)
                ps.setString(3, viewerId ?: "")
                ps.setString(4, viewerId ?: "")
                ps.setString(5, postId)
                ps.executeQuery().use { rs -> return if (rs.next()) mapPost(rs) else null }
            }
        }
    }

    override fun createPost(userId: String, request: CreatePostRequest): PostDto {
        PostValidator.validateCreateOrUpdate(
            request.title, request.story, request.category,
            request.locationName, request.latitude, request.longitude, request.rating
        )
        val id = "post-${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                "INSERT INTO posts(id, author_id, place_id, title, story, category, tags_csv, location_name, latitude, longitude, image_urls_json, rating, likes_count, average_rating, review_count, created_at_epoch_ms, updated_at_epoch_ms) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,0,?,0,?,?)"
            ).use { ps ->
                ps.setString(1, id)
                ps.setString(2, userId)
                ps.setString(3, request.placeId)
                ps.setString(4, request.title.trim())
                ps.setString(5, request.story.trim())
                ps.setString(6, request.category.trim())
                ps.setString(7, request.tags.joinToString(","))
                ps.setString(8, request.locationName.trim())
                ps.setDouble(9, request.latitude)
                ps.setDouble(10, request.longitude)
                ps.setString(11, json.encodeToString(request.imageUrls))
                ps.setInt(12, request.rating)
                ps.setDouble(13, request.rating.toDouble())
                ps.setLong(14, now)
                ps.setLong(15, now)
                ps.executeUpdate()
            }
        }
        return getPost(id, userId, request.latitude, request.longitude)!!
    }

    override fun updatePost(userId: String, postId: String, request: UpdatePostRequest): PostDto {
        val existing = getPost(postId, userId, request.latitude, request.longitude)
            ?: throw DomainException("NOT_FOUND", "Post not found", 404)
        if (existing.authorId != userId) {
            throw DomainException("FORBIDDEN", "Only the post author can edit this post.", 403)
        }
        PostValidator.validateCreateOrUpdate(
            request.title, request.story, request.category,
            request.locationName, request.latitude, request.longitude, request.rating
        )
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                "UPDATE posts SET place_id = ?, title = ?, story = ?, category = ?, tags_csv = ?, location_name = ?, latitude = ?, longitude = ?, image_urls_json = ?, rating = ?, updated_at_epoch_ms = ? WHERE id = ?"
            ).use { ps ->
                ps.setString(1, request.placeId)
                ps.setString(2, request.title.trim())
                ps.setString(3, request.story.trim())
                ps.setString(4, request.category.trim())
                ps.setString(5, request.tags.joinToString(","))
                ps.setString(6, request.locationName.trim())
                ps.setDouble(7, request.latitude)
                ps.setDouble(8, request.longitude)
                ps.setString(9, json.encodeToString(request.imageUrls))
                ps.setInt(10, request.rating)
                ps.setLong(11, System.currentTimeMillis())
                ps.setString(12, postId)
                ps.executeUpdate()
            }
        }
        return getPost(postId, userId, request.latitude, request.longitude)!!
    }

    override fun deletePost(userId: String, postId: String) {
        dataSource.connection.use { conn ->
            conn.prepareStatement("SELECT author_id FROM posts WHERE id = ?").use { ps ->
                ps.setString(1, postId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) throw DomainException("NOT_FOUND", "Post not found", 404)
                    if (rs.getString(1) != userId) throw DomainException("FORBIDDEN", "Only the post author can delete this post.", 403)
                }
            }
            conn.prepareStatement("DELETE FROM posts WHERE id = ?").use { ps ->
                ps.setString(1, postId)
                ps.executeUpdate()
            }
        }
    }

    override fun toggleLike(userId: String, postId: String): LikeToggleResponse {
        dataSource.connection.use { conn ->
            val exists = conn.prepareStatement("SELECT 1 FROM post_likes WHERE user_id = ? AND post_id = ?").use { ps ->
                ps.setString(1, userId)
                ps.setString(2, postId)
                ps.executeQuery().use { it.next() }
            }
            if (exists) {
                conn.prepareStatement("DELETE FROM post_likes WHERE user_id = ? AND post_id = ?").use { ps ->
                    ps.setString(1, userId); ps.setString(2, postId); ps.executeUpdate()
                }
                conn.prepareStatement("UPDATE posts SET likes_count = GREATEST(likes_count - 1, 0) WHERE id = ?").use { ps ->
                    ps.setString(1, postId); ps.executeUpdate()
                }
            } else {
                conn.prepareStatement("INSERT INTO post_likes(user_id, post_id, created_at_epoch_ms) VALUES (?,?,?)").use { ps ->
                    ps.setString(1, userId); ps.setString(2, postId); ps.setLong(3, System.currentTimeMillis()); ps.executeUpdate()
                }
                conn.prepareStatement("UPDATE posts SET likes_count = likes_count + 1 WHERE id = ?").use { ps ->
                    ps.setString(1, postId); ps.executeUpdate()
                }
            }
            val count = conn.prepareStatement("SELECT likes_count FROM posts WHERE id = ?").use { ps ->
                ps.setString(1, postId)
                ps.executeQuery().use { if (it.next()) it.getInt(1) else 0 }
            }
            return LikeToggleResponse(postId, !exists, count)
        }
    }

    override fun toggleBookmark(userId: String, postId: String): BookmarkToggleResponse {
        dataSource.connection.use { conn ->
            val exists = conn.prepareStatement("SELECT 1 FROM bookmarks WHERE user_id = ? AND post_id = ?").use { ps ->
                ps.setString(1, userId); ps.setString(2, postId)
                ps.executeQuery().use { it.next() }
            }
            if (exists) {
                conn.prepareStatement("DELETE FROM bookmarks WHERE user_id = ? AND post_id = ?").use { ps ->
                    ps.setString(1, userId); ps.setString(2, postId); ps.executeUpdate()
                }
            } else {
                conn.prepareStatement("INSERT INTO bookmarks(user_id, post_id, created_at_epoch_ms) VALUES (?,?,?)").use { ps ->
                    ps.setString(1, userId); ps.setString(2, postId); ps.setLong(3, System.currentTimeMillis()); ps.executeUpdate()
                }
            }
            return BookmarkToggleResponse(postId, !exists)
        }
    }

    override fun getBookmarks(userId: String, lat: Double, lng: Double): List<PostDto> {
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                """
                SELECT p.*, u.name AS author_name, u.username AS author_username, u.avatar_url AS author_avatar_url,
                    (ST_Distance(p.location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) / 1000.0) AS distance_km,
                    EXISTS(SELECT 1 FROM post_likes pl WHERE pl.post_id = p.id AND pl.user_id = ?) AS is_liked,
                    TRUE AS is_bookmarked
                FROM bookmarks b
                JOIN posts p ON p.id = b.post_id
                JOIN users u ON u.id = p.author_id
                WHERE b.user_id = ?
                ORDER BY b.created_at_epoch_ms DESC
                """.trimIndent()
            ).use { ps ->
                ps.setDouble(1, lng); ps.setDouble(2, lat); ps.setString(3, userId); ps.setString(4, userId)
                val list = mutableListOf<PostDto>()
                ps.executeQuery().use { rs -> while (rs.next()) list += mapPost(rs) }
                return list
            }
        }
    }

    override fun getNearbyPlaces(lat: Double, lng: Double, radiusKm: Double, category: String?): List<PlaceDto> {
        dataSource.connection.use { conn ->
            val hasCategory = !category.isNullOrBlank()
            conn.prepareStatement(
                """
                SELECT *, (ST_Distance(location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) / 1000.0) AS distance_km
                FROM places
                WHERE ST_DWithin(location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography, ?)
                ${if (hasCategory) "AND LOWER(category) = LOWER(?)" else ""}
                ORDER BY distance_km ASC
                """.trimIndent()
            ).use { ps ->
                var idx = 1
                ps.setDouble(idx++, lng); ps.setDouble(idx++, lat)
                ps.setDouble(idx++, lng); ps.setDouble(idx++, lat); ps.setDouble(idx++, radiusKm * 1000.0)
                if (hasCategory) ps.setString(idx, category!!)
                val out = mutableListOf<PlaceDto>()
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        out += PlaceDto(
                            id = rs.getString("id"),
                            name = rs.getString("name"),
                            category = rs.getString("category"),
                            description = rs.getString("description"),
                            address = rs.getString("address"),
                            latitude = rs.getDouble("latitude"),
                            longitude = rs.getDouble("longitude"),
                            imageUrl = rs.getString("image_url"),
                            source = rs.getString("source"),
                            distanceKm = (rs.getDouble("distance_km") * 100.0).roundToInt() / 100.0,
                            averageRating = rs.getDouble("average_rating"),
                            reviewCount = rs.getInt("review_count")
                        )
                    }
                }
                return out
            }
        }
    }

    override fun getPlace(placeId: String, lat: Double, lng: Double): PlaceDto? {
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                "SELECT *, (ST_Distance(location, ST_SetSRID(ST_MakePoint(?, ?), 4326)::geography) / 1000.0) AS distance_km FROM places WHERE id = ?"
            ).use { ps ->
                ps.setDouble(1, lng); ps.setDouble(2, lat); ps.setString(3, placeId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    return PlaceDto(
                        id = rs.getString("id"),
                        name = rs.getString("name"),
                        category = rs.getString("category"),
                        description = rs.getString("description"),
                        address = rs.getString("address"),
                        latitude = rs.getDouble("latitude"),
                        longitude = rs.getDouble("longitude"),
                        imageUrl = rs.getString("image_url"),
                        source = rs.getString("source"),
                        distanceKm = (rs.getDouble("distance_km") * 100.0).roundToInt() / 100.0,
                        averageRating = rs.getDouble("average_rating"),
                        reviewCount = rs.getInt("review_count")
                    )
                }
            }
        }
    }

    override fun getPostsForPlace(placeId: String, viewerId: String?, lat: Double, lng: Double): List<PostDto> {
        return getFeed(viewerId, "recent", lat, lng, 500.0, null, 1, 50).items.filter { it.placeId == placeId }
    }

    override fun search(viewerId: String?, query: String, category: String?, lat: Double, lng: Double): SearchResultsDto {
        val q = query.trim().lowercase()
        val places = getNearbyPlaces(lat, lng, 500.0, category)
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.description.lowercase().contains(q) || it.category.lowercase().contains(q) }
        val posts = getFeed(viewerId, "recent", lat, lng, 500.0, category, 1, 50).items
            .filter { q.isEmpty() || it.title.lowercase().contains(q) || it.story.lowercase().contains(q) || it.locationName.lowercase().contains(q) }
        val cats = ServerSeedData.categories.filter { q.isEmpty() || it.lowercase().contains(q) }
        return SearchResultsDto(query, places, posts, cats, "DEMO")
    }

    override fun getReviewsForPost(postId: String): List<ReviewDto> {
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                """
                SELECT r.*, u.name AS author_name, u.username AS author_username, u.avatar_url AS author_avatar_url
                FROM reviews r JOIN users u ON u.id = r.author_id
                WHERE r.post_id = ? ORDER BY r.created_at_epoch_ms DESC
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, postId)
                val out = mutableListOf<ReviewDto>()
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        out += ReviewDto(
                            id = rs.getString("id"),
                            postId = rs.getString("post_id"),
                            placeId = rs.getString("place_id"),
                            authorId = rs.getString("author_id"),
                            authorName = rs.getString("author_name"),
                            authorUsername = rs.getString("author_username"),
                            authorAvatarUrl = rs.getString("author_avatar_url"),
                            rating = rs.getInt("rating"),
                            comment = rs.getString("comment"),
                            createdAtEpochMs = rs.getLong("created_at_epoch_ms"),
                            updatedAtEpochMs = rs.getLong("updated_at_epoch_ms")
                        )
                    }
                }
                return out
            }
        }
    }

    private fun refreshPostRatingStats(postId: String) {
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                """
                UPDATE posts SET
                  review_count = (SELECT COUNT(*) FROM reviews WHERE post_id = ?),
                  average_rating = COALESCE((SELECT ROUND(AVG(rating)::numeric, 1)::double precision FROM reviews WHERE post_id = ?), rating::double precision)
                WHERE id = ?
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, postId); ps.setString(2, postId); ps.setString(3, postId)
                ps.executeUpdate()
            }
        }
    }

    override fun createReview(userId: String, postId: String, request: CreateReviewRequest): ReviewDto {
        if (request.rating !in 1..5) throw DomainException("VALIDATION_ERROR", "Rating must be 1 to 5.", 400)
        if (request.comment.trim().length < 3) throw DomainException("VALIDATION_ERROR", "Review comment too short.", 400)
        val id = "rev-${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        dataSource.connection.use { conn ->
            conn.prepareStatement("SELECT 1 FROM reviews WHERE post_id = ? AND author_id = ?").use { ps ->
                ps.setString(1, postId); ps.setString(2, userId)
                ps.executeQuery().use { if (it.next()) throw DomainException("DUPLICATE_REVIEW", "You already reviewed this post.", 409) }
            }
            conn.prepareStatement(
                "INSERT INTO reviews(id, post_id, place_id, author_id, rating, comment, created_at_epoch_ms, updated_at_epoch_ms) VALUES (?,?,?,?,?,?,?,?)"
            ).use { ps ->
                ps.setString(1, id); ps.setString(2, postId); ps.setString(3, request.placeId)
                ps.setString(4, userId); ps.setInt(5, request.rating); ps.setString(6, request.comment.trim())
                ps.setLong(7, now); ps.setLong(8, now)
                ps.executeUpdate()
            }
        }
        refreshPostRatingStats(postId)
        return getReviewsForPost(postId).first { it.id == id }
    }

    override fun updateReview(userId: String, postId: String, reviewId: String, request: UpdateReviewRequest): ReviewDto {
        if (request.rating !in 1..5) throw DomainException("VALIDATION_ERROR", "Rating must be 1 to 5.", 400)
        dataSource.connection.use { conn ->
            conn.prepareStatement("SELECT author_id FROM reviews WHERE id = ? AND post_id = ?").use { ps ->
                ps.setString(1, reviewId); ps.setString(2, postId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) throw DomainException("NOT_FOUND", "Review not found", 404)
                    if (rs.getString(1) != userId) throw DomainException("FORBIDDEN", "Only review author can edit.", 403)
                }
            }
            conn.prepareStatement("UPDATE reviews SET rating = ?, comment = ?, updated_at_epoch_ms = ? WHERE id = ?").use { ps ->
                ps.setInt(1, request.rating); ps.setString(2, request.comment.trim())
                ps.setLong(3, System.currentTimeMillis()); ps.setString(4, reviewId)
                ps.executeUpdate()
            }
        }
        refreshPostRatingStats(postId)
        return getReviewsForPost(postId).first { it.id == reviewId }
    }

    override fun deleteReview(userId: String, postId: String, reviewId: String) {
        dataSource.connection.use { conn ->
            conn.prepareStatement("SELECT author_id FROM reviews WHERE id = ? AND post_id = ?").use { ps ->
                ps.setString(1, reviewId); ps.setString(2, postId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) throw DomainException("NOT_FOUND", "Review not found", 404)
                    if (rs.getString(1) != userId) throw DomainException("FORBIDDEN", "Only review author can delete.", 403)
                }
            }
            conn.prepareStatement("DELETE FROM reviews WHERE id = ?").use { ps ->
                ps.setString(1, reviewId); ps.executeUpdate()
            }
        }
        refreshPostRatingStats(postId)
    }

    override fun getRecommendations(userId: String?, lat: Double, lng: Double, radiusKm: Double): RecommendationResponseDto {
        val interests = userId?.let { getUser(it)?.interests } ?: listOf("Hidden Gems", "Food", "Photography")
        val all = getFeed(userId, "recent", lat, lng, 500.0, null, 1, 50).items
        val nearby = getFeed(userId, "nearby", lat, lng, radiusKm, null, 1, 5).items
        val trending = getFeed(userId, "trending", lat, lng, 500.0, null, 1, 5).items
        val stories = all.sortedByDescending { p ->
            (if (interests.any { it.equals(p.category, ignoreCase = true) }) 35.0 else 0.0) +
                (25.0 - (p.distanceKm ?: 10.0)).coerceAtLeast(0.0) +
                p.averageRating * 6.0 + p.likesCount * 0.25
        }.take(6)
        return RecommendationResponseDto(nearby, trending, stories, interests)
    }

    override fun submitReport(userId: String, request: CreateReportRequest): ReportDto {
        val id = "rep-${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()
        dataSource.connection.use { conn ->
            conn.prepareStatement(
                "INSERT INTO reports(id, reporter_id, target_type, target_id, reason, description, status, created_at_epoch_ms) VALUES (?,?,?,?,?,?,?,?)"
            ).use { ps ->
                ps.setString(1, id); ps.setString(2, userId); ps.setString(3, request.targetType)
                ps.setString(4, request.targetId); ps.setString(5, request.reason)
                ps.setString(6, request.description.trim()); ps.setString(7, "SUBMITTED"); ps.setLong(8, now)
                ps.executeUpdate()
            }
            if (request.hidePost && request.targetType.equals("POST", ignoreCase = true)) {
                conn.prepareStatement("INSERT INTO hidden_posts(user_id, post_id) VALUES (?,?) ON CONFLICT DO NOTHING").use { ps ->
                    ps.setString(1, userId); ps.setString(2, request.targetId); ps.executeUpdate()
                }
            }
            if (!request.blockUserId.isNullOrBlank()) {
                conn.prepareStatement("INSERT INTO blocked_users(user_id, blocked_user_id) VALUES (?,?) ON CONFLICT DO NOTHING").use { ps ->
                    ps.setString(1, userId); ps.setString(2, request.blockUserId); ps.executeUpdate()
                }
            }
        }
        return ReportDto(id, userId, request.targetType, request.targetId, request.reason, request.description.trim(), "SUBMITTED", now)
    }

    override fun getMyReports(userId: String): List<ReportDto> {
        dataSource.connection.use { conn ->
            conn.prepareStatement("SELECT * FROM reports WHERE reporter_id = ? ORDER BY created_at_epoch_ms DESC").use { ps ->
                ps.setString(1, userId)
                val out = mutableListOf<ReportDto>()
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        out += ReportDto(
                            id = rs.getString("id"),
                            reporterId = rs.getString("reporter_id"),
                            targetType = rs.getString("target_type"),
                            targetId = rs.getString("target_id"),
                            reason = rs.getString("reason"),
                            description = rs.getString("description"),
                            status = rs.getString("status"),
                            createdAtEpochMs = rs.getLong("created_at_epoch_ms")
                        )
                    }
                }
                return out
            }
        }
    }
}
