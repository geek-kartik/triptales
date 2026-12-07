package com.triptales.shared.core.network

import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.common.RedactingLogger
import com.triptales.shared.core.storage.SecureTokenStorage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.*
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

class ApiException(
    val code: String,
    override val message: String,
    val statusCode: Int = 500
) : RuntimeException(message)

class TripTalesApiClient(
    private val config: AppConfig,
    private val tokenStorage: SecureTokenStorage,
    engine: HttpClientEngine? = null
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val httpClient: HttpClient = if (engine != null) {
        HttpClient(engine) { configureClient() }
    } else {
        HttpClient { configureClient() }
    }

    private fun io.ktor.client.HttpClientConfig<*>.configureClient() {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            requestTimeoutMillis = config.requestTimeoutMs
            connectTimeoutMillis = 5_000L
            socketTimeoutMillis = config.requestTimeoutMs
        }
        install(HttpRequestRetry) {
            retryOnServerErrors(maxRetries = 2)
            retryOnException(maxRetries = 1, retryOnTimeout = true)
            exponentialDelay()
        }
        install(Logging) {
            level = LogLevel.INFO
            logger = object : Logger {
                override fun log(message: String) {
                    RedactingLogger.info("HTTP", message)
                }
            }
            sanitizeHeader { header -> header.equals(HttpHeaders.Authorization, ignoreCase = true) }
        }
        defaultRequest {
            url(config.baseUrl)
            tokenStorage.getToken()?.let { token ->
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
    }

    private fun <T> unwrap(envelope: ApiEnvelope<T>): T {
        if (!envelope.success || envelope.data == null) {
            throw ApiException(
                code = envelope.error?.code ?: "API_ERROR",
                message = envelope.error?.message ?: "Request failed"
            )
        }
        return envelope.data
    }

    suspend fun demoLogin(username: String): AuthSessionDto {
        val env: ApiEnvelope<AuthSessionDto> = httpClient.post("/api/v1/auth/demo-login") {
            contentType(ContentType.Application.Json)
            setBody(DemoLoginBody(username))
        }.body()
        return unwrap(env)
    }

    suspend fun logout() {
        httpClient.post("/api/v1/auth/logout")
    }

    suspend fun getMe(): UserDto = unwrap(httpClient.get("/api/v1/users/me").body())

    suspend fun updateProfile(body: UpdateProfileBody): UserDto =
        unwrap(
            httpClient.put("/api/v1/users/me") {
                contentType(ContentType.Application.Json)
                setBody(body)
            }.body()
        )

    suspend fun getSettings(): UserSettingsDto = unwrap(httpClient.get("/api/v1/users/me/settings").body())

    suspend fun updateSettings(settings: UserSettingsDto): UserSettingsDto =
        unwrap(
            httpClient.put("/api/v1/users/me/settings") {
                contentType(ContentType.Application.Json)
                setBody(settings)
            }.body()
        )

    suspend fun updateInterests(interests: List<String>): UserDto =
        unwrap(
            httpClient.put("/api/v1/users/me/interests") {
                contentType(ContentType.Application.Json)
                setBody(UpdateInterestsBody(interests))
            }.body()
        )

    suspend fun deleteAccount(): ActionMessageDto =
        unwrap(httpClient.delete("/api/v1/users/me").body())

    suspend fun getFeed(
        filter: String,
        lat: Double,
        lng: Double,
        radiusKm: Double,
        category: String?,
        page: Int,
        pageSize: Int
    ): PagedDto<PostDto> = unwrap(
        httpClient.get("/api/v1/feed") {
            parameter("filter", filter)
            parameter("lat", lat)
            parameter("lng", lng)
            parameter("radiusKm", radiusKm)
            if (!category.isNullOrBlank()) parameter("category", category)
            parameter("page", page)
            parameter("pageSize", pageSize)
        }.body()
    )

    suspend fun getPost(postId: String, lat: Double, lng: Double): PostDto = unwrap(
        httpClient.get("/api/v1/posts/$postId") {
            parameter("lat", lat)
            parameter("lng", lng)
        }.body()
    )

    suspend fun createPost(body: CreatePostBody): PostDto = unwrap(
        httpClient.post("/api/v1/posts") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.body()
    )

    suspend fun updatePost(postId: String, body: CreatePostBody): PostDto = unwrap(
        httpClient.put("/api/v1/posts/$postId") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.body()
    )

    suspend fun deletePost(postId: String): ActionMessageDto =
        unwrap(httpClient.delete("/api/v1/posts/$postId").body())

    suspend fun toggleLike(postId: String): LikeToggleDto =
        unwrap(httpClient.post("/api/v1/posts/$postId/like").body())

    suspend fun toggleBookmark(postId: String): BookmarkToggleDto =
        unwrap(httpClient.post("/api/v1/posts/$postId/bookmark").body())

    suspend fun getBookmarks(lat: Double, lng: Double): List<PostDto> = unwrap(
        httpClient.get("/api/v1/bookmarks") {
            parameter("lat", lat)
            parameter("lng", lng)
        }.body()
    )

    suspend fun getNearbyPlaces(lat: Double, lng: Double, radiusKm: Double, category: String?): List<PlaceDto> = unwrap(
        httpClient.get("/api/v1/places/nearby") {
            parameter("lat", lat)
            parameter("lng", lng)
            parameter("radiusKm", radiusKm)
            if (!category.isNullOrBlank()) parameter("category", category)
        }.body()
    )

    suspend fun getPlace(placeId: String, lat: Double, lng: Double): PlaceDto = unwrap(
        httpClient.get("/api/v1/places/$placeId") {
            parameter("lat", lat)
            parameter("lng", lng)
        }.body()
    )

    suspend fun getPlacePosts(placeId: String, lat: Double, lng: Double): List<PostDto> = unwrap(
        httpClient.get("/api/v1/places/$placeId/posts") {
            parameter("lat", lat)
            parameter("lng", lng)
        }.body()
    )

    suspend fun search(query: String, category: String?, lat: Double, lng: Double): SearchResultsDto = unwrap(
        httpClient.get("/api/v1/search") {
            parameter("q", query)
            if (!category.isNullOrBlank()) parameter("category", category)
            parameter("lat", lat)
            parameter("lng", lng)
        }.body()
    )

    suspend fun getComments(postId: String): List<CommentDto> =
        unwrap(httpClient.get("/api/v1/posts/$postId/comments").body())

    suspend fun createComment(postId: String, body: CreateCommentBody): CommentDto = unwrap(
        httpClient.post("/api/v1/posts/$postId/comments") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.body()
    )

    suspend fun updateComment(postId: String, commentId: String, body: UpdateCommentBody): CommentDto = unwrap(
        httpClient.put("/api/v1/posts/$postId/comments/$commentId") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.body()
    )

    suspend fun deleteComment(postId: String, commentId: String): ActionMessageDto =
        unwrap(httpClient.delete("/api/v1/posts/$postId/comments/$commentId").body())

    suspend fun getRecommendations(lat: Double, lng: Double, radiusKm: Double): RecommendationResponseDto = unwrap(
        httpClient.get("/api/v1/recommendations") {
            parameter("lat", lat)
            parameter("lng", lng)
            parameter("radiusKm", radiusKm)
        }.body()
    )

    suspend fun submitReport(body: CreateReportBody): ReportDto = unwrap(
        httpClient.post("/api/v1/reports") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }.body()
    )

    suspend fun getMyReports(): List<ReportDto> =
        unwrap(httpClient.get("/api/v1/reports/mine").body())

    suspend fun uploadMedia(body: MediaUploadBody): MediaUploadDto {
        val dto: MediaUploadDto = unwrap(
            httpClient.post("/api/v1/media/upload") {
                contentType(ContentType.Application.Json)
                setBody(body)
            }.body()
        )
        return if (dto.url.startsWith("/")) {
            dto.copy(url = "${config.baseUrl.trimEnd('/')}${dto.url}")
        } else {
            dto
        }
    }

    suspend fun geocode(query: String): List<GeocodeResultDto> = unwrap(
        httpClient.get("/api/v1/geocode") {
            parameter("q", query)
        }.body()
    )
}
