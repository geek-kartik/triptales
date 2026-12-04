package com.triptales.shared.features.dashboard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.core.maps.TripTalesMapView
import com.triptales.shared.core.maps.toMapMarker
import com.triptales.shared.domain.models.FeedFilter
import com.triptales.shared.domain.models.InterestCatalog
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenPost: (String) -> Unit,
    onOpenReviews: (String, String?) -> Unit,
    onOpenReport: (String, String?) -> Unit,
    onOpenRecommendations: () -> Unit,
    viewModel: DashboardViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("TripTales", fontWeight = FontWeight.Bold)
                    Text(
                        "Local stories & hidden spots",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                IconButton(onClick = onOpenRecommendations) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Recommendations")
                }
                IconButton(onClick = viewModel::toggleMapMode) {
                    Icon(
                        imageVector = if (state.isMapMode) Icons.AutoMirrored.Filled.List else Icons.Filled.Map,
                        contentDescription = if (state.isMapMode) "Show list" else "Show map"
                    )
                }
                IconButton(onClick = viewModel::refresh) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh feed")
                }
            }
        )

        Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DemoModeBanner(
                visible = state.isDemoMode,
                message = state.statusBanner ?: "Demo / Local Cache Mode — free OSM & seeded stories"
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FeedFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = state.selectedFilter == filter,
                        onClick = { viewModel.selectFilter(filter) },
                        label = { Text(filter.label) }
                    )
                }
            }

            CategoryChipRow(
                categories = InterestCatalog.allCategories,
                selectedCategory = state.selectedCategory,
                onSelect = viewModel::selectCategory
            )
        }

        Spacer(Modifier.height(8.dp))

        when {
            state.isLoading -> LoadingSkeletonList()
            state.errorMessage != null && state.posts.isEmpty() -> ErrorRetryView(
                message = state.errorMessage!!,
                onRetry = { viewModel.loadFeed(reset = true) }
            )
            state.posts.isEmpty() -> EmptyStateView(
                title = "No stories nearby yet",
                subtitle = "Try widening your discovery radius in Settings or switching filters.",
                actionLabel = "Clear Filters",
                onAction = { viewModel.selectCategory(null) }
            )
            state.isMapMode -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    TripTalesMapView(
                        center = state.currentLocation,
                        markers = state.posts.map { it.toMapMarker() },
                        config = viewModel.appConfig,
                        modifier = Modifier.fillMaxSize(),
                        onMarkerClick = { marker -> onOpenPost(marker.id) }
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                    ) {
                        Text(
                            text = "${state.posts.size} stories mapped • tap a pin",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            else -> {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(state.posts, key = { it.id }) { post ->
                            PostCard(
                                post = post,
                                onClick = { onOpenPost(post.id) },
                                onLikeClick = { viewModel.toggleLike(post.id) },
                                onBookmarkClick = { viewModel.toggleBookmark(post.id) },
                                onReviewClick = { onOpenReviews(post.id, post.placeId) },
                                onReportClick = { onOpenReport(post.id, post.authorId) }
                            )
                        }
                        if (state.hasMore) {
                            item {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    OutlinedButton(
                                        onClick = viewModel::loadMore,
                                        enabled = !state.isLoadingMore
                                    ) {
                                        Text(if (state.isLoadingMore) "Loading..." else "Load more stories")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
