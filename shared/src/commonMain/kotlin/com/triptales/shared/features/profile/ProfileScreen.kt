package com.triptales.shared.features.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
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
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.domain.models.Post
import com.triptales.shared.domain.models.UserProfile
import com.triptales.shared.domain.repositories.AuthRepository
import com.triptales.shared.domain.repositories.FeedRepository
import com.triptales.shared.domain.repositories.ProfileRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class ProfileUiState(
    val user: UserProfile? = null,
    val myPosts: List<Post> = emptyList(),
    val isLoading: Boolean = true,
    val isDemoMode: Boolean = true,
    val errorMessage: String? = null
)

class ProfileViewModel(
    private val authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
    private val feedRepository: FeedRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                _uiState.update { it.copy(user = user) }
            }
        }
        viewModelScope.launch {
            feedRepository.observeCachedFeed().collect { posts ->
                val uid = _uiState.value.user?.id
                _uiState.update { it.copy(myPosts = posts.filter { p -> uid == null || p.authorId == uid }) }
            }
        }
        refresh()
    }

    fun refresh() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            profileRepository.refreshProfile()
                .onSuccess { user ->
                    _uiState.update { it.copy(user = user, isLoading = false, isDemoMode = authRepository.isDemoMode.value) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message) }
                }
        }
    }

    fun demoSignIn(username: String) {
        viewModelScope.launch {
            authRepository.demoLogin(username).onSuccess { refresh() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    onOpenSettings: () -> Unit,
    onEditProfile: () -> Unit,
    onEditInterests: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenBookmarks: () -> Unit,
    viewModel: ProfileViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Profile", fontWeight = FontWeight.Bold) },
            actions = {
                if (state.user != null) {
                    IconButton(onClick = onEditProfile) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit profile")
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Filled.Settings, contentDescription = "Settings")
                }
            }
        )

        when {
            state.isLoading && state.user == null -> LoadingSkeletonList(count = 1)
            state.user == null -> {
                EmptyStateView(
                    title = "Signed out",
                    subtitle = "Sign in with a local demo account to publish stories, bookmark places, and share comments.",
                    actionLabel = "Demo Login as Alex",
                    onAction = { viewModel.demoSignIn("alex_explorer") }
                )
            }
            else -> {
                val user = state.user!!
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        Card(shape = RoundedCornerShape(16.dp)) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (user.avatarUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = user.avatarUrl,
                                                contentDescription = user.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Text(user.name.take(1), style = MaterialTheme.typography.headlineSmall)
                                        }
                                    }
                                    Column {
                                        Text(user.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text("@${user.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (user.homeCity.isNotBlank()) {
                                            Text(user.homeCity, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }

                                if (user.bio.isNotBlank()) {
                                    Text(user.bio, style = MaterialTheme.typography.bodyMedium)
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    StatTile("Posts", state.myPosts.size.coerceAtLeast(user.postsCount))
                                    StatTile("Comments", user.reviewsCount)
                                    StatTile("Bookmarks", user.bookmarksCount, onClick = onOpenBookmarks)
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Interests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            TextButton(onClick = onEditInterests) { Text("Edit") }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            user.interests.forEach { cat ->
                                AssistChip(onClick = onEditInterests, label = { Text(cat) })
                            }
                        }
                    }

                    item {
                        Text("Your Stories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    if (state.myPosts.isEmpty()) {
                        item {
                            EmptyStateView("No published stories yet", "Use the Create tab to publish your first discovery.")
                        }
                    } else {
                        items(state.myPosts, key = { it.id }) { post ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onOpenPost(post.id) },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(post.title, fontWeight = FontWeight.Bold)
                                    Text("${post.category} • ${post.locationName}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: Int, onClick: (() -> Unit)? = null) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    ) {
        Text("$value", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
