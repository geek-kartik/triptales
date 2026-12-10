package com.triptales.shared.features.search

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.triptales.shared.core.common.DistanceCalculator
import com.triptales.shared.core.designsystem.*
import com.triptales.shared.core.maps.TripTalesMapView
import com.triptales.shared.core.maps.toMapMarker
import com.triptales.shared.domain.models.InterestCatalog
import com.triptales.shared.domain.models.Place
import kotlinx.coroutines.delay
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreScreen(
    onOpenPlace: (String) -> Unit,
    onOpenPost: (String) -> Unit,
    viewModel: ExploreViewModel = koinViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())

    val searchHints = remember { listOf("places", "stories", "categories") }
    var hintIndex by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2500)
            hintIndex = (hintIndex + 1) % searchHints.size
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = {
                    Text("Explore", fontWeight = FontWeight.Bold)
                },
                actions = {
                    ConnectivityStatusDot(
                        isOnline = !state.isDemoSource,
                        statusMessage = if (state.isDemoSource) "OSM / Local Demo discovery active — using cached/seeded data" else "Connected to discovery providers"
                    )
                    IconButton(onClick = viewModel::toggleMapView) {
                        Icon(
                            imageVector = if (state.isMapView) Icons.AutoMirrored.Filled.List else Icons.Filled.Map,
                            contentDescription = if (state.isMapView) "List view" else "Map view"
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {

        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.query.isEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Search ",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                AnimatedContent(
                                    targetState = searchHints[hintIndex],
                                    transitionSpec = {
                                        (slideInVertically { it } + fadeIn()) togetherWith
                                            (slideOutVertically { -it } + fadeOut())
                                    },
                                    label = "searchHint"
                                ) { word ->
                                    Text(
                                        word,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.onQueryChange("") },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Filled.Clear,
                                contentDescription = "Clear search",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (state.searchHistory.isNotEmpty() && state.query.isBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent searches", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = viewModel::clearHistory) { Text("Clear") }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.searchHistory.forEach { term ->
                        AssistChip(
                            onClick = { viewModel.submitQuery(term) },
                            label = { Text(term) }
                        )
                    }
                }
            }

            CategoryChipRow(
                categories = InterestCatalog.allCategories,
                selectedCategory = state.selectedCategory,
                onSelect = viewModel::selectCategory
            )
        }

        Spacer(Modifier.height(8.dp))

        when {
            state.isLoading -> LoadingSkeletonList(count = 2)
            state.errorMessage != null -> ErrorRetryView(state.errorMessage!!, onRetry = viewModel::refresh)
            state.isMapView -> {
                val markers = state.places.map { it.toMapMarker() } + state.posts.map { it.toMapMarker() }
                TripTalesMapView(
                    center = state.currentLocation,
                    markers = markers,
                    config = viewModel.appConfig,
                    modifier = Modifier.fillMaxSize(),
                    onMarkerClick = { marker ->
                        if (marker.isPlace) onOpenPlace(marker.id) else onOpenPost(marker.id)
                    }
                )
            }
            state.places.isEmpty() && state.posts.isEmpty() -> {
                EmptyStateView(
                    title = "No matching places or stories",
                    subtitle = "Try another keyword or clear your category filter.",
                    actionLabel = "Reset",
                    onAction = {
                        viewModel.onQueryChange("")
                        viewModel.selectCategory(null)
                    }
                )
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.places.isNotEmpty()) {
                        item {
                            Text(
                                "Nearby & Matching Places",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(state.places, key = { it.id }) { place ->
                            PlaceCard(place = place, onClick = {
                                if (state.query.isNotBlank()) viewModel.submitQuery(state.query)
                                onOpenPlace(place.id)
                            })
                        }
                    }

                    if (state.posts.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Community Stories",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(state.posts, key = { it.id }) { post ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onOpenPost(post.id) },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(post.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${post.locationName} • ${post.category} • ${DistanceCalculator.formatKm(post.distanceKm)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
fun PlaceCard(place: Place, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (place.imageUrl.isNotBlank()) {
                AsyncImage(
                    model = place.imageUrl,
                    contentDescription = place.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(10.dp))
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(place.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    place.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(
                        DistanceCalculator.formatKm(place.distanceKm),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            RatingStars(rating = place.averageRating, reviewCount = place.reviewCount)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceDetailsScreen(
    placeId: String,
    onBack: () -> Unit,
    onOpenPost: (String) -> Unit,
    onCreateStoryHere: () -> Unit,
    viewModel: PlaceDetailsViewModel = koinViewModel()
) {
    LaunchedEffect(placeId) { viewModel.load(placeId) }
    val state by viewModel.uiState.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(state.place?.name ?: "Place Details") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        )

        when {
            state.isLoading -> LoadingSkeletonList(count = 1)
            state.errorMessage != null -> ErrorRetryView(state.errorMessage!!, onRetry = { viewModel.load(placeId) })
            state.place != null -> {
                val place = state.place!!
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (place.imageUrl.isNotBlank()) {
                        item {
                            AsyncImage(
                                model = place.imageUrl,
                                contentDescription = place.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                        }
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(place.category, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                RatingStars(place.averageRating, place.reviewCount)
                            }
                            Text(place.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(place.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(place.description, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(4.dp))
                            Button(onClick = onCreateStoryHere) {
                                Text("Share a story for this place")
                            }
                        }
                    }
                    item {
                        Text("Community Stories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    if (state.stories.isEmpty()) {
                        item {
                            EmptyStateView("No stories yet", "Be the first explorer to post a story here.")
                        }
                    } else {
                        items(state.stories, key = { it.id }) { post ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onOpenPost(post.id) },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(post.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text("by ${post.authorName}", style = MaterialTheme.typography.labelSmall)
                                    Text(post.story, style = MaterialTheme.typography.bodySmall, maxLines = 3)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
