package com.triptales.shared.features.comment

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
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
import com.triptales.shared.domain.models.Comment
import com.triptales.shared.domain.repositories.AuthRepository
import com.triptales.shared.domain.repositories.CommentRepository
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class CommentsUiState(
    val postId: String = "",
    val placeId: String? = null,
    val comments: List<Comment> = emptyList(),
    val currentUserId: String? = null,
    val bodyInput: String = "",
    val editingCommentId: String? = null,
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val formMessage: String? = null
)

class CommentsViewModel(
    private val commentRepository: CommentRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(CommentsUiState())
    val uiState: StateFlow<CommentsUiState> = _uiState.asStateFlow()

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
            runCatching { commentRepository.getComments(postId).value }
                .onSuccess { list ->
                    _uiState.update { it.copy(comments = list, isLoading = false, isSubmitting = false) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load comments") }
                }
        }
    }

    fun setBody(body: String) = _uiState.update { it.copy(bodyInput = body, formMessage = null) }

    fun startEditing(comment: Comment) {
        _uiState.update {
            it.copy(
                editingCommentId = comment.id,
                bodyInput = comment.body,
                formMessage = null
            )
        }
    }

    fun cancelEditing() {
        _uiState.update { it.copy(editingCommentId = null, bodyInput = "", formMessage = null) }
    }

    fun submit() {
        val st = _uiState.value
        val valRes = Validators.validateComment(st.bodyInput)
        if (!valRes.isValid) {
            _uiState.update { it.copy(formMessage = valRes.firstError) }
            return
        }
        val editingId = st.editingCommentId
        val previous = st.comments
        val user = authRepository.currentUser.value
        val body = st.bodyInput.trim()
        val now = currentEpochMillis()
        val optimistic = if (editingId != null) {
            previous.firstOrNull { it.id == editingId }?.copy(
                body = body,
                updatedAtEpochMs = now
            ) ?: return
        } else {
            Comment(
                id = "optimistic-comment-$now",
                postId = st.postId,
                placeId = st.placeId,
                authorId = user?.id ?: st.currentUserId.orEmpty(),
                authorName = user?.name ?: "You",
                authorUsername = user?.username ?: "you",
                authorAvatarUrl = user?.avatarUrl.orEmpty(),
                body = body,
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
                comments = optimisticList,
                isSubmitting = true,
                formMessage = null
            )
        }
        viewModelScope.launch {
            val result = if (editingId != null) {
                commentRepository.editComment(st.postId, editingId, body)
            } else {
                commentRepository.addComment(st.postId, st.placeId, body)
            }
            result
                .onSuccess { saved ->
                    _uiState.update { cur ->
                        val list = cur.comments
                            .map { if (it.id == optimistic.id) saved else it }
                            .distinctBy { it.id }
                        cur.copy(
                            comments = list,
                            isSubmitting = false,
                            editingCommentId = null,
                            bodyInput = ""
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            comments = previous,
                            isSubmitting = false,
                            editingCommentId = editingId,
                            bodyInput = st.bodyInput,
                            formMessage = err.message ?: "Could not submit comment"
                        )
                    }
                }
        }
    }

    fun deleteComment(commentId: String) {
        val st = _uiState.value
        val previous = st.comments
        val optimisticList = previous.filterNot { it.id == commentId }
        _uiState.update { it.copy(comments = optimisticList, formMessage = null) }
        viewModelScope.launch {
            commentRepository.deleteComment(st.postId, commentId)
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            comments = previous,
                            formMessage = err.message ?: "Could not delete comment"
                        )
                    }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsScreen(
    postId: String,
    placeId: String?,
    onBack: () -> Unit,
    onReportComment: (String, String?) -> Unit,
    viewModel: CommentsViewModel = koinViewModel()
) {
    LaunchedEffect(postId) { viewModel.load(postId, placeId) }
    val state by viewModel.uiState.collectAsState()
    var commentToDelete by remember { mutableStateOf<Comment?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.editingCommentId) {
        if (state.editingCommentId != null) {
            listState.animateScrollToItem(0)
        }
    }

    commentToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { commentToDelete = null },
            title = { Text("Delete comment?") },
            text = { Text("Your comment will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        commentToDelete = null
                        viewModel.deleteComment(target.id)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { commentToDelete = null }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Comments") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                state.isLoading -> item { LoadingSkeletonList(count = 2) }
                state.errorMessage != null -> item {
                    ErrorRetryView(state.errorMessage!!, onRetry = { viewModel.load(postId, placeId) })
                }
                state.comments.isEmpty() -> item {
                    EmptyStateView("No comments yet", "Be the first to share your thoughts.")
                }
                else -> {
                    items(state.comments, key = { it.id }) { comment ->
                        CommentTile(
                            comment = comment,
                            isOwn = comment.authorId == state.currentUserId,
                            onEdit = { viewModel.startEditing(comment) },
                            onDelete = { commentToDelete = comment },
                            onReport = { onReportComment(comment.id, comment.authorId) }
                        )
                    }
                }
            }
        }

        CommentComposer(
            body = state.bodyInput,
            isEditing = state.editingCommentId != null,
            isSubmitting = state.isSubmitting,
            formMessage = state.formMessage,
            onBodyChange = viewModel::setBody,
            onCancel = viewModel::cancelEditing,
            onSubmit = viewModel::submit
        )
    }
}

@Composable
private fun CommentComposer(
    body: String,
    isEditing: Boolean,
    isSubmitting: Boolean,
    formMessage: String?,
    onBodyChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSubmit: () -> Unit
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isEditing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Editing comment", style = MaterialTheme.typography.labelMedium)
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
            }
            formMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = body,
                    onValueChange = onBodyChange,
                    placeholder = { Text(if (isEditing) "Edit your comment..." else "Add a comment...") },
                    minLines = 1,
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f)
                )
                FilledIconButton(
                    onClick = onSubmit,
                    enabled = !isSubmitting
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (isEditing) "Update comment" else "Post comment"
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentTile(
    comment: Comment,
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
                AuthorAvatar(comment = comment)
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            comment.authorName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (comment.isEdited) {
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
                    if (comment.authorUsername.isNotBlank()) {
                        Text(
                            "@${comment.authorUsername}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (comment.body.isNotBlank()) {
                Text(comment.body, style = MaterialTheme.typography.bodyMedium)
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
                            contentDescription = "Edit comment",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = "Delete comment",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onReport, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Outlined.Flag,
                            contentDescription = "Report comment",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

private val Comment.isEdited: Boolean
    get() = updatedAtEpochMs > createdAtEpochMs

@Composable
private fun AuthorAvatar(comment: Comment) {
    if (comment.authorAvatarUrl.isNotBlank()) {
        AsyncImage(
            model = comment.authorAvatarUrl,
            contentDescription = comment.authorName,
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
                    comment.authorName.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}
