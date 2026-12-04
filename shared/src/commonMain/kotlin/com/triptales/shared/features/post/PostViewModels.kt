package com.triptales.shared.features.post

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.common.Validators
import com.triptales.shared.core.storage.LocalNotificationService
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.core.storage.currentEpochMillis
import com.triptales.shared.domain.models.*
import com.triptales.shared.domain.repositories.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class CreatePostUiState(
    val editingPostId: String? = null,
    val title: String = "",
    val story: String = "",
    val category: String = "Hidden Gems",
    val tagsCsv: String = "",
    val locationName: String = "",
    val latitude: Double = 37.7749,
    val longitude: Double = -122.4194,
    val placeId: String? = null,
    val imageUrls: List<String> = emptyList(),
    val rating: Int = 5,
    val geocodeQuery: String = "",
    val geocodeSuggestions: List<GeocodeSuggestion> = emptyList(),
    val showMapPicker: Boolean = false,
    val showPreview: Boolean = false,
    val isUploadingImage: Boolean = false,
    val isSubmitting: Boolean = false,
    val hasRestoredDraft: Boolean = false,
    val validationErrors: List<String> = emptyList(),
    val errorMessage: String? = null,
    val savedPostId: String? = null
)

class CreatePostViewModel(
    private val feedRepository: FeedRepository,
    private val geocodingProvider: GeocodingProvider,
    private val locationService: LocationService,
    private val notificationService: LocalNotificationService,
    val appConfig: AppConfig
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CreatePostUiState(
            latitude = locationService.locationState.value.point.latitude,
            longitude = locationService.locationState.value.point.longitude
        )
    )
    val uiState: StateFlow<CreatePostUiState> = _uiState.asStateFlow()

    fun init(editingPostId: String?) {
        viewModelScope.launch {
            if (!editingPostId.isNullOrBlank()) {
                val loc = locationService.locationState.value.point
                runCatching { feedRepository.getPostDetails(editingPostId, loc.latitude, loc.longitude).value }
                    .onSuccess { post ->
                        _uiState.update {
                            it.copy(
                                editingPostId = post.id,
                                title = post.title,
                                story = post.story,
                                category = post.category,
                                tagsCsv = post.tags.joinToString(", "),
                                locationName = post.locationName,
                                latitude = post.latitude,
                                longitude = post.longitude,
                                placeId = post.placeId,
                                imageUrls = post.imageUrls,
                                rating = post.rating,
                                savedPostId = null,
                                validationErrors = emptyList()
                            )
                        }
                    }
            } else {
                val draft = feedRepository.loadDraft()
                if (draft != null && (draft.title.isNotBlank() || draft.story.isNotBlank())) {
                    _uiState.update {
                        it.copy(
                            editingPostId = null,
                            title = draft.title,
                            story = draft.story,
                            category = draft.category,
                            tagsCsv = draft.tagsCsv,
                            locationName = draft.locationName,
                            latitude = draft.latitude,
                            longitude = draft.longitude,
                            placeId = draft.placeId,
                            imageUrls = draft.imageUrls,
                            rating = draft.rating,
                            hasRestoredDraft = true,
                            savedPostId = null
                        )
                    }
                }
            }
        }
    }

    fun updateTitle(v: String) = updateAndPersistDraft { it.copy(title = v, validationErrors = emptyList()) }
    fun updateStory(v: String) = updateAndPersistDraft { it.copy(story = v, validationErrors = emptyList()) }
    fun updateCategory(v: String) = updateAndPersistDraft { it.copy(category = v) }
    fun updateTags(v: String) = updateAndPersistDraft { it.copy(tagsCsv = v) }
    fun updateLocationName(v: String) = updateAndPersistDraft { it.copy(locationName = v, validationErrors = emptyList()) }
    fun updateRating(v: Int) = updateAndPersistDraft { it.copy(rating = v.coerceIn(1, 5)) }
    fun updateImageUrlInput(url: String) {
        val clean = url.trim()
        if (clean.isNotEmpty()) {
            updateAndPersistDraft { it.copy(imageUrls = (it.imageUrls + clean).distinct()) }
        }
    }

    fun removeImageUrl(url: String) = updateAndPersistDraft { it.copy(imageUrls = it.imageUrls - url) }

    fun setCoordinates(lat: Double, lng: Double, locationNameOverride: String? = null) {
        updateAndPersistDraft {
            it.copy(
                latitude = lat,
                longitude = lng,
                locationName = locationNameOverride ?: it.locationName.ifBlank { "Pinned Location" }
            )
        }
    }

    fun toggleMapPicker(show: Boolean) {
        _uiState.update { it.copy(showMapPicker = show) }
    }

    fun togglePreview(show: Boolean) {
        _uiState.update { it.copy(showPreview = show) }
    }

    fun searchLocation(query: String) {
        _uiState.update { it.copy(geocodeQuery = query) }
        if (query.trim().length < 2) {
            _uiState.update { it.copy(geocodeSuggestions = emptyList()) }
            return
        }
        viewModelScope.launch {
            val res = geocodingProvider.geocode(query)
            _uiState.update { it.copy(geocodeSuggestions = res.value) }
        }
    }

    fun applySuggestion(suggestion: GeocodeSuggestion) {
        updateAndPersistDraft {
            it.copy(
                locationName = suggestion.name,
                latitude = suggestion.latitude,
                longitude = suggestion.longitude,
                geocodeSuggestions = emptyList(),
                geocodeQuery = ""
            )
        }
    }

    fun uploadPickedImage(image: PickedImage?) {
        if (image == null) return
        _uiState.update { it.copy(isUploadingImage = true, errorMessage = null) }
        viewModelScope.launch {
            feedRepository.uploadImage(image)
                .onSuccess { url ->
                    updateAndPersistDraft {
                        it.copy(
                            imageUrls = (it.imageUrls + url).distinct(),
                            isUploadingImage = false
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isUploadingImage = false, errorMessage = err.message ?: "Image upload failed")
                    }
                }
        }
    }

    fun discardDraft() {
        viewModelScope.launch {
            feedRepository.clearDraft()
            val pt = locationService.locationState.value.point
            _uiState.value = CreatePostUiState(latitude = pt.latitude, longitude = pt.longitude)
        }
    }

    fun submit() {
        val st = _uiState.value
        val validation = Validators.validatePost(
            st.title, st.story, st.category, st.locationName, st.latitude, st.longitude, st.rating
        )
        if (!validation.isValid) {
            _uiState.update { it.copy(validationErrors = validation.errors) }
            return
        }
        _uiState.update { it.copy(isSubmitting = true, errorMessage = null, validationErrors = emptyList()) }
        val draft = st.toDraft()
        viewModelScope.launch {
            val result = if (st.editingPostId != null) {
                feedRepository.updatePost(st.editingPostId, draft, emptyList())
            } else {
                feedRepository.createPost(draft, emptyList())
            }
            result
                .onSuccess { post ->
                    notificationService.showNotification(
                        title = if (st.editingPostId != null) "Story updated" else "Story published",
                        body = post.title
                    )
                    _uiState.update {
                        CreatePostUiState(
                            latitude = locationService.locationState.value.point.latitude,
                            longitude = locationService.locationState.value.point.longitude,
                            savedPostId = post.id
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isSubmitting = false, errorMessage = err.message ?: "Could not save story")
                    }
                }
        }
    }

    private fun updateAndPersistDraft(transform: (CreatePostUiState) -> CreatePostUiState) {
        val updated = transform(_uiState.value)
        _uiState.value = updated
        if (updated.editingPostId == null) {
            viewModelScope.launch { feedRepository.saveDraft(updated.toDraft()) }
        }
    }

    private fun CreatePostUiState.toDraft(): PostDraft = PostDraft(
        editingPostId = editingPostId,
        title = title,
        story = story,
        category = category,
        tagsCsv = tagsCsv,
        locationName = locationName,
        latitude = latitude,
        longitude = longitude,
        placeId = placeId,
        imageUrls = imageUrls,
        rating = rating,
        updatedAtEpochMs = currentEpochMillis()
    )
}

data class PostDetailsUiState(
    val post: Post? = null,
    val canEditOrDelete: Boolean = false,
    val isLoading: Boolean = true,
    val isDeleting: Boolean = false,
    val deleted: Boolean = false,
    val errorMessage: String? = null
)

class PostDetailsViewModel(
    private val feedRepository: FeedRepository,
    private val authRepository: AuthRepository,
    private val locationService: LocationService,
    val appConfig: AppConfig
) : ViewModel() {
    private val _uiState = MutableStateFlow(PostDetailsUiState())
    val uiState: StateFlow<PostDetailsUiState> = _uiState.asStateFlow()

    fun load(postId: String) {
        _uiState.update {
            it.copy(
                isLoading = it.post?.id != postId,
                errorMessage = null,
                deleted = false
            )
        }
        val loc = locationService.locationState.value.point
        viewModelScope.launch {
            runCatching {
                val env = feedRepository.getPostDetails(postId, loc.latitude, loc.longitude)
                val post = env.value
                val currentUserId = authRepository.currentUser.value?.id
                _uiState.update {
                    it.copy(
                        post = post,
                        canEditOrDelete = currentUserId != null && post.authorId == currentUserId,
                        isLoading = false
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Post not found") }
            }
        }
    }

    fun toggleLike() {
        val current = _uiState.value.post ?: return
        val nextLiked = !current.isLiked
        val optimistic = current.copy(
            isLiked = nextLiked,
            likesCount = (current.likesCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
        )
        _uiState.update { it.copy(post = optimistic) }
        viewModelScope.launch {
            feedRepository.toggleLike(current.id)
                .onSuccess { updated ->
                    _uiState.update { st ->
                        if (st.post?.id == updated.id) st.copy(post = updated) else st
                    }
                }
                .onFailure { err ->
                    _uiState.update { st ->
                        if (st.post?.id == current.id) {
                            st.copy(post = current, errorMessage = err.message ?: "Failed to update like")
                        } else st
                    }
                }
        }
    }

    fun toggleBookmark() {
        val current = _uiState.value.post ?: return
        val nextSaved = !current.isBookmarked
        _uiState.update { st -> st.copy(post = st.post?.copy(isBookmarked = nextSaved)) }
        viewModelScope.launch {
            feedRepository.toggleBookmark(current.id)
                .onSuccess { bookmarked ->
                    _uiState.update { st ->
                        if (st.post?.id == current.id) st.copy(post = st.post.copy(isBookmarked = bookmarked)) else st
                    }
                }
                .onFailure { err ->
                    _uiState.update { st ->
                        if (st.post?.id == current.id) {
                            st.copy(post = current, errorMessage = err.message ?: "Failed to update save")
                        } else st
                    }
                }
        }
    }

    fun deletePost() {
        val id = _uiState.value.post?.id ?: return
        _uiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            feedRepository.deletePost(id)
                .onSuccess { _uiState.update { it.copy(isDeleting = false, deleted = true) } }
                .onFailure { err ->
                    _uiState.update { it.copy(isDeleting = false, errorMessage = err.message ?: "Failed to delete") }
                }
        }
    }
}
