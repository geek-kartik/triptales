package com.triptales.shared.features.settings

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
import com.triptales.shared.core.common.ThemePreference
import com.triptales.shared.core.common.Validators
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.core.storage.rememberLocationPermissionLauncher
import com.triptales.shared.domain.models.UserSettings
import com.triptales.shared.domain.repositories.AuthRepository
import com.triptales.shared.domain.repositories.ProfileRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val nameInput: String = "",
    val bioInput: String = "",
    val homeCityInput: String = "",
    val locationLabel: String = "",
    val hasLocationPermission: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val showHelpDialog: Boolean = false,
    val showDeleteDialog: Boolean = false
)

class SettingsViewModel(
    private val profileRepository: ProfileRepository,
    private val authRepository: AuthRepository,
    private val locationService: LocationService
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            locationLabel = locationService.locationState.value.label,
            hasLocationPermission = locationService.hasPermission()
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            profileRepository.observeSettings().collect { settings ->
                _uiState.update { it.copy(settings = settings) }
            }
        }
        viewModelScope.launch {
            authRepository.currentUser.collect { user ->
                if (user != null) {
                    _uiState.update {
                        it.copy(nameInput = user.name, bioInput = user.bio, homeCityInput = user.homeCity)
                    }
                }
            }
        }
        viewModelScope.launch {
            locationService.locationState.collect { snap ->
                _uiState.update {
                    it.copy(
                        locationLabel = snap.label,
                        hasLocationPermission = locationService.hasPermission()
                    )
                }
            }
        }
    }

    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        val next = transform(_uiState.value.settings)
        _uiState.update { it.copy(settings = next, statusMessage = null) }
        viewModelScope.launch {
            profileRepository.updateSettings(next)
        }
    }

    fun setName(v: String) = _uiState.update { it.copy(nameInput = v, errorMessage = null) }
    fun setBio(v: String) = _uiState.update { it.copy(bioInput = v, errorMessage = null) }
    fun setHomeCity(v: String) = _uiState.update { it.copy(homeCityInput = v, errorMessage = null) }

    fun saveProfile(onSaved: () -> Unit) {
        val st = _uiState.value
        val valRes = Validators.validateProfile(st.nameInput, st.bioInput)
        if (!valRes.isValid) {
            _uiState.update { it.copy(errorMessage = valRes.firstError) }
            return
        }
        viewModelScope.launch {
            profileRepository.updateProfile(st.nameInput, st.bioInput, st.homeCityInput)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = "Profile saved") }
                    onSaved()
                }
                .onFailure { err -> _uiState.update { it.copy(errorMessage = err.message) } }
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        locationService.markPermissionResult(granted)
        if (granted) {
            viewModelScope.launch { locationService.requestSingleLocationUpdate() }
        }
    }

    fun setDemoCityLocation(lat: Double, lng: Double, label: String) {
        locationService.setManualLocation(lat, lng, label)
        _uiState.update { it.copy(statusMessage = "Location set to $label") }
    }

    fun toggleHelp(show: Boolean) = _uiState.update { it.copy(showHelpDialog = show) }
    fun toggleDeleteDialog(show: Boolean) = _uiState.update { it.copy(showDeleteDialog = show) }

    fun logout(onDone: () -> Unit) {
        viewModelScope.launch {
            authRepository.logout()
            onDone()
        }
    }

    fun requestAccountDeletion() {
        viewModelScope.launch {
            profileRepository.requestAccountDeletion().onSuccess { msg ->
                _uiState.update { it.copy(showDeleteDialog = false, statusMessage = msg) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onLoggedOut: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val requestLocationPermission = rememberLocationPermissionLauncher(viewModel::onLocationPermissionResult)

    if (state.showHelpDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleHelp(false) },
            title = { Text("About TripTales") },
            text = {
                Text(
                    "TripTales is a location-based social discovery MVP built with Kotlin Multiplatform, Compose Multiplatform, Ktor, PostgreSQL/PostGIS, SQLDelight, and OpenStreetMap/MapLibre.\n\nMap data © OpenStreetMap contributors."
                )
            },
            confirmButton = { TextButton(onClick = { viewModel.toggleHelp(false) }) { Text("OK") } }
        )
    }

    if (state.showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleDeleteDialog(false) },
            title = { Text("Request account deletion?") },
            text = {
                Text("This scaffold records an account deletion request. In production, user content and tokens are permanently purged after verification.")
            },
            confirmButton = {
                TextButton(onClick = viewModel::requestAccountDeletion) {
                    Text("Confirm Request", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.toggleDeleteDialog(false) }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Settings") },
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            state.statusMessage?.let {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(it, modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedButton(onClick = onOpenEditProfile, modifier = Modifier.fillMaxWidth()) {
                Text("Edit Profile")
            }

            Text("Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePreference.entries.forEach { pref ->
                    FilterChip(
                        selected = state.settings.themePreference == pref,
                        onClick = { viewModel.updateSettings { it.copy(themePreference = pref) } },
                        label = { Text(pref.name.lowercase().replaceFirstChar { c -> c.uppercase() }) }
                    )
                }
            }

            HorizontalDivider()
            Text("Location & Discovery", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("Current: ${state.locationLabel}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = requestLocationPermission) {
                    Text(if (state.hasLocationPermission) "Refresh GPS" else "Enable GPS")
                }
                OutlinedButton(onClick = { viewModel.setDemoCityLocation(37.7749, -122.4194, "San Francisco (Manual)") }) {
                    Text("Use SF Demo")
                }
            }

            SwitchRow(
                label = "Use location for nearby discovery",
                checked = state.settings.locationEnabled,
                onCheckedChange = { checked -> viewModel.updateSettings { it.copy(locationEnabled = checked) } }
            )

            Text(
                "Discovery radius: ${state.settings.discoveryRadiusKm.toInt()} km",
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = state.settings.discoveryRadiusKm.toFloat(),
                onValueChange = { km -> viewModel.updateSettings { it.copy(discoveryRadiusKm = km.toDouble()) } },
                valueRange = 5f..100f
            )

            HorizontalDivider()
            Text("Notifications", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            SwitchRow(
                label = "Nearby stories alerts",
                checked = state.settings.notifications.notifyNearbyPosts,
                onCheckedChange = { v ->
                    viewModel.updateSettings { it.copy(notifications = it.notifications.copy(notifyNearbyPosts = v)) }
                }
            )
            SwitchRow(
                label = "Review & rating replies",
                checked = state.settings.notifications.notifyReviews,
                onCheckedChange = { v ->
                    viewModel.updateSettings { it.copy(notifications = it.notifications.copy(notifyReviews = v)) }
                }
            )
            SwitchRow(
                label = "Weekly recommendations",
                checked = state.settings.notifications.notifyRecommendations,
                onCheckedChange = { v ->
                    viewModel.updateSettings { it.copy(notifications = it.notifications.copy(notifyRecommendations = v)) }
                }
            )

            HorizontalDivider()
            Text("Privacy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            SwitchRow(
                label = "Public explorer profile",
                checked = state.settings.profilePublic,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(profilePublic = v) } }
            )
            SwitchRow(
                label = "Show exact distance on cards",
                checked = state.settings.showExactDistance,
                onCheckedChange = { v -> viewModel.updateSettings { it.copy(showExactDistance = v) } }
            )

            HorizontalDivider()
            TextButton(onClick = { viewModel.toggleHelp(true) }) { Text("Help & Open-Source Attribution") }
            OutlinedButton(
                onClick = { viewModel.logout(onLoggedOut) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Log Out")
            }
            TextButton(
                onClick = { viewModel.toggleDeleteDialog(true) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (state.settings.deletionRequested) "Account Deletion Requested" else "Delete Account",
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Edit Profile") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            OutlinedTextField(
                value = state.nameInput,
                onValueChange = viewModel::setName,
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.homeCityInput,
                onValueChange = viewModel::setHomeCity,
                label = { Text("Home City") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.bioInput,
                onValueChange = viewModel::setBio,
                label = { Text("Bio") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { viewModel.saveProfile(onBack) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Changes")
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
