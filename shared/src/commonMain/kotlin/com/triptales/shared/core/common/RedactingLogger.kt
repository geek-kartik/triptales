package com.triptales.shared.core.common

object RedactingLogger {
    private val bearerRegex = Regex("Bearer\\s+[A-Za-z0-9._\\-]+", RegexOption.IGNORE_CASE)
    private val secretKeyRegex = Regex("(token|password|secret|authorization)=([^&\\s]+)", RegexOption.IGNORE_CASE)

    fun redact(message: String): String {
        return message
            .replace(bearerRegex, "Bearer [REDACTED]")
            .replace(secretKeyRegex) { "${it.groupValues[1]}=[REDACTED]" }
    }

    fun info(tag: String, message: String) {
        println("[TripTales/$tag] ${redact(message)}")
    }

    fun warn(tag: String, message: String) {
        println("[TripTales/$tag WARN] ${redact(message)}")
    }
}
