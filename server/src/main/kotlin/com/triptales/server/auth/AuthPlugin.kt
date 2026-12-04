package com.triptales.server.auth

import com.triptales.server.config.ServerConfig
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import com.triptales.server.api.ApiError
import com.triptales.server.api.ApiResponse

data class AuthenticatedPrincipal(
    val userId: String,
    val isDemo: Boolean
)

interface TokenVerifier {
    fun verify(token: String): AuthenticatedPrincipal?
}

/**
 * Local development demo token verifier.
 * Production deployments should wire a signed JWT/JWKS verifier and disable allowDemoAuth.
 */
class CompositeTokenVerifier(private val config: ServerConfig) : TokenVerifier {
    override fun verify(token: String): AuthenticatedPrincipal? {
        if (token.isBlank()) return null
        if (config.allowDemoAuth && token.startsWith("demo-token-")) {
            val userId = token.removePrefix("demo-token-").trim()
            if (userId.isNotEmpty()) {
                return AuthenticatedPrincipal(userId = userId, isDemo = true)
            }
        }
        return null
    }
}

fun ApplicationCall.resolvePrincipal(verifier: TokenVerifier): AuthenticatedPrincipal? {
    val authHeader = request.headers["Authorization"] ?: return null
    val bearer = authHeader.removePrefix("Bearer ").trim()
    return verifier.verify(bearer)
}

suspend fun ApplicationCall.requirePrincipal(verifier: TokenVerifier): AuthenticatedPrincipal? {
    val principal = resolvePrincipal(verifier)
    if (principal == null) {
        respond(
            HttpStatusCode.Unauthorized,
            ApiResponse<Unit>(
                success = false,
                error = ApiError(
                    code = "UNAUTHORIZED",
                    message = "Valid bearer token required."
                )
            )
        )
    }
    return principal
}
