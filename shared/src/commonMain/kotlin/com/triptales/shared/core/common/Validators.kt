package com.triptales.shared.core.common

data class ValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList()
) {
    val firstError: String? get() = errors.firstOrNull()
}

object Validators {
    fun validatePost(
        title: String,
        story: String,
        category: String,
        locationName: String,
        latitude: Double,
        longitude: Double,
        rating: Int
    ): ValidationResult {
        val errors = mutableListOf<String>()
        if (title.trim().length < 3) errors += "Title must be at least 3 characters."
        if (title.trim().length > 120) errors += "Title must be 120 characters or fewer."
        if (story.trim().length < 10) errors += "Story must be at least 10 characters."
        if (category.isBlank()) errors += "Please choose a category."
        if (locationName.trim().isBlank()) errors += "Location name is required."
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) {
            errors += "Invalid map coordinates."
        }
        if (rating !in 1..5) errors += "Rating must be 1 to 5 stars."
        return ValidationResult(errors.isEmpty(), errors)
    }

    fun validateReview(rating: Int, comment: String): ValidationResult {
        val errors = mutableListOf<String>()
        if (rating !in 1..5) errors += "Select a rating between 1 and 5 stars."
        if (comment.trim().length < 3) errors += "Write at least 3 characters in your review."
        return ValidationResult(errors.isEmpty(), errors)
    }

    fun validateProfile(name: String, bio: String): ValidationResult {
        val errors = mutableListOf<String>()
        if (name.trim().length < 2) errors += "Display name must be at least 2 characters."
        if (bio.trim().length > 240) errors += "Bio must be 240 characters or fewer."
        return ValidationResult(errors.isEmpty(), errors)
    }

    fun validateReport(reason: String?, description: String): ValidationResult {
        val errors = mutableListOf<String>()
        if (reason.isNullOrBlank()) errors += "Please select a report reason."
        if (description.trim().length > 500) errors += "Description must be 500 characters or fewer."
        return ValidationResult(errors.isEmpty(), errors)
    }
}
