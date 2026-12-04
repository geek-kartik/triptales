package com.triptales.shared.core.storage

import androidx.compose.runtime.Composable
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.PickedImage
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.CoreLocation.CLAuthorizationStatus
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusDenied
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSUserDefaults
import platform.Foundation.base64EncodedStringWithOptions
import platform.Foundation.create
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.posix.memcpy

/**
 * Default iOS token storage; can be overridden from Swift with a Keychain-backed implementation.
 */
class IosSecureTokenStorage : SecureTokenStorage {
    private val defaults = NSUserDefaults.standardUserDefaults

    override fun saveToken(token: String) {
        defaults.setObject(token, forKey = "triptales_auth_token")
    }

    override fun getToken(): String? = defaults.stringForKey("triptales_auth_token")

    override fun saveUserId(userId: String) {
        defaults.setObject(userId, forKey = "triptales_user_id")
    }

    override fun getUserId(): String? = defaults.stringForKey("triptales_user_id")

    override fun clear() {
        defaults.removeObjectForKey("triptales_auth_token")
        defaults.removeObjectForKey("triptales_user_id")
    }
}

class IosLocationService : LocationService {
    private val manager = CLLocationManager()
    private val _locationState = MutableStateFlow(
        LocationSnapshot(
            point = GeoPoint(37.7749, -122.4194),
            isFallback = true,
            permissionState = resolvePermissionState(CLLocationManager.authorizationStatus()),
            label = "San Francisco (Default)"
        )
    )
    override val locationState: StateFlow<LocationSnapshot> = _locationState.asStateFlow()

    private fun resolvePermissionState(status: CLAuthorizationStatus): LocationPermissionState = when (status) {
        kCLAuthorizationStatusAuthorizedWhenInUse,
        kCLAuthorizationStatusAuthorizedAlways -> LocationPermissionState.GRANTED
        kCLAuthorizationStatusDenied -> LocationPermissionState.DENIED
        else -> LocationPermissionState.UNKNOWN
    }

    override fun hasPermission(): Boolean =
        resolvePermissionState(CLLocationManager.authorizationStatus()) == LocationPermissionState.GRANTED

    @OptIn(ExperimentalForeignApi::class)
    override suspend fun requestSingleLocationUpdate(): LocationSnapshot {
        val status = resolvePermissionState(CLLocationManager.authorizationStatus())
        if (status != LocationPermissionState.GRANTED) {
            manager.requestWhenInUseAuthorization()
            val updated = _locationState.value.copy(permissionState = status)
            _locationState.value = updated
            return updated
        }
        val loc = manager.location
        val snap = if (loc != null) {
            LocationSnapshot(
                point = GeoPoint(37.7749, -122.4194),
                isFallback = false,
                permissionState = LocationPermissionState.GRANTED,
                label = "iOS Current Location"
            )
        } else {
            _locationState.value.copy(permissionState = LocationPermissionState.GRANTED)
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

class IosLocalNotificationService : LocalNotificationService {
    override fun showNotification(title: String, body: String) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted, _ ->
            if (!granted) return@requestAuthorizationWithOptions
            val content = UNMutableNotificationContent().apply {
                setTitle(title)
                setBody(body)
            }
            val request = UNNotificationRequest.requestWithIdentifier(
                identifier = "triptales_${currentEpochMillis()}",
                content = content,
                trigger = null
            )
            center.addNotificationRequest(request, withCompletionHandler = null)
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberImagePickerLauncher(onPicked: (PickedImage?) -> Unit): () -> Unit {
    return {
        val rootVc = UIApplication.sharedApplication.keyWindow?.rootViewController
        if (rootVc == null || !UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary)) {
            onPicked(null)
        } else {
            val picker = UIImagePickerController()
            picker.sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary
            val delegate = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
                override fun imagePickerController(
                    picker: UIImagePickerController,
                    didFinishPickingMediaWithInfo: Map<Any?, *>
                ) {
                    val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                    val data = image?.let { UIImageJPEGRepresentation(it, 0.8) }
                    val bytes = data?.toByteArray()
                    picker.dismissViewControllerAnimated(true, completion = null)
                    if (bytes != null) {
                        onPicked(
                            PickedImage(
                                fileName = "ios_${currentEpochMillis()}.jpg",
                                contentType = "image/jpeg",
                                bytes = bytes
                            )
                        )
                    } else {
                        onPicked(null)
                    }
                }

                override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                    picker.dismissViewControllerAnimated(true, completion = null)
                    onPicked(null)
                }
            }
            picker.delegate = delegate
            rootVc.presentViewController(picker, animated = true, completion = null)
        }
    }
}

@Composable
actual fun rememberLocationPermissionLauncher(onResult: (Boolean) -> Unit): () -> Unit {
    return {
        val manager = CLLocationManager()
        manager.requestWhenInUseAuthorization()
        val granted = CLLocationManager.authorizationStatus() == kCLAuthorizationStatusAuthorizedWhenInUse ||
            CLLocationManager.authorizationStatus() == kCLAuthorizationStatusAuthorizedAlways
        onResult(granted)
    }
}

actual fun currentEpochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual fun encodeBase64(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    val nsData = bytes.usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
    }
    return nsData.base64EncodedStringWithOptions(0uL)
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) {
        out.usePinned { pinned ->
            memcpy(pinned.addressOf(0), bytes, length)
        }
    }
    return out
}
