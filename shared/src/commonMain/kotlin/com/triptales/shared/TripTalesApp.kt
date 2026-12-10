package com.triptales.shared

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import com.triptales.shared.core.designsystem.TripTalesTheme
import com.triptales.shared.core.network.TripTalesApiClient
import com.triptales.shared.domain.models.UserSettings
import com.triptales.shared.domain.repositories.AuthRepository
import com.triptales.shared.domain.repositories.ProfileRepository
import com.triptales.shared.features.bookmarks.BookmarksScreen
import com.triptales.shared.features.dashboard.DashboardScreen
import com.triptales.shared.features.interests.InterestsScreen
import com.triptales.shared.features.interests.RecommendationsScreen
import com.triptales.shared.features.post.CreateEditPostScreen
import com.triptales.shared.features.post.PostDetailsScreen
import com.triptales.shared.features.profile.ProfileScreen
import com.triptales.shared.features.reporting.ReportScreen
import com.triptales.shared.features.comment.CommentsScreen
import com.triptales.shared.features.search.ExploreScreen
import com.triptales.shared.features.search.PlaceDetailsScreen
import com.triptales.shared.features.settings.EditProfileScreen
import com.triptales.shared.features.settings.SettingsScreen
import com.triptales.shared.navigation.AppRoute
import com.triptales.shared.navigation.DeepLinkParser
import org.koin.compose.koinInject

private data class BottomTab(
    val label: String,
    val icon: ImageVector,
    val route: AppRoute
)

@OptIn(coil3.annotation.ExperimentalCoilApi::class)
@Composable
fun TripTalesApp(initialDeepLinkUri: String? = null) {
    val authRepository: AuthRepository = koinInject()
    val profileRepository: ProfileRepository = koinInject()
    val apiClient: TripTalesApiClient = koinInject()

    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components {
                add(KtorNetworkFetcherFactory(apiClient.httpClient))
            }
            .build()
    }

    LaunchedEffect(Unit) {
        authRepository.restoreOrAutoDemoLogin()
    }

    val settings by profileRepository.observeSettings().collectAsState(initial = UserSettings())
    val navController = rememberNavController()

    LaunchedEffect(initialDeepLinkUri) {
        DeepLinkParser.parse(initialDeepLinkUri)?.let { target ->
            navController.navigate(target)
        }
    }

    val bottomTabs = remember {
        listOf(
            BottomTab("Home", Icons.Filled.Home, AppRoute.Home),
            BottomTab("Explore", Icons.Filled.Explore, AppRoute.Explore),
            BottomTab("Create", Icons.Filled.AddCircle, AppRoute.CreatePost()),
            BottomTab("Saved", Icons.Filled.Bookmark, AppRoute.Bookmarks),
            BottomTab("Profile", Icons.Filled.Person, AppRoute.Profile)
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    val showBottomBar = bottomTabs.any { tab ->
        currentDest?.hasRoute(tab.route::class) == true
    }

    TripTalesTheme(themePreference = settings.themePreference) {
        Scaffold(
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        bottomTabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = tab.route !is AppRoute.CreatePost
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding())
                    .consumeWindowInsets(PaddingValues(bottom = innerPadding.calculateBottomPadding()))
            ) {
                NavHost(
                    navController = navController,
                    startDestination = AppRoute.Home
                ) {
                    composable<AppRoute.Home> {
                        DashboardScreen(
                            onOpenPost = { id -> navController.navigate(AppRoute.PostDetails(id)) },
                            onOpenComments = { postId, placeId -> navController.navigate(AppRoute.Comments(postId, placeId)) },
                            onOpenReport = { postId, authorId -> navController.navigate(AppRoute.Report("POST", postId, authorId)) },
                            onOpenRecommendations = { navController.navigate(AppRoute.Recommendations) }
                        )
                    }
                    composable<AppRoute.Explore> {
                        ExploreScreen(
                            onOpenPlace = { placeId -> navController.navigate(AppRoute.PlaceDetails(placeId)) },
                            onOpenPost = { postId -> navController.navigate(AppRoute.PostDetails(postId)) }
                        )
                    }
                    composable<AppRoute.CreatePost> { entry ->
                        val args = entry.toRoute<AppRoute.CreatePost>()
                        CreateEditPostScreen(
                            editingPostId = args.editingPostId,
                            onPostSaved = { savedId ->
                                navController.navigate(AppRoute.PostDetails(savedId)) {
                                    popUpTo(AppRoute.Home)
                                }
                            },
                            onCancel = { navController.popBackStack() }
                        )
                    }
                    composable<AppRoute.Bookmarks> {
                        BookmarksScreen(
                            onOpenPost = { id -> navController.navigate(AppRoute.PostDetails(id)) },
                            onExploreClick = { navController.navigate(AppRoute.Explore) }
                        )
                    }
                    composable<AppRoute.Profile> {
                        ProfileScreen(
                            onOpenSettings = { navController.navigate(AppRoute.Settings) },
                            onEditProfile = { navController.navigate(AppRoute.EditProfile) },
                            onEditInterests = { navController.navigate(AppRoute.Interests) },
                            onOpenPost = { id -> navController.navigate(AppRoute.PostDetails(id)) },
                            onOpenBookmarks = { navController.navigate(AppRoute.Bookmarks) }
                        )
                    }
                    composable<AppRoute.PostDetails> { entry ->
                        val args = entry.toRoute<AppRoute.PostDetails>()
                        val saved = entry.savedStateHandle
                        val reportId = saved.get<String>("report_success_id")
                        val reportStatus = saved.get<String>("report_success_status")
                        PostDetailsScreen(
                            postId = args.postId,
                            onBack = { navController.popBackStack() },
                            onEditPost = { id -> navController.navigate(AppRoute.CreatePost(id)) },
                            onOpenPlace = { placeId -> navController.navigate(AppRoute.PlaceDetails(placeId)) },
                            onOpenComments = { postId, placeId -> navController.navigate(AppRoute.Comments(postId, placeId)) },
                            onOpenReport = { postId, authorId -> navController.navigate(AppRoute.Report("POST", postId, authorId)) },
                            reportSuccessId = reportId,
                            reportSuccessStatus = reportStatus,
                            onConsumeReportSuccess = {
                                saved.remove<String>("report_success_id")
                                saved.remove<String>("report_success_status")
                            }
                        )
                    }
                    composable<AppRoute.PlaceDetails> { entry ->
                        val args = entry.toRoute<AppRoute.PlaceDetails>()
                        PlaceDetailsScreen(
                            placeId = args.placeId,
                            onBack = { navController.popBackStack() },
                            onOpenPost = { postId -> navController.navigate(AppRoute.PostDetails(postId)) },
                            onCreateStoryHere = { navController.navigate(AppRoute.CreatePost()) }
                        )
                    }
                    composable<AppRoute.Comments> { entry ->
                        val args = entry.toRoute<AppRoute.Comments>()
                        CommentsScreen(
                            postId = args.postId,
                            placeId = args.placeId,
                            onBack = { navController.popBackStack() },
                            onReportComment = { commentId, authorId -> navController.navigate(AppRoute.Report("COMMENT", commentId, authorId)) }
                        )
                    }
                    composable<AppRoute.Recommendations> {
                        RecommendationsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenInterests = { navController.navigate(AppRoute.Interests) },
                            onOpenPost = { postId -> navController.navigate(AppRoute.PostDetails(postId)) }
                        )
                    }
                    composable<AppRoute.Interests> {
                        InterestsScreen(onBack = { navController.popBackStack() })
                    }
                    composable<AppRoute.Settings> {
                        SettingsScreen(
                            onBack = { navController.popBackStack() },
                            onOpenEditProfile = { navController.navigate(AppRoute.EditProfile) },
                            onLoggedOut = {
                                navController.navigate(AppRoute.Profile) {
                                    popUpTo(AppRoute.Home)
                                }
                            }
                        )
                    }
                    composable<AppRoute.EditProfile> {
                        EditProfileScreen(onBack = { navController.popBackStack() })
                    }
                    composable<AppRoute.Report> { entry ->
                        val args = entry.toRoute<AppRoute.Report>()
                        ReportScreen(
                            targetType = args.targetType,
                            targetId = args.targetId,
                            targetAuthorId = args.targetAuthorId,
                            onBack = { navController.popBackStack() },
                            onReportSubmitted = { record ->
                                navController.previousBackStackEntry?.savedStateHandle?.set("report_success_id", record.id)
                                navController.previousBackStackEntry?.savedStateHandle?.set("report_success_status", record.status.name)
                                navController.popBackStack()
                            }
                        )
                    }
                }
            }
        }
    }
}
