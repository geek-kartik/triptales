package com.triptales.app

import android.app.Application
import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.database.DatabaseDriverFactory
import com.triptales.shared.core.storage.AndroidLocalNotificationService
import com.triptales.shared.core.storage.AndroidLocationService
import com.triptales.shared.core.storage.AndroidSecureTokenStorage
import com.triptales.shared.core.storage.LocalNotificationService
import com.triptales.shared.core.storage.LocationService
import com.triptales.shared.core.storage.SecureTokenStorage
import com.triptales.shared.di.sharedModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

class TripTalesApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val androidPlatformModule = module {
            single { DatabaseDriverFactory(androidContext()) }
            single<SecureTokenStorage> { AndroidSecureTokenStorage(androidContext()) }
            single<LocationService> { AndroidLocationService(androidContext()) }
            single<LocalNotificationService> { AndroidLocalNotificationService(androidContext()) }
        }
        startKoin {
            androidContext(this@TripTalesApplication)
            modules(androidPlatformModule, sharedModule(AppConfig()))
        }
    }
}
