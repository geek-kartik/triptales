package com.triptales.shared.core.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.triptales.shared.db.TripTalesDatabase

actual class DatabaseDriverFactory(private val jdbcUrl: String = JdbcSqliteDriver.IN_MEMORY) {
    actual fun createDriver(): SqlDriver {
        val driver = JdbcSqliteDriver(jdbcUrl)
        TripTalesDatabase.Schema.create(driver)
        return driver
    }
}
