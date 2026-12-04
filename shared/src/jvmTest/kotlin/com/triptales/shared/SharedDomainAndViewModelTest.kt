package com.triptales.shared

import com.triptales.shared.core.common.*
import com.triptales.shared.core.database.DatabaseDriverFactory
import com.triptales.shared.core.database.createTripTalesDatabase
import com.triptales.shared.core.network.TripTalesApiClient
import com.triptales.shared.core.storage.*
import com.triptales.shared.data.local.LocalCacheDataSource
import com.triptales.shared.data.local.LocalSeedData
import com.triptales.shared.data.repositories.*
import com.triptales.shared.domain.models.*
import com.triptales.shared.domain.usecases.RecommendationEngine
import com.triptales.shared.features.dashboard.DashboardViewModel
import com.triptales.shared.features.post.CreatePostViewModel
import com.triptales.shared.features.reporting.ReportViewModel
import com.triptales.shared.navigation.AppRoute
import com.triptales.shared.navigation.DeepLinkParser
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class SharedDomainAndViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun waitUntil(timeoutMs: Long = 10_000, check: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!check()) {
            if (System.currentTimeMillis() >= deadline) fail("Timed out waiting for state update")
            Thread.sleep(25)
            testDispatcher.scheduler.advanceUntilIdle()
        }
    }

    @Test
    fun validatorsCheckPostReviewProfileAndReport() {
        assertFalse(Validators.validatePost("ab", "short", "", "", 95.0, 0.0, 6).isValid)
        assertTrue(
            Validators.validatePost(
                "Golden Gate Dawn",
                "Beautiful sunrise view from the ridge trail.",
                "Nature",
                "Marin Headlands",
                37.8324,
                -122.4995,
                5
            ).isValid
        )
        assertFalse(Validators.validateReview(0, "ok").isValid)
        assertTrue(Validators.validateReview(5, "Amazing trail!").isValid)
        assertFalse(Validators.validateProfile("A", "").isValid)
        assertTrue(Validators.validateProfile("Alex", "Explorer").isValid)
        assertFalse(Validators.validateReport(null, "").isValid)
        assertTrue(Validators.validateReport("SPAM", "Promotional link").isValid)
    }

    @Test
    fun distanceCalculatorAndRedactingLoggerWork() {
        val dist = DistanceCalculator.haversineKm(37.7749, -122.4194, 37.7955, -122.3937)
        assertTrue(dist in 2.5..4.0)
        assertTrue(DistanceCalculator.formatKm(0.45).contains("m away"))
        val redacted = RedactingLogger.redact("Authorization: Bearer secret-token-123")
        assertFalse(redacted.contains("secret-token-123"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun recommendationEnginePrioritizesMatchingInterestsAndRating() {
        val now = 1764500000000L
        val bundle = RecommendationEngine.recommend(
            posts = LocalSeedData.posts,
            userInterests = listOf("Art"),
            userLat = 37.7630,
            userLng = -122.4212,
            radiusKm = 20.0,
            nowEpochMs = now
        )
        assertTrue(bundle.storiesForYou.isNotEmpty())
        assertEquals("Art", bundle.storiesForYou.first().category)
    }

    @Test
    fun apiClientInjectsBearerTokenAndParsesHealthAndFeed() = runTest {
        val storage = InMemorySecureTokenStorage().apply { saveToken("demo-token-user-alex") }
        var capturedAuth: String? = null
        val mockEngine = MockEngine { req ->
            capturedAuth = req.headers[HttpHeaders.Authorization]
            respond(
                content = """{"success":true,"data":{"items":[],"page":1,"pageSize":6,"totalCount":0,"hasMore":false},"demoMode":true}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val api = TripTalesApiClient(AppConfig(), storage, mockEngine)
        val page = api.getFeed("nearby", 37.77, -122.41, 25.0, null, 1, 6)
        assertEquals("Bearer demo-token-user-alex", capturedAuth)
        assertEquals(0, page.items.size)
    }

    @Test
    fun offlineCacheDraftPersistenceBookmarkAndReportingFlow() = runTest {
        val db = createTripTalesDatabase(DatabaseDriverFactory())
        val cache = LocalCacheDataSource(db).apply { seedIfEmpty() }
        val storage = InMemorySecureTokenStorage()
        val unreachableConfig = AppConfig(baseUrl = "http://127.0.0.1:1")
        val api = TripTalesApiClient(unreachableConfig, storage)
        val authRepo = AuthRepositoryImpl(api, storage, cache)
        val feedRepo = FeedRepositoryImpl(api, cache, authRepo)
        val bookmarkRepo = BookmarkRepositoryImpl(api, cache)
        val profileRepo = ProfileRepositoryImpl(api, cache, authRepo)
        val reportRepo = ReportRepositoryImpl(api, cache, authRepo)
        val reviewRepo = ReviewRepositoryImpl(api, cache, authRepo)
        val locationService = JvmLocationService()
        val geocoding = ConfigurableGeocodingProvider(api, cache, unreachableConfig)

        val dashVm = DashboardViewModel(feedRepo, profileRepo, locationService, unreachableConfig)
        advanceUntilIdle()
        assertTrue(dashVm.uiState.value.posts.isNotEmpty(), "cached feed should contain seeded posts")
        val fallback = feedRepo.loadFeed(FeedFilter.NEARBY, 37.7749, -122.4194, 25.0, null, 1, 6)
        assertTrue(fallback.isDemoFallback, "unreachable backend should be reported as demo mode")
        assertTrue(fallback.value.first.isNotEmpty(), "offline feed falls back to cached posts")

        // Create post VM + draft persistence + validation + submit offline
        val createVm = CreatePostViewModel(feedRepo, geocoding, locationService, JvmLocalNotificationService(), unreachableConfig)
        createVm.updateTitle("Sunset Pier")
        createVm.updateStory("Watched pelicans fly over the bay at dusk.")
        createVm.updateLocationName("Pier 7")
        advanceUntilIdle()
        assertNotNull(feedRepo.loadDraft())

        createVm.submit()
        waitUntil { createVm.uiState.value.savedPostId != null }
        assertNotNull(createVm.uiState.value.savedPostId)

        // Reviews and reports survive process restart because they are cached locally
        assertTrue(cache.getReviews("post-1").isNotEmpty())
        val addedReview = reviewRepo.addReview("post-3", null, 4, "Quiet even on weekends")
        assertTrue(addedReview.isSuccess)
        assertTrue(cache.getReviews("post-3").any { it.comment == "Quiet even on weekends" })

        // Offline edits are queued instead of being silently dropped
        val target = cache.getCachedPosts().first { it.id.startsWith("post-") }
        val editDraft = PostDraft(
            editingPostId = target.id,
            title = "Edited while offline",
            story = target.story,
            category = target.category,
            locationName = target.locationName,
            latitude = target.latitude,
            longitude = target.longitude
        )
        assertTrue(feedRepo.updatePost(target.id, editDraft, emptyList()).isSuccess)
        assertTrue(cache.getPendingSyncActions().any { it.action_type == "UPDATE_POST" })

        // Bookmark toggle
        val bmResult = bookmarkRepo.toggleBookmark(target)
        assertTrue(bmResult.isSuccess)

        // Report hides post locally
        val reportVm = ReportViewModel(reportRepo)
        reportVm.selectReason(ReportReason.SPAM)
        reportVm.setHidePost(true)
        reportVm.submit("POST", "post-2", "user-leo")
        waitUntil { reportVm.uiState.value.submittedRecord != null }
        assertNotNull(reportVm.uiState.value.submittedRecord)
        assertFalse(cache.getCachedPosts().any { it.id == "post-2" })
        assertTrue(cache.getReports().isNotEmpty())
    }

    @Test
    fun deepLinkParserResolvesRoutes() {
        assertEquals(AppRoute.PostDetails("post-1"), DeepLinkParser.parse("triptales://app/posts/post-1"))
        assertEquals(AppRoute.PlaceDetails("place-lands-end"), DeepLinkParser.parse("triptales://app/places/place-lands-end"))
        assertEquals(AppRoute.Settings, DeepLinkParser.parse("triptales://app/settings"))
    }
}
