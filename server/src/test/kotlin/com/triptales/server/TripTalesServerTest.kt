package com.triptales.server

import com.triptales.server.api.*
import com.triptales.server.config.ServerConfig
import com.triptales.server.repositories.InMemoryTripTalesStore
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlin.test.*

class TripTalesServerTest {
    private val testConfig = ServerConfig(
        environment = "test",
        allowDemoAuth = true,
        localUploadDir = "build/test-uploads",
        enableExternalOsm = false
    )

    @Test
    fun healthAndDemoAuthAndFullCrudWorkflow() = testApplication {
        application {
            tripTalesModule(config = testConfig, overrideStore = InMemoryTripTalesStore())
        }
        val client = createClient {
            install(ClientContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

        // 1. Health endpoint
        val healthRes = client.get("/health")
        assertEquals(HttpStatusCode.OK, healthRes.status)
        val health = healthRes.body<ApiResponse<HealthDto>>()
        assertTrue(health.success)
        assertEquals("OK", health.data?.status)

        // 2. Demo login
        val loginRes = client.post("/api/v1/auth/demo-login") {
            contentType(ContentType.Application.Json)
            setBody(DemoLoginRequest("alex_explorer"))
        }
        assertEquals(HttpStatusCode.OK, loginRes.status)
        val session = loginRes.body<ApiResponse<AuthSessionDto>>().data!!
        val token = session.token
        assertEquals("user-alex", session.user.id)

        // 3. Unauthorized post create rejected
        val unauthCreate = client.post("/api/v1/posts") {
            contentType(ContentType.Application.Json)
            setBody(
                CreatePostRequest(
                    title = "No Auth",
                    story = "Should fail with 401 unauthorized.",
                    category = "Food",
                    locationName = "SF",
                    latitude = 37.77,
                    longitude = -122.41
                )
            )
        }
        assertEquals(HttpStatusCode.Unauthorized, unauthCreate.status)

        // 4. Create post
        val createRes = client.post("/api/v1/posts") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(
                CreatePostRequest(
                    title = "Secret Garden Bench",
                    story = "Found a quiet tiled bench tucked behind the conservatory.",
                    category = "Hidden Gems",
                    tags = listOf("garden", "quiet"),
                    locationName = "Golden Gate Park",
                    latitude = 37.7694,
                    longitude = -122.4862,
                    rating = 5
                )
            )
        }
        assertEquals(HttpStatusCode.Created, createRes.status)
        val createdPost = createRes.body<ApiResponse<PostDto>>().data!!
        assertEquals("Secret Garden Bench", createdPost.title)

        // 5. Update own post
        val updateRes = client.put("/api/v1/posts/${createdPost.id}") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(
                UpdatePostRequest(
                    title = "Secret Garden Bench Updated",
                    story = "Found a quiet tiled bench tucked behind the conservatory with great morning sun.",
                    category = "Hidden Gems",
                    tags = listOf("garden", "morning"),
                    locationName = "Golden Gate Park",
                    latitude = 37.7694,
                    longitude = -122.4862,
                    rating = 4
                )
            )
        }
        assertEquals(HttpStatusCode.OK, updateRes.status)
        assertEquals("Secret Garden Bench Updated", updateRes.body<ApiResponse<PostDto>>().data?.title)

        // 6. Bookmark & Like
        val bmRes = client.post("/api/v1/posts/${createdPost.id}/bookmark") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertTrue(bmRes.body<ApiResponse<BookmarkToggleResponse>>().data!!.isBookmarked)

        val likeRes = client.post("/api/v1/posts/${createdPost.id}/like") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertTrue(likeRes.body<ApiResponse<LikeToggleResponse>>().data!!.isLiked)

        // 7. Comments
        val commentRes = client.post("/api/v1/posts/${createdPost.id}/comments") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(CreateCommentRequest(body = "Lovely peaceful spot!"))
        }
        assertEquals(HttpStatusCode.Created, commentRes.status)

        val secondCommentRes = client.post("/api/v1/posts/${createdPost.id}/comments") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(CreateCommentRequest(body = "Second comment is allowed."))
        }
        assertEquals(HttpStatusCode.Created, secondCommentRes.status)

        val commentsRes = client.get("/api/v1/posts/${createdPost.id}/comments")
        assertEquals(HttpStatusCode.OK, commentsRes.status)
        assertEquals(2, commentsRes.body<ApiResponse<List<CommentDto>>>().data?.size)

        // 8. Report & hide post
        val reportRes = client.post("/api/v1/reports") {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(
                CreateReportRequest(
                    targetType = "POST",
                    targetId = "post-2",
                    reason = "SPAM",
                    description = "Duplicate promo",
                    hidePost = true
                )
            )
        }
        assertEquals(HttpStatusCode.Created, reportRes.status)

        val feedAfterHide = client.get("/api/v1/feed?filter=recent") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }.body<ApiResponse<PagedResponse<PostDto>>>().data!!
        assertFalse(feedAfterHide.items.any { it.id == "post-2" })

        // 9. Search, Recommendations, Geocode
        val search = client.get("/api/v1/search?q=Lands").body<ApiResponse<SearchResultsDto>>().data!!
        assertTrue(search.places.isNotEmpty())

        val recs = client.get("/api/v1/recommendations") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }.body<ApiResponse<RecommendationResponseDto>>().data!!
        assertTrue(recs.storiesForYou.isNotEmpty())

        val geo = client.get("/api/v1/geocode?q=Ferry").body<ApiResponse<List<GeocodeResultDto>>>().data!!
        assertTrue(geo.isNotEmpty())

        // 10. Delete own post
        val delRes = client.delete("/api/v1/posts/${createdPost.id}") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, delRes.status)
    }
}
