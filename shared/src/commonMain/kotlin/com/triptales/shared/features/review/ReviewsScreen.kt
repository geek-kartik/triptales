package com.triptales.shared.features.review

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptales.shared.core.common.Validators
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.domain.models.Review
import com.triptales.shared.domain.repositories.AuthRepository
import com.triptales.shared.domain.repositories.ReviewRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class ReviewsUiState(
    val postId: String = "",
    val placeId: String? = null,
    val reviews: List<Review> = emptyList(),
    val averageRating: Double = 0.0,
    val currentUserId: String? = null,
    val ratingInput: Int = 5,
    val commentInput: String = "",
    val editingReviewId: String? = null,
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val formMessage: String? = null
)

class ReviewsViewModel(
    private val reviewRepository: ReviewRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReviewsUiState())
    val uiState: StateFlow<ReviewsUiState> = _uiState.asStateFlow()

    fun load(postId: String, placeId: String?) {
        _uiState.update {
            it.copy(
                postId = postId,
                placeId = placeId,
                currentUserId = authRepository.currentUser.value?.id,
                isLoading = true,
                errorMessage = null
            )
        }
        viewModelScope.launch {
            runCatching { reviewRepository.getReviews(postId).value }
                .onSuccess { list -> applyReviews(list) }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load reviews") }
                }
        }
    }

    private fun applyReviews(list: List<Review>) {
        val avg = if (list.isNotEmpty()) list.map { it.rating }.average() else 0.0
        _uiState.update {
            it.copy(
                reviews = list,
                averageRating = avg,
                isLoading = false,
                isSubmitting = false
            )
        }
    }

    fun setRating(rating: Int) = _uiState.update { it.copy(ratingInput = rating, formMessage = null) }
    fun setComment(comment: String) = _uiState.update { it.copy(commentInput = comment, formMessage = null) }

    fun startEditing(review: Review) {
        _uiState.update {
            it.copy(
                editingReviewId = review.id,
                ratingInput = review.rating,
                commentInput = review.comment,
                formMessage = null
            )
        }
    }

    fun cancelEditing() {
        _uiState.update { it.copy(editingReviewId = null, ratingInput = 5, commentInput = "", formMessage = null) }
    }

    fun submit() {
        val st = _uiState.value
        val valRes = Validators.validateReview(st.ratingInput, st.commentInput)
        if (!valRes.isValid) {
            _uiState.update { it.copy(formMessage = valRes.firstError) }
            return
        }
        _uiState.update { it.copy(isSubmitting = true, formMessage = null) }
        viewModelScope.launch {
            val result = if (st.editingReviewId != null) {
                reviewRepository.editReview(st.postId, st.editingReviewId, st.ratingInput, st.commentInput)
            } else {
                reviewRepository.addReview(st.postId, st.placeId, st.ratingInput, st.commentInput)
            }
            result
                .onSuccess {
                    val refreshed = reviewRepository.getReviews(st.postId).value
                    _uiState.update { it.copy(editingReviewId = null, ratingInput = 5, commentInput = "") }
                    applyReviews(refreshed)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isSubmitting = false, formMessage = err.message ?: "Could not submit review")
                    }
                }
        }
    }

    fun deleteReview(reviewId: String) {
        val postId = _uiState.value.postId
        viewModelScope.launch {
            reviewRepository.deleteReview(postId, reviewId).onSuccess {
                val refreshed = reviewRepository.getReviews(postId).value
                applyReviews(refreshed)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewsScreen(
    postId: String,
    placeId: String?,
    onBack: () -> Unit,
    onReportReview: (String, String?) -> Unit,
    viewModel: ReviewsViewModel = koinViewModel()
) {
    LaunchedEffect(postId) { viewModel.load(postId, placeId) }
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Ratings & Reviews") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Community Rating", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            RatingStars(state.averageRating, state.reviews.size)
                        }

                        HorizontalDivider()

                        Text(
                            if (state.editingReviewId != null) "Edit your review" else "Write a review",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        InteractiveStarSelector(rating = state.ratingInput, onRatingSelected = viewModel::setRating)
                        OutlinedTextField(
                            value = state.commentInput,
                            onValueChange = viewModel::setComment,
                            label = { Text("Share helpful tips or feedback") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        state.formMessage?.let {
                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.editingReviewId != null) {
                                OutlinedButton(onClick = viewModel::cancelEditing) { Text("Cancel") }
                            }
                            Button(
                                onClick = viewModel::submit,
                                enabled = !state.isSubmitting
                            ) {
                                Text(if (state.editingReviewId != null) "Update Review" else "Submit Review")
                            }
                        }
                    }
                }
            }

            when {
                state.isLoading -> item { LoadingSkeletonList(count = 2) }
                state.errorMessage != null -> item {
                    ErrorRetryView(state.errorMessage!!, onRetry = { viewModel.load(postId, placeId) })
                }
                state.reviews.isEmpty() -> item {
                    EmptyStateView("No reviews yet", "Be the first to rate this story.")
                }
                else -> {
                    items(state.reviews, key = { it.id }) { rev ->
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(rev.authorName, fontWeight = FontWeight.SemiBold)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        RatingStars(rev.rating.toDouble())
                                        if (rev.authorId == state.currentUserId) {
                                            IconButton(onClick = { viewModel.startEditing(rev) }) {
                                                Icon(Icons.Filled.Edit, contentDescription = "Edit review")
                                            }
                                            IconButton(onClick = { viewModel.deleteReview(rev.id) }) {
                                                Icon(Icons.Filled.Delete, contentDescription = "Delete review")
                                            }
                                        } else {
                                            IconButton(onClick = { onReportReview(rev.id, rev.authorId) }) {
                                                Icon(Icons.Outlined.Flag, contentDescription = "Report review")
                                            }
                                        }
                                    }
                                }
                                Text(rev.comment, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
