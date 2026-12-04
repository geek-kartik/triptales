# TripTales Architecture & MVP Status

## Architecture Overview

- **Presentation (`shared/features/*`)**: Feature-oriented screens + `androidx.lifecycle.ViewModel` holding immutable `StateFlow` UI state.
- **Domain (`shared/domain/*`)**: Models, validation (`Validators`), deterministic `RecommendationEngine`, and repository/provider interfaces at boundaries (`DiscoveryProvider`, `GeocodingProvider`, repositories).
- **Data (`shared/data/*`)**: Ktor Client (`TripTalesApiClient`) + SQLDelight offline cache (`LocalCacheDataSource`: posts, places, reviews, reports, bookmarks, profile, interests, preferences, drafts, search history) + retryable sync queue (`pending_sync_actions`: create/update/delete post, toggle bookmark) + `LocalSeedData`.
- **Core (`shared/core/*`)**: Platform `expect/actual` services (`SecureTokenStorage`, `LocationService`, `LocalNotificationService`, `rememberImagePickerLauncher`, `DatabaseDriverFactory`), `TripTalesMapView` (MapLibre Compose), `TripTalesTheme` & reusable UI components.
- **Backend (`server/`)**: Single modular monolith Ktor Netty server with `PostgresTripTalesStore` (PostGIS `ST_DWithin` / `ST_Distance`), `InMemoryTripTalesStore` fallback, `OsmProviderService` (cached + throttled Overpass & Photon), and `MediaStorageService` (local disk / MinIO S3).

## Production-Upgradeable Scaffolds (Not Production-Hardened Yet)

- **Authentication**: Local demo token (`demo-token-<userId>`) for development; swap `CompositeTokenVerifier` with JWT/JWKS verification and OAuth2/PKCE before production.
- **Moderation & Account Deletion**: Reports are persisted with `SUBMITTED` status and local hide/block filtering; admin moderation dashboard and async GDPR purge jobs are scaffolded.
- **Notifications**: Local OS notifications are wired; FCM/APNs remote push registration should be added for production.
