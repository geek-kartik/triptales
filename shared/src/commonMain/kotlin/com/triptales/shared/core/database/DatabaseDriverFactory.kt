package com.triptales.shared.core.database

import app.cash.sqldelight.db.SqlDriver
import com.triptales.shared.db.TripTalesDatabase

expect class DatabaseDriverFactory {
    fun createDriver(): SqlDriver
}

fun createTripTalesDatabase(driverFactory: DatabaseDriverFactory): TripTalesDatabase {
    return TripTalesDatabase(driverFactory.createDriver())
}
