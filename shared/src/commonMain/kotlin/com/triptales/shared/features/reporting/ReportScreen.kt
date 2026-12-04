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
    viewModel: ReportViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Report ${targetType.lowercase().replaceFirstChar { it.uppercase() }}") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        if (state.submittedRecord != null) {
            val rec = state.submittedRecord!!
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Report Submitted", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Reference ID: ${rec.id}")
                Text("Status: ${rec.status.name}")
                Text("Thank you for helping keep TripTales safe. Our moderation workflow has logged this report.")
                Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Done") }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Why are you reporting this content?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                ReportReason.entries.forEach { reason ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectReason(reason) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = state.selectedReason == reason,
                            onClick = { viewModel.selectReason(reason) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(reason.label)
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
                        Text("Hide this post from my feed")
                        Switch(checked = state.hidePost, onCheckedChange = viewModel::setHidePost)
                    }
                }

                if (!targetAuthorId.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Block author (safety scaffold)")
                        Switch(checked = state.blockUser, onCheckedChange = viewModel::setBlockUser)
                    }
                }

                state.validationError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                }
                state.errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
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
}
