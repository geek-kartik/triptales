package com.triptales.server.config

data class ServerConfig(
    val port: Int = System.getenv("PORT")?.toIntOrNull() ?: 8080,
    val environment: String = System.getenv("TRIPTALES_ENV") ?: "dev",
    val allowDemoAuth: Boolean = (System.getenv("TRIPTALES_ALLOW_DEMO_AUTH") ?: "true").toBooleanStrictOrNull() ?: true,
    val databaseUrl: String? = System.getenv("DATABASE_URL"),
    val databaseUser: String = System.getenv("DATABASE_USER") ?: "triptales",
    val databasePassword: String = System.getenv("DATABASE_PASSWORD") ?: "triptales_dev",
    val storageMode: String = System.getenv("STORAGE_MODE") ?: "local",
    val localUploadDir: String = System.getenv("LOCAL_UPLOAD_DIR") ?: "uploads",
    val s3Endpoint: String = System.getenv("S3_ENDPOINT") ?: "http://localhost:9000",
    val s3Bucket: String = System.getenv("S3_BUCKET") ?: "triptales-media",
    val overpassUrl: String = System.getenv("OSM_OVERPASS_URL") ?: "https://overpass-api.de/api/interpreter",
    val photonUrl: String = System.getenv("PHOTON_URL") ?: "https://photon.komoot.io/api",
    val enableExternalOsm: Boolean = (System.getenv("OSM_ENABLE_EXTERNAL") ?: "false").toBooleanStrictOrNull() ?: false
)
