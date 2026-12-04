# TripTales — Lean KMP Social Discovery MVP

TripTales is a location-based social discovery application built with Kotlin Multiplatform, Compose Multiplatform, Ktor Server, PostgreSQL + PostGIS, SQLDelight, Koin, Coil 3, and MapLibre + OpenStreetMap.

## Modules

- `composeApp/` — Android application host (`MainActivity`, permissions, deep links, Koin startup).
- `shared/` — Shared KMP code (`core`, `domain`, `data`, `features`, Compose Multiplatform UI, SQLDelight local cache, Ktor Client, MapLibre Compose).
- `iosApp/` — iOS SwiftUI wrapper + XcodeGen `project.yml`.
- `server/` — Modular monolith Ktor Netty backend with PostgreSQL/PostGIS, SQL migrations, MinIO/local media upload, and configurable OSM Overpass/Photon proxy.
- `docker-compose.yml` — Local PostgreSQL + PostGIS, MinIO, and backend server.

## Quick Start (Local Demo Mode — No API Keys Required)

### 1. Run Backend & Infrastructure (Optional for Demo)
With Docker:
```bash
docker compose up --build
```
Or run Ktor Server directly on JVM (automatically falls back to seeded in-memory store if `DATABASE_URL` is not set):
```bash
./gradlew :server:run
```
Verify health:
```bash
curl http://localhost:8080/health
```

### 2. Run Tests
```bash
./gradlew :server:test :shared:jvmTest :composeApp:testDebugUnitTest
```

### 3. Build Android APK
```bash
./gradlew :composeApp:assembleDebug
```
The Android emulator reaches the host server via `http://10.0.2.2:8080`. If the server is offline, the mobile app runs in Demo / Local Cache mode using SQLDelight + seeded San Francisco Bay Area data. Posts, reviews, reports, bookmarks, profile, interests, preferences and drafts are cached locally; post create/update/delete and bookmark toggles are queued in `pending_sync_actions` for retryable sync. Offline-only reviews/reports are clearly marked as local demo data and are not reported as server-synced.

### 4. Build iOS Framework & Xcode Project
```bash
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64
cd iosApp && xcodegen generate
```

## Configuration & Cost Strategy

- **Maps**: MapLibre Compose with OpenFreeMap Liberty style (`© OpenStreetMap contributors`).
- **OSM Discovery / Geocoding**: Disabled by default (`OSM_ENABLE_EXTERNAL=false`) to avoid hitting public community servers during local testing; enable via `OSM_ENABLE_EXTERNAL=true` with built-in server TTL cache and throttling.
- **Auth**: Demo login (`/api/v1/auth/demo-login`) is enabled when `TRIPTALES_ALLOW_DEMO_AUTH=true`. Production deployments must disable demo auth and wire a signed JWT/OAuth `TokenVerifier`.
- **Media Storage**: Defaults to local disk (`/uploads`); set `STORAGE_MODE=s3` with `S3_ENDPOINT` and `S3_BUCKET` for MinIO / S3-compatible storage.
