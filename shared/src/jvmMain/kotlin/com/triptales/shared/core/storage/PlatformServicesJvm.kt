package com.triptales.shared.core.storage

import androidx.compose.runtime.Composable
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.PickedImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Base64

class InMemorySecureTokenStorage : SecureTokenStorage {
    private var token: String? = null
    private var userId: String? = null

    override fun saveToken(token: String) {
        this.token = token
    }

    override fun getToken(): String? = token

    override fun saveUserId(userId: String) {
        this.userId = userId
    }

    override fun getUserId(): String? = userId

    override fun clear() {
        token = null
        userId = null
    }
}

class JvmLocationService : LocationService {
    private val _locationState = MutableStateFlow(
        LocationSnapshot(
            point = GeoPoint(37.7749, -122.4194),
            isFallback = true,
            permissionState = LocationPermissionState.GRANTED,
            label = "San Francisco (Demo)"
        )
    )
    override val locationState: StateFlow<LocationSnapshot> = _locationState.asStateFlow()

    override fun hasPermission(): Boolean = true

    override suspend fun requestSingleLocationUpdate(): LocationSnapshot = _locationState.value

    override fun setManualLocation(lat: Double, lng: Double, label: String) {
        _locationState.value = _locationState.value.copy(
            point = GeoPoint(lat, lng),
            isFallback = false,
            label = label
        )
    }

    override fun markPermissionResult(granted: Boolean) {
        _locationState.value = _locationState.value.copy(
            permissionState = if (granted) LocationPermissionState.GRANTED else LocationPermissionState.DENIED
        )
    }
}

class JvmLocalNotificationService : LocalNotificationService {
    override fun showNotification(title: String, body: String) {
        println("[TripTales Notification] $title: $body")
    }
}

@Composable
actual fun rememberImagePickerLauncher(onPicked: (PickedImage?) -> Unit): () -> Unit = {
    onPicked(null)
}

@Composable
actual fun rememberLocationPermissionLauncher(onResult: (Boolean) -> Unit): () -> Unit = {
    onResult(true)
}

actual fun currentEpochMillis(): Long = System.currentTimeMillis()

actual fun encodeBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
