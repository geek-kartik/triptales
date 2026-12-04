package com.triptales.shared.features.post

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.triptales.shared.core.common.DistanceCalculator
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.core.maps.TripTalesMapView
import com.triptales.shared.core.maps.toMapMarker
import com.triptales.shared.domain.models.GeoPoint
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailsScreen(
    postId: String,
    onBack: () -> Unit,
    onEditPost: (String) -> Unit,
    onOpenPlace: (String) -> Unit,
    onOpenReviews: (String, String?) -> Unit,
    onOpenReport: (String, String?) -> Unit,
    viewModel: PostDetailsViewModel = koinViewModel()
) {
    LaunchedEffect(postId) { viewModel.load(postId) }
    val state by viewModel.uiState.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(state.deleted) {
        if (state.deleted) onBack()
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete story?") },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deletePost()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Story Details") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                if (state.canEditOrDelete) {
                    IconButton(onClick = { state.post?.id?.let(onEditPost) }) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit post")
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete post")
                    }
                }
                state.post?.let { p ->
                    IconButton(onClick = { onOpenReport(p.id, p.authorId) }) {
                        Icon(Icons.Outlined.Flag, contentDescription = "Report post")
                    }
                }
            }
        )

        when {
            state.isLoading -> LoadingSkeletonList(count = 1)
            state.errorMessage != null -> ErrorRetryView(state.errorMessage!!, onRetry = { viewModel.load(postId) })
            state.post != null -> {
                val post = state.post!!
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    post.imageUrls.firstOrNull()?.let { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = post.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(230.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(onClick = {}, label = { Text(post.category) })
                        RatingStars(post.averageRating, post.reviewCount)
                    }

                    Text(post.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "By ${post.authorName} (@${post.authorUsername})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Text(
                            "${post.locationName} • ${DistanceCalculator.formatKm(post.distanceKm)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Text(post.story, style = MaterialTheme.typography.bodyLarge)

                    if (post.tags.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            post.tags.take(4).forEach { tag ->
                                SuggestionChip(onClick = {}, label = { Text("#$tag") })
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = viewModel::toggleLike,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (post.isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                tint = if (post.isLiked) Color(0xFFE11D48) else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("${post.likesCount}")
                        }
                        OutlinedButton(
                            onClick = viewModel::toggleBookmark,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (post.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (post.isBookmarked) "Saved" else "Save")
                        }
                        Button(
                            onClick = { onOpenReviews(post.id, post.placeId) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.RateReview, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Reviews")
                        }
                    }

                    if (!post.placeId.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { onOpenPlace(post.placeId) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("View Place & Related Community Stories")
                        }
                    }

                    Text("Location on Map", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TripTalesMapView(
                        center = GeoPoint(post.latitude, post.longitude),
                        markers = listOf(post.toMapMarker()),
                        config = viewModel.appConfig,
                        zoom = 13.5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(16.dp))
                    )
                }
            }
        }
    }
}
