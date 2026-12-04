package com.triptales.shared

import androidx.compose.ui.window.ComposeUIViewController
import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.database.DatabaseDriverFactory
import com.triptales.shared.core.storage.IosLocalNotificationService
import com.triptales.shared.core.storage.IosLocationService
import com.triptales.shared.core.storage.IosSecureTokenStorage
import com.triptales.shared.core.storage.LocalNotificationService
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.core.storage.SecureTokenStorage
import com.triptales.shared.di.sharedModule
import org.koin.core.context.startKoin
import org.koin.dsl.module
import platform.UIKit.UIViewController

private var koinStarted = false

fun initIosKoin(customTokenStorage: SecureTokenStorage? = null) {
    if (koinStarted) return
    koinStarted = true
    val iosPlatformModule = module {
        single { DatabaseDriverFactory() }
        single<SecureTokenStorage> { customTokenStorage ?: IosSecureTokenStorage() }
        single<LocationService> { IosLocationService() }
        single<LocalNotificationService> { IosLocalNotificationService() }
    }
    startKoin {
        modules(iosPlatformModule, sharedModule(AppConfig()))
    }
}

fun MainViewController(): UIViewController {
    initIosKoin()
    return ComposeUIViewController { TripTalesApp() }
}
