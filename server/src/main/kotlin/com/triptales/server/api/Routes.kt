package com.triptales.server.api

import com.triptales.server.auth.TokenVerifier
import com.triptales.server.auth.requirePrincipal
import com.triptales.server.auth.resolvePrincipal
import com.triptales.server.config.ServerConfig
import com.triptales.server.repositories.DomainException
import com.triptales.server.repositories.TripTalesStore
import com.triptales.server.services.MediaStorageService
import com.triptales.server.services.OsmProviderService
import io.ktor.http.HttpStatusCode
import io.ktor.server.http.content.staticFiles
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import java.io.File

fun Route.registerTripTalesRoutes(
    config: ServerConfig,
    store: TripTalesStore,
    tokenVerifier: TokenVerifier,
    osmService: OsmProviderService,
    mediaStorage: MediaStorageService,
    uploadDir: File
) {
    staticFiles("/uploads", uploadDir)

    get("/health") {
        call.respond(
            ApiResponse(
                success = true,
                demoMode = config.allowDemoAuth,
                data = HealthDto(
                    status = "OK",
                    environment = config.environment,
                    databaseMode = store.modeName,
                    storageMode = config.storageMode,
                    externalOsmEnabled = config.enableExternalOsm,
                    timestampEpochMs = System.currentTimeMillis()
                )
            )
        )
    }

    route("/api/v1") {
        route("/auth") {
            post("/demo-login") {
                if (!config.allowDemoAuth) {
                    throw DomainException("DEMO_DISABLED", "Demo auth is disabled in this environment.", 403)
                }
                val req = runCatching { call.receive<DemoLoginRequest>() }.getOrDefault(DemoLoginRequest())
                val session = store.demoLogin(req.username)
                call.respond(ApiResponse(success = true, data = session, demoMode = true))
            }

            post("/logout") {
                call.respond(ApiResponse(success = true, data = ActionMessageDto("Logged out."), demoMode = config.allowDemoAuth))
            }
        }

        route("/users") {
            get("/me") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@get
                val user = store.getUser(principal.userId)
                    ?: throw DomainException("NOT_FOUND", "User not found", 404)
                call.respond(ApiResponse(success = true, data = user, demoMode = principal.isDemo))
            }

            put("/me") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@put
                val req = call.receive<UpdateProfileRequest>()
                val updated = store.updateProfile(principal.userId, req)
                call.respond(ApiResponse(success = true, data = updated, demoMode = principal.isDemo))
            }

            get("/me/settings") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@get
                call.respond(ApiResponse(success = true, data = store.getSettings(principal.userId), demoMode = principal.isDemo))
            }

            put("/me/settings") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@put
                val req = call.receive<UserSettingsDto>()
                call.respond(ApiResponse(success = true, data = store.updateSettings(principal.userId, req), demoMode = principal.isDemo))
            }

            put("/me/notifications") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@put
                val req = call.receive<NotificationPreferencesDto>()
                call.respond(
                    ApiResponse(
                        success = true,
                        data = store.updateNotificationPreferences(principal.userId, req),
                        demoMode = principal.isDemo
                    )
                )
            }

            put("/me/interests") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@put
                val req = call.receive<UpdateInterestsRequest>()
                call.respond(ApiResponse(success = true, data = store.updateInterests(principal.userId, req.interests), demoMode = principal.isDemo))
            }

            delete("/me") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@delete
                call.respond(ApiResponse(success = true, data = store.requestAccountDeletion(principal.userId), demoMode = principal.isDemo))
            }
        }

        get("/feed") {
            val viewer = call.resolvePrincipal(tokenVerifier)?.userId
            val filter = call.request.queryParameters["filter"] ?: "nearby"
            val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
            val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
            val radiusKm = call.request.queryParameters["radiusKm"]?.toDoubleOrNull() ?: 50.0
            val category = call.request.queryParameters["category"]
            val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
            val pageSize = call.request.queryParameters["pageSize"]?.toIntOrNull() ?: 10
            val result = store.getFeed(viewer, filter, lat, lng, radiusKm, category, page, pageSize)
            call.respond(ApiResponse(success = true, data = result, demoMode = store.modeName != "postgres-postgis"))
        }

        route("/posts") {
            get("/nearby") {
                val viewer = call.resolvePrincipal(tokenVerifier)?.userId
                val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
                val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
                val radiusKm = call.request.queryParameters["radiusKm"]?.toDoubleOrNull() ?: 25.0
                val category = call.request.queryParameters["category"]
                val result = store.getFeed(viewer, "nearby", lat, lng, radiusKm, category, 1, 25)
                call.respond(ApiResponse(success = true, data = result.items))
            }

            post {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@post
                val req = call.receive<CreatePostRequest>()
                val created = store.createPost(principal.userId, req)
                call.respond(HttpStatusCode.Created, ApiResponse(success = true, data = created, demoMode = principal.isDemo))
            }

            get("/{id}") {
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                val viewer = call.resolvePrincipal(tokenVerifier)?.userId
                val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
                val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
                val post = store.getPost(id, viewer, lat, lng)
                    ?: throw DomainException("NOT_FOUND", "Post not found", 404)
                call.respond(ApiResponse(success = true, data = post))
            }

            put("/{id}") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@put
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                val req = call.receive<UpdatePostRequest>()
                val updated = store.updatePost(principal.userId, id, req)
                call.respond(ApiResponse(success = true, data = updated))
            }

            delete("/{id}") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@delete
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                store.deletePost(principal.userId, id)
                call.respond(ApiResponse(success = true, data = ActionMessageDto("Post deleted.")))
            }

            post("/{id}/like") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@post
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                call.respond(ApiResponse(success = true, data = store.toggleLike(principal.userId, id)))
            }

            post("/{id}/bookmark") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@post
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                call.respond(ApiResponse(success = true, data = store.toggleBookmark(principal.userId, id)))
            }

            get("/{id}/comments") {
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                call.respond(ApiResponse(success = true, data = store.getCommentsForPost(id)))
            }

            post("/{id}/comments") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@post
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                val req = call.receive<CreateCommentRequest>()
                val created = store.createComment(principal.userId, id, req)
                call.respond(HttpStatusCode.Created, ApiResponse(success = true, data = created))
            }

            put("/{id}/comments/{commentId}") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@put
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                val commentId = call.parameters["commentId"] ?: throw DomainException("VALIDATION_ERROR", "Missing comment id", 400)
                val req = call.receive<UpdateCommentRequest>()
                call.respond(ApiResponse(success = true, data = store.updateComment(principal.userId, id, commentId, req)))
            }

            delete("/{id}/comments/{commentId}") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@delete
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing post id", 400)
                val commentId = call.parameters["commentId"] ?: throw DomainException("VALIDATION_ERROR", "Missing comment id", 400)
                store.deleteComment(principal.userId, id, commentId)
                call.respond(ApiResponse(success = true, data = ActionMessageDto("Comment deleted.")))
            }
        }

        route("/places") {
            get("/nearby") {
                val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
                val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
                val radiusKm = call.request.queryParameters["radiusKm"]?.toDoubleOrNull() ?: 25.0
                val category = call.request.queryParameters["category"]
                val places = osmService.discoverNearbyPlaces(lat, lng, radiusKm, category)
                call.respond(ApiResponse(success = true, data = places, demoMode = !config.enableExternalOsm))
            }

            get("/{id}") {
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing place id", 400)
                val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
                val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
                val place = store.getPlace(id, lat, lng)
                    ?: throw DomainException("NOT_FOUND", "Place not found", 404)
                call.respond(ApiResponse(success = true, data = place))
            }

            get("/{id}/posts") {
                val id = call.parameters["id"] ?: throw DomainException("VALIDATION_ERROR", "Missing place id", 400)
                val viewer = call.resolvePrincipal(tokenVerifier)?.userId
                val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
                val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
                call.respond(ApiResponse(success = true, data = store.getPostsForPlace(id, viewer, lat, lng)))
            }
        }

        get("/search") {
            val viewer = call.resolvePrincipal(tokenVerifier)?.userId
            val query = call.request.queryParameters["q"] ?: ""
            val category = call.request.queryParameters["category"]
            val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
            val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
            call.respond(ApiResponse(success = true, data = store.search(viewer, query, category, lat, lng)))
        }

        get("/recommendations") {
            val viewer = call.resolvePrincipal(tokenVerifier)?.userId
            val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
            val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
            val radiusKm = call.request.queryParameters["radiusKm"]?.toDoubleOrNull() ?: 25.0
            call.respond(ApiResponse(success = true, data = store.getRecommendations(viewer, lat, lng, radiusKm)))
        }

        get("/bookmarks") {
            val principal = call.requirePrincipal(tokenVerifier) ?: return@get
            val lat = call.request.queryParameters["lat"]?.toDoubleOrNull() ?: 37.7749
            val lng = call.request.queryParameters["lng"]?.toDoubleOrNull() ?: -122.4194
            call.respond(ApiResponse(success = true, data = store.getBookmarks(principal.userId, lat, lng)))
        }

        route("/reports") {
            post {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@post
                val req = call.receive<CreateReportRequest>()
                val created = store.submitReport(principal.userId, req)
                call.respond(HttpStatusCode.Created, ApiResponse(success = true, data = created))
            }

            get("/mine") {
                val principal = call.requirePrincipal(tokenVerifier) ?: return@get
                call.respond(ApiResponse(success = true, data = store.getMyReports(principal.userId)))
            }
        }

        post("/media/upload") {
            val principal = call.requirePrincipal(tokenVerifier) ?: return@post
            val req = call.receive<MediaUploadRequest>()
            if (req.base64Data.isBlank()) {
                throw DomainException("VALIDATION_ERROR", "Image payload is required.", 400)
            }
            val res = mediaStorage.store(req)
            call.respond(HttpStatusCode.Created, ApiResponse(success = true, data = res, demoMode = principal.isDemo))
        }

        get("/geocode") {
            val query = call.request.queryParameters["q"] ?: ""
            call.respond(ApiResponse(success = true, data = osmService.geocode(query), demoMode = !config.enableExternalOsm))
        }
    }
}
