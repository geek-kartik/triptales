package com.triptales.shared.features.interests

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptales.shared.core.common.DistanceCalculator
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.domain.models.InterestCatalog
import com.triptales.shared.domain.models.Post
import com.triptales.shared.domain.models.RecommendationsBundle
import com.triptales.shared.domain.repositories.ProfileRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class RecommendationsUiState(
    val bundle: RecommendationsBundle? = null,
    val selectedInterests: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val isSavingInterests: Boolean = false,
    val isDemoFallback: Boolean = false,
    val errorMessage: String? = null,
    val savedMessage: String? = null
)

class RecommendationsViewModel(
    private val profileRepository: ProfileRepository,
    private val locationService: LocationService
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecommendationsUiState())
    val uiState: StateFlow<RecommendationsUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        val loc = locationService.locationState.value.point
        viewModelScope.launch {
            runCatching {
                val profile = profileRepository.refreshProfile().getOrNull()
                val recEnv = profileRepository.getRecommendations(loc.latitude, loc.longitude, 30.0)
                val interests = profile?.interests ?: recEnv.value.basedOnInterests
                _uiState.update {
                    it.copy(
                        bundle = recEnv.value,
                        selectedInterests = interests.toSet(),
                        isLoading = false,
                        isDemoFallback = recEnv.isDemoFallback
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load recommendations") }
            }
        }
    }

    fun toggleInterest(category: String) {
        _uiState.update { st ->
            val next = if (st.selectedInterests.contains(category)) st.selectedInterests - category else st.selectedInterests + category
            st.copy(selectedInterests = next, savedMessage = null)
        }
    }

    fun saveInterests() {
        val list = _uiState.value.selectedInterests.toList()
        _uiState.update { it.copy(isSavingInterests = true, savedMessage = null) }
        viewModelScope.launch {
            profileRepository.updateInterests(list)
                .onSuccess {
                    _uiState.update { it.copy(isSavingInterests = false, savedMessage = "Interests updated") }
                    load()
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSavingInterests = false, errorMessage = err.message) }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InterestsScreen(
    onBack: () -> Unit,
    viewModel: RecommendationsViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Your Interests") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "Pick categories to personalize your deterministic discovery recommendations:",
                style = MaterialTheme.typography.bodyMedium
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InterestCatalog.allCategories.forEach { cat ->
                    FilterChip(
                        selected = state.selectedInterests.contains(cat),
                        onClick = { viewModel.toggleInterest(cat) },
                        label = { Text(cat) }
                    )
                }
            }

            state.savedMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }

            Button(
                onClick = viewModel::saveInterests,
                enabled = !state.isSavingInterests,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isSavingInterests) "Saving..." else "Save Interests (${state.selectedInterests.size})")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecommendationsScreen(
    onBack: () -> Unit,
    onOpenInterests: () -> Unit,
    onOpenPost: (String) -> Unit,
    viewModel: RecommendationsViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("For You") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = onOpenInterests) {
                    Icon(Icons.Filled.Tune, contentDescription = "Edit interests")
                }
            }
        )

        when {
            state.isLoading -> LoadingSkeletonList(count = 2)
            state.errorMessage != null -> ErrorRetryView(state.errorMessage!!, onRetry = viewModel::load)
            state.bundle != null -> {
                val bundle = state.bundle!!
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        if (state.isDemoFallback) {
                            Text(
                                "Local recommendations: rule-based from interests, distance & ratings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (bundle.basedOnInterests.isNotEmpty()) {
                        item {
                            Text(
                                "Based on: ${bundle.basedOnInterests.joinToString(", ")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    item {
                        Text("Recommended Stories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    items(bundle.storiesForYou, key = { "rec-${it.id}" }) { post ->
                        CompactRecommendationCard(post = post, onClick = { onOpenPost(post.id) })
                    }
                    item {
                        Text("Nearby Picks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    items(bundle.nearby, key = { "near-${it.id}" }) { post ->
                        CompactRecommendationCard(post = post, onClick = { onOpenPost(post.id) })
                    }
                    item {
                        Text("Trending Now", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    items(bundle.trending, key = { "trend-${it.id}" }) { post ->
                        CompactRecommendationCard(post = post, onClick = { onOpenPost(post.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactRecommendationCard(post: Post, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(post.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                RatingStars(post.averageRating, post.reviewCount)
            }
            Text(post.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                "${post.locationName} • ${DistanceCalculator.formatKm(post.distanceKm)} • ${post.likesCount} likes",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
