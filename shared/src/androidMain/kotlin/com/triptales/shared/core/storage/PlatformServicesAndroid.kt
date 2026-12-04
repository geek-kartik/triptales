package com.triptales.shared.core.storage

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.PickedImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AndroidSecureTokenStorage(context: Context) : SecureTokenStorage {
    private val prefs = context.getSharedPreferences("triptales_secure_prefs", Context.MODE_PRIVATE)
    private val keyAlias = "triptales_auth_aes_key"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val enc = Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            "$iv:$enc"
        }.getOrElse { plain }
    }

    private fun decrypt(stored: String): String? {
        if (!stored.contains(":")) return stored
        return runCatching {
            val parts = stored.split(":", limit = 2)
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun saveToken(token: String) {
        prefs.edit().putString("auth_token", encrypt(token)).apply()
    }

    override fun getToken(): String? = prefs.getString("auth_token", null)?.let(::decrypt)

    override fun saveUserId(userId: String) {
        prefs.edit().putString("user_id", userId).apply()
    }

    override fun getUserId(): String? = prefs.getString("user_id", null)

    override fun clear() {
        prefs.edit().remove("auth_token").remove("user_id").apply()
    }
}

class AndroidLocationService(private val context: Context) : LocationService {
    private val defaultSnapshot = LocationSnapshot(
        point = GeoPoint(37.7749, -122.4194),
        isFallback = true,
        permissionState = if (hasPermission()) LocationPermissionState.GRANTED else LocationPermissionState.UNKNOWN,
        label = "San Francisco (Default)"
    )

    private val _locationState = MutableStateFlow(defaultSnapshot)
    override val locationState: StateFlow<LocationSnapshot> = _locationState.asStateFlow()

    override fun hasPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    override suspend fun requestSingleLocationUpdate(): LocationSnapshot {
        if (!hasPermission()) {
            val updated = _locationState.value.copy(permissionState = LocationPermissionState.DENIED)
            _locationState.value = updated
            return updated
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val loc = lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        val snap = if (loc != null) {
            LocationSnapshot(
                point = GeoPoint(loc.latitude, loc.longitude),
                isFallback = false,
                permissionState = LocationPermissionState.GRANTED,
                label = "Current GPS Location"
            )
        } else {
            _locationState.value.copy(
                permissionState = LocationPermissionState.GRANTED,
                isFallback = true,
                label = "San Francisco (Last Known Fallback)"
            )
        }
        _locationState.value = snap
        return snap
    }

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

class AndroidLocalNotificationService(private val context: Context) : LocalNotificationService {
    private val channelId = "triptales_updates"

    override fun showNotification(title: String, body: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "TripTales Updates", NotificationManager.IMPORTANCE_DEFAULT)
            nm.createNotificationChannel(channel)
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_map)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() % 10000).toInt(), notification)
    }
}

@Composable
actual fun rememberImagePickerLauncher(onPicked: (PickedImage?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) {
            onPicked(null)
            return@rememberLauncherForActivityResult
        }
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (bytes != null) {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val ext = if (mime.contains("png")) "png" else "jpg"
            onPicked(
                PickedImage(
                    fileName = "photo_${System.currentTimeMillis()}.$ext",
                    contentType = mime,
                    bytes = bytes,
                    previewUri = uri.toString()
                )
            )
        } else {
            onPicked(null)
        }
    }
    return {
        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}

@Composable
actual fun rememberLocationPermissionLauncher(onResult: (Boolean) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        onResult(granted)
    }
    return {
        launcher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }
}

actual fun currentEpochMillis(): Long = System.currentTimeMillis()

actual fun encodeBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
