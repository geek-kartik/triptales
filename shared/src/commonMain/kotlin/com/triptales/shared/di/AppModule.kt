package com.triptales.shared.di

import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.core.database.DatabaseDriverFactory
import com.triptales.shared.core.database.createTripTalesDatabase
import com.triptales.shared.core.network.TripTalesApiClient
import com.triptales.shared.data.local.LocalCacheDataSource
import com.triptales.shared.data.repositories.*
import com.triptales.shared.domain.repositories.*
import com.triptales.shared.features.bookmarks.BookmarksViewModel
import com.triptales.shared.features.dashboard.DashboardViewModel
import com.triptales.shared.features.interests.RecommendationsViewModel
import com.triptales.shared.features.post.CreatePostViewModel
import com.triptales.shared.features.post.PostDetailsViewModel
import com.triptales.shared.features.profile.ProfileViewModel
import com.triptales.shared.features.reporting.ReportViewModel
import com.triptales.shared.features.comment.CommentsViewModel
import com.triptales.shared.features.search.ExploreViewModel
import com.triptales.shared.features.search.PlaceDetailsViewModel
import com.triptales.shared.features.settings.SettingsViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

fun sharedModule(config: AppConfig = AppConfig()): Module = module {
    single { config }
    single { createTripTalesDatabase(get<DatabaseDriverFactory>()) }
    single { LocalCacheDataSource(get()) }
    single { TripTalesApiClient(get(), get()) }

    single<AuthRepository> { AuthRepositoryImpl(get(), get(), get()) }
    single<FeedRepository> { FeedRepositoryImpl(get(), get(), get()) }
    single { LocalDemoDiscoveryProvider(get()) }
    single<DiscoveryProvider> { ConfigurableDiscoveryProvider(get(), get(), get(), get()) }
    single<GeocodingProvider> { ConfigurableGeocodingProvider(get(), get(), get()) }
    single<PlaceRepository> { PlaceRepositoryImpl(get(), get()) }
    single<CommentRepository> { CommentRepositoryImpl(get(), get(), get()) }
    single<BookmarkRepository> { BookmarkRepositoryImpl(get(), get()) }
    single<ProfileRepository> { ProfileRepositoryImpl(get(), get(), get()) }
    single<ReportRepository> { ReportRepositoryImpl(get(), get(), get()) }

    viewModel { DashboardViewModel(get(), get(), get(), get()) }
    viewModel { ExploreViewModel(get(), get(), get(), get()) }
    viewModel { PlaceDetailsViewModel(get(), get()) }
    viewModel { CreatePostViewModel(get(), get(), get(), get(), get()) }
    viewModel { PostDetailsViewModel(get(), get(), get(), get()) }
    viewModel { CommentsViewModel(get(), get()) }
    viewModel { RecommendationsViewModel(get(), get()) }
    viewModel { BookmarksViewModel(get(), get(), get()) }
    viewModel { ProfileViewModel(get(), get(), get()) }
    viewModel { SettingsViewModel(get(), get(), get()) }
    viewModel { ReportViewModel(get()) }
}
