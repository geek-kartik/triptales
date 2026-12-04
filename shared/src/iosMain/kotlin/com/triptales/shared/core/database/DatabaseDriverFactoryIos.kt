package com.triptales.shared.core.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.triptales.shared.db.TripTalesDatabase

actual class DatabaseDriverFactory {
    actual fun createDriver(): SqlDriver {
        return NativeSqliteDriver(TripTalesDatabase.Schema, "triptales.db")
    }
}
