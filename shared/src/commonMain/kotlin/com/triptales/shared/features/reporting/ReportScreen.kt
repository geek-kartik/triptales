package com.triptales.shared.features.reporting

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.triptales.shared.core.common.Validators
import com.triptales.shared.domain.models.ReportReason
import com.triptales.shared.domain.models.ReportRecord
import com.triptales.shared.domain.models.ReportSubmission
import com.triptales.shared.domain.repositories.ReportRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class ReportUiState(
    val selectedReason: ReportReason? = null,
    val description: String = "",
    val hidePost: Boolean = true,
    val blockUser: Boolean = false,
    val isSubmitting: Boolean = false,
    val validationError: String? = null,
    val submittedRecord: ReportRecord? = null,
    val errorMessage: String? = null
)

class ReportViewModel(
    private val reportRepository: ReportRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(ReportUiState())
    val uiState: StateFlow<ReportUiState> = _uiState.asStateFlow()

    fun selectReason(reason: ReportReason) =
        _uiState.update { it.copy(selectedReason = reason, validationError = null) }

    fun updateDescription(desc: String) =
        _uiState.update { it.copy(description = desc, validationError = null) }

    fun setHidePost(hide: Boolean) = _uiState.update { it.copy(hidePost = hide) }
    fun setBlockUser(block: Boolean) = _uiState.update { it.copy(blockUser = block) }

    fun submit(targetType: String, targetId: String, targetAuthorId: String?) {
        val st = _uiState.value
        val valRes = Validators.validateReport(st.selectedReason?.code, st.description)
        if (!valRes.isValid) {
            _uiState.update { it.copy(validationError = valRes.firstError) }
            return
        }
        _uiState.update { it.copy(isSubmitting = true, errorMessage = null) }
        viewModelScope.launch {
            reportRepository.submitReport(
                ReportSubmission(
                    targetType = targetType,
                    targetId = targetId,
                    reason = st.selectedReason!!,
                    description = st.description,
                    hidePost = st.hidePost && targetType.equals("POST", ignoreCase = true),
                    blockUserId = if (st.blockUser) targetAuthorId else null
                )
            )
                .onSuccess { record ->
                    _uiState.update { it.copy(isSubmitting = false, submittedRecord = record) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isSubmitting = false, errorMessage = err.message ?: "Failed to submit report") }
                }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportScreen(
    targetType: String,
    targetId: String,
    targetAuthorId: String?,
    onBack: () -> Unit,
    onReportSubmitted: (ReportRecord) -> Unit = {},
    viewModel: ReportViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    LaunchedEffect(state.submittedRecord) {
        state.submittedRecord?.let(onReportSubmitted)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Report ${targetType.lowercase().replaceFirstChar { it.uppercase() }}") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Why are you reporting this content?",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ReportReason.entries.forEach { reason ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectReason(reason) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = state.selectedReason == reason,
                            onClick = { viewModel.selectReason(reason) }
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(reason.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }

            OutlinedTextField(
                value = state.description,
                onValueChange = viewModel::updateDescription,
                label = { Text("Additional details (optional)") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            if (targetType.equals("POST", ignoreCase = true)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Hide this post from my feed", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = state.hidePost, onCheckedChange = viewModel::setHidePost)
                }
            }

            if (!targetAuthorId.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Block author (safety scaffold)", style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = state.blockUser, onCheckedChange = viewModel::setBlockUser)
                }
            }

            state.validationError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            state.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = { viewModel.submit(targetType, targetId, targetAuthorId) },
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (state.isSubmitting) "Submitting..." else "Submit Report")
            }
        }
    }
}
