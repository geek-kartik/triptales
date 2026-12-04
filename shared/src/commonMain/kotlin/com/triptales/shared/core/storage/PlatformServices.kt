package com.triptales.shared.core.storage

import androidx.compose.runtime.Composable
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.PickedImage
import kotlinx.coroutines.flow.StateFlow

interface SecureTokenStorage {
    fun saveToken(token: String)
    fun getToken(): String?
    fun saveUserId(userId: String)
    fun getUserId(): String?
    fun clear()
}

enum class LocationPermissionState {
    UNKNOWN,
    GRANTED,
    DENIED
}

data class LocationSnapshot(
    val point: GeoPoint,
    val isFallback: Boolean,
    val permissionState: LocationPermissionState,
    val label: String
)

interface LocationService {
    val locationState: StateFlow<LocationSnapshot>
    fun hasPermission(): Boolean
    suspend fun requestSingleLocationUpdate(): LocationSnapshot
    fun setManualLocation(lat: Double, lng: Double, label: String = "Selected Location")
    fun markPermissionResult(granted: Boolean)
}

interface LocalNotificationService {
    fun showNotification(title: String, body: String)
}

@Composable
expect fun rememberImagePickerLauncher(onPicked: (PickedImage?) -> Unit): () -> Unit

@Composable
expect fun rememberLocationPermissionLauncher(onResult: (Boolean) -> Unit): () -> Unit

expect fun currentEpochMillis(): Long
expect fun encodeBase64(bytes: ByteArray): String
