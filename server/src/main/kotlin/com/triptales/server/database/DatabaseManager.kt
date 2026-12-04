package com.triptales.server.database

import com.triptales.server.config.ServerConfig
import com.triptales.server.repositories.TripTalesStore
import com.triptales.server.repositories.InMemoryTripTalesStore
import com.triptales.server.repositories.PostgresTripTalesStore
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.slf4j.LoggerFactory

object DatabaseManager {
    private val logger = LoggerFactory.getLogger(DatabaseManager::class.java)

    fun createStore(config: ServerConfig): Pair<TripTalesStore, () -> Unit> {
        val dbUrl = config.databaseUrl
        if (dbUrl.isNullOrBlank()) {
            logger.info("DATABASE_URL not set; starting with InMemoryTripTalesStore (demo seed data).")
            return InMemoryTripTalesStore() to {}
        }
        return try {
            val hikariConfig = HikariConfig().apply {
                jdbcUrl = dbUrl
                username = config.databaseUser
                password = config.databasePassword
                maximumPoolSize = 8
                connectionTimeout = 5000
                validationTimeout = 3000
            }
            val dataSource = HikariDataSource(hikariConfig)
            runMigrations(dataSource)
            val pgStore = PostgresTripTalesStore(dataSource)
            pgStore.seedIfEmpty()
            logger.info("Connected to PostgreSQL/PostGIS and verified migrations.")
            pgStore to { dataSource.close() }
        } catch (ex: Exception) {
            logger.warn("PostgreSQL unavailable ({}). Falling back to InMemoryTripTalesStore.", ex.message)
            InMemoryTripTalesStore() to {}
        }
    }

    private fun runMigrations(dataSource: HikariDataSource) {
        val sql = DatabaseManager::class.java.classLoader
            .getResource("db/migration/V1__init.sql")
            ?.readText()
            ?: error("Missing migration V1__init.sql")

        dataSource.connection.use { conn ->
            conn.autoCommit = false
            try {
                conn.createStatement().use { stmt ->
                    for (raw in sql.split(";")) {
                        val trimmed = raw.trim()
                        if (trimmed.isNotEmpty()) {
                            stmt.execute(trimmed)
                        }
                    }
                    stmt.execute(
                        "INSERT INTO schema_migrations(version, applied_at_epoch_ms) VALUES ('V1__init', ${System.currentTimeMillis()}) ON CONFLICT (version) DO NOTHING"
                    )
                }
                conn.commit()
            } catch (ex: Exception) {
                conn.rollback()
                throw ex
            }
        }
    }
}
