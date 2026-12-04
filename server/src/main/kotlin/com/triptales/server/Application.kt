package com.triptales.server

import com.triptales.server.api.ApiError
import com.triptales.server.api.ApiResponse
import com.triptales.server.api.registerTripTalesRoutes
import com.triptales.server.auth.CompositeTokenVerifier
import com.triptales.server.config.ServerConfig
import com.triptales.server.database.DatabaseManager
import com.triptales.server.repositories.DomainException
import com.triptales.server.repositories.TripTalesStore
import com.triptales.server.repositories.InMemoryTripTalesStore
import com.triptales.server.services.LocalDiskMediaStorageService
import com.triptales.server.services.OsmProviderService
import com.triptales.server.services.S3OrLocalMediaStorageService
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import org.slf4j.event.Level
import java.io.File

fun main() {
    val config = ServerConfig()
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") {
        tripTalesModule(config = config)
    }.start(wait = true)
}

fun Application.tripTalesModule(
    config: ServerConfig = ServerConfig(),
    overrideStore: TripTalesStore? = null
) {
    val (store, cleanup) = if (overrideStore != null) {
        overrideStore to {}
    } else {
        DatabaseManager.createStore(config)
    }
    monitor.subscribe(ApplicationStopped) { cleanup() }

    val tokenVerifier = CompositeTokenVerifier(config)
    val osmService = OsmProviderService(config, store)
    val uploadDir = File(config.localUploadDir)
    val localStorage = LocalDiskMediaStorageService(uploadDir)
    val mediaStorage = S3OrLocalMediaStorageService(config, localStorage)

    install(ContentNegotiation) {
        json(Json {
            prettyPrint = false
            ignoreUnknownKeys = true
            encodeDefaults = true
        })
    }

    install(CallLogging) {
        level = Level.INFO
        format { call ->
            val authPresent = if (call.request.headers[HttpHeaders.Authorization] != null) "[REDACTED]" else "none"
            "${call.request.local.method.value} ${call.request.local.uri} -> ${call.response.status()} auth=$authPresent"
        }
    }

    install(CORS) {
        anyHost()
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Options)
    }

    install(StatusPages) {
        exception<DomainException> { call, cause ->
            call.respond(
                HttpStatusCode.fromValue(cause.statusCode),
                ApiResponse<Unit>(
                    success = false,
                    error = ApiError(
                        code = cause.code,
                        message = cause.message,
                        details = cause.details
                    )
                )
            )
        }
        exception<Throwable> { call, cause ->
            call.respond(
                HttpStatusCode.InternalServerError,
                ApiResponse<Unit>(
                    success = false,
                    error = ApiError(
                        code = "INTERNAL_ERROR",
                        message = cause.message ?: "Unexpected server error"
                    )
                )
            )
        }
    }

    routing {
        registerTripTalesRoutes(
            config = config,
            store = store,
            tokenVerifier = tokenVerifier,
            osmService = osmService,
            mediaStorage = mediaStorage,
            uploadDir = uploadDir
        )
    }
}
