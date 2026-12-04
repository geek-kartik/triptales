package com.triptales.shared.features.review

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptales.shared.core.common.Validators
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.core.storage.currentEpochMillis
import com.triptales.shared.domain.models.Review
import com.triptales.shared.domain.repositories.AuthRepository
import com.triptales.shared.domain.repositories.ReviewRepository
import coil3.compose.AsyncImage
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
        val editingId = st.editingReviewId
        val previous = st.reviews
        val user = authRepository.currentUser.value
        val comment = st.commentInput.trim()
        val now = currentEpochMillis()
        val optimistic = if (editingId != null) {
            previous.firstOrNull { it.id == editingId }?.copy(
                rating = st.ratingInput,
                comment = comment,
                updatedAtEpochMs = now
            ) ?: return
        } else {
            Review(
                id = "optimistic-review-$now",
                postId = st.postId,
                placeId = st.placeId,
                authorId = user?.id ?: st.currentUserId.orEmpty(),
                authorName = user?.name ?: "You",
                authorUsername = user?.username ?: "you",
                authorAvatarUrl = user?.avatarUrl.orEmpty(),
                rating = st.ratingInput,
                comment = comment,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )
        }
        val optimisticList = if (editingId != null) {
            previous.map { if (it.id == editingId) optimistic else it }
        } else {
            previous + optimistic
        }
        _uiState.update {
            it.copy(
                reviews = optimisticList,
                averageRating = averageRating(optimisticList),
                isSubmitting = true,
                formMessage = null
            )
        }
        viewModelScope.launch {
            val result = if (editingId != null) {
                reviewRepository.editReview(st.postId, editingId, st.ratingInput, comment)
            } else {
                reviewRepository.addReview(st.postId, st.placeId, st.ratingInput, comment)
            }
            result
                .onSuccess { saved ->
                    _uiState.update { cur ->
                        val list = cur.reviews
                            .map { if (it.id == optimistic.id) saved else it }
                            .distinctBy { it.id }
                        cur.copy(
                            reviews = list,
                            averageRating = averageRating(list),
                            isSubmitting = false,
                            editingReviewId = null,
                            ratingInput = 5,
                            commentInput = ""
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            reviews = previous,
                            averageRating = averageRating(previous),
                            isSubmitting = false,
                            editingReviewId = editingId,
                            ratingInput = st.ratingInput,
                            commentInput = st.commentInput,
                            formMessage = err.message ?: "Could not submit review"
                        )
                    }
                }
        }
    }

    fun deleteReview(reviewId: String) {
        val st = _uiState.value
        val previous = st.reviews
        val optimisticList = previous.filterNot { it.id == reviewId }
        _uiState.update {
            it.copy(
                reviews = optimisticList,
                averageRating = averageRating(optimisticList),
                formMessage = null
            )
        }
        viewModelScope.launch {
            reviewRepository.deleteReview(st.postId, reviewId)
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            reviews = previous,
                            averageRating = averageRating(previous),
                            formMessage = err.message ?: "Could not delete review"
                        )
                    }
                }
        }
    }

    private fun averageRating(reviews: List<Review>): Double =
        if (reviews.isEmpty()) 0.0 else reviews.map { it.rating }.average()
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
    var reviewToDelete by remember { mutableStateOf<Review?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.editingReviewId) {
        if (state.editingReviewId != null) {
            listState.animateScrollToItem(0)
        }
    }

    reviewToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { reviewToDelete = null },
            title = { Text("Delete review?") },
            text = { Text("Your review and rating will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        reviewToDelete = null
                        viewModel.deleteReview(target.id)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { reviewToDelete = null }) { Text("Cancel") }
            }
        )
    }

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
            state = listState,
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
                        ReviewTile(
                            review = rev,
                            isOwn = rev.authorId == state.currentUserId,
                            onEdit = { viewModel.startEditing(rev) },
                            onDelete = { reviewToDelete = rev },
                            onReport = { onReportReview(rev.id, rev.authorId) }
                        )
                    }
                }
            }
        }
    }
}


@Composable
private fun ReviewTile(
    review: Review,
    isOwn: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AuthorAvatar(review = review)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            review.authorName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (review.isEdited) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    "Edited",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (review.authorUsername.isNotBlank()) {
                        Text(
                            "@${review.authorUsername}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                RatingStars(review.rating.toDouble())
            }

            if (review.comment.isNotBlank()) {
                Text(review.comment, style = MaterialTheme.typography.bodyMedium)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isOwn) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = "Edit review",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Delete review",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onReport, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Outlined.Flag,
                            contentDescription = "Report review",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

private val Review.isEdited: Boolean
    get() = updatedAtEpochMs > createdAtEpochMs

@Composable
private fun AuthorAvatar(review: Review) {
    if (review.authorAvatarUrl.isNotBlank()) {
        AsyncImage(
            model = review.authorAvatarUrl,
            contentDescription = review.authorName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(40.dp).clip(CircleShape)
        )
    } else {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    review.authorName.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}
