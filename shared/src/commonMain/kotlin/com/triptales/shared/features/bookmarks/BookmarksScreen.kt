package com.triptales.shared.features.bookmarks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.triptales.shared.core.common.DistanceCalculator
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.domain.models.Post
import com.triptales.shared.domain.models.SyncStatus
import com.triptales.shared.domain.repositories.BookmarkRepository
import com.triptales.shared.domain.repositories.FeedRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class BookmarksUiState(
    val items: List<Pair<Post, SyncStatus>> = emptyList(),
    val isLoading: Boolean = true,
    val isDemoFallback: Boolean = false,
    val errorMessage: String? = null
)

class BookmarksViewModel(
    private val bookmarkRepository: BookmarkRepository,
    private val feedRepository: FeedRepository,
    private val locationService: LocationService
) : ViewModel() {
    private val _uiState = MutableStateFlow(BookmarksUiState())
    val uiState: StateFlow<BookmarksUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            bookmarkRepository.observeBookmarks().collect { saved ->
                _uiState.update { it.copy(items = saved, isLoading = false) }
            }
        }
        refresh()
    }

    fun refresh() {
        val pt = locationService.locationState.value.point
        viewModelScope.launch {
            feedRepository.retryPendingSync()
            runCatching { bookmarkRepository.refreshBookmarks(pt.latitude, pt.longitude) }
                .onSuccess { env ->
                    _uiState.update { it.copy(isLoading = false, isDemoFallback = env.isDemoFallback, errorMessage = null) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
                }
        }
    }

    fun removeBookmark(post: Post) {
        viewModelScope.launch {
            bookmarkRepository.toggleBookmark(post)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    onOpenPost: (String) -> Unit,
    onExploreClick: () -> Unit,
    viewModel: BookmarksViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Saved Stories", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = viewModel::refresh) {
                    Icon(Icons.Filled.Sync, contentDescription = "Sync bookmarks")
                }
            }
        )

        when {
            state.isLoading -> LoadingSkeletonList(count = 2)
            state.items.isEmpty() -> EmptyStateView(
                title = "No bookmarks yet",
                subtitle = "Tap the bookmark icon on any story in Home or Explore to save it for offline reading.",
                actionLabel = "Explore Places",
                onAction = onExploreClick
            )
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(state.items, key = { it.first.id }) { (post, syncStatus) ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenPost(post.id) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                post.imageUrls.firstOrNull()?.let { url ->
                                    AsyncImage(
                                        model = url,
                                        contentDescription = post.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(post.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        SyncStatusBadge(syncStatus)
                                    }
                                    Text(post.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${post.locationName} • ${DistanceCalculator.formatKm(post.distanceKm)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.removeBookmark(post) }) {
                                    Icon(Icons.Filled.BookmarkRemove, contentDescription = "Remove bookmark")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
