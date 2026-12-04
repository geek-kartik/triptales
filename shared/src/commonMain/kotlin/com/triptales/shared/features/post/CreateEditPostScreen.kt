package com.triptales.shared.features.post

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.triptales.shared.core.designsystem.InteractiveStarSelector
import com.triptales.shared.core.maps.TripTalesMapView
import com.triptales.shared.core.storage.rememberImagePickerLauncher
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.InterestCatalog
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateEditPostScreen(
    editingPostId: String?,
    onPostSaved: (String) -> Unit,
    onCancel: () -> Unit,
    viewModel: CreatePostViewModel = koinViewModel()
) {
    LaunchedEffect(editingPostId) { viewModel.init(editingPostId) }
    val state by viewModel.uiState.collectAsState()
    var imageUrlField by remember { mutableStateOf("") }

    val pickImage = rememberImagePickerLauncher { picked ->
        viewModel.uploadPickedImage(picked)
    }

    LaunchedEffect(state.savedPostId) {
        state.savedPostId?.let(onPostSaved)
    }

    if (state.showPreview) {
        AlertDialog(
            onDismissRequest = { viewModel.togglePreview(false) },
            title = { Text(state.title.ifBlank { "Untitled Story" }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${state.category} • ${state.locationName.ifBlank { "No location" }} • ${state.rating}★")
                    Text(state.story.ifBlank { "No story written yet." })
                    Text("Coordinates: ${state.latitude}, ${state.longitude}", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.togglePreview(false) }) { Text("Close") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(if (state.editingPostId != null) "Edit Story" else "Share a Discovery") },
            actions = {
                IconButton(onClick = { viewModel.togglePreview(true) }) {
                    Icon(Icons.Filled.Visibility, contentDescription = "Preview")
                }
                if (state.editingPostId == null && (state.title.isNotBlank() || state.story.isNotBlank())) {
                    TextButton(onClick = viewModel::discardDraft) { Text("Clear Draft") }
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.hasRestoredDraft) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Draft restored from local cache.",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (state.validationErrors.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        state.validationErrors.forEach { err ->
                            Text("• $err", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                }
            }

            state.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::updateTitle,
                label = { Text("Story Title *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = state.story,
                onValueChange = viewModel::updateStory,
                label = { Text("Your Story *") },
                minLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Category", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InterestCatalog.allCategories.forEach { cat ->
                    FilterChip(
                        selected = state.category == cat,
                        onClick = { viewModel.updateCategory(cat) },
                        label = { Text(cat) }
                    )
                }
            }

            OutlinedTextField(
                value = state.tagsCsv,
                onValueChange = viewModel::updateTags,
                label = { Text("Tags (comma separated)") },
                placeholder = { Text("sunrise, coffee, viewpoint") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Your Rating", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            InteractiveStarSelector(
                rating = state.rating,
                onRatingSelected = viewModel::updateRating
            )

            HorizontalDivider()
            Text("Location (can be anywhere, even if not physically present)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)

            OutlinedTextField(
                value = state.geocodeQuery,
                onValueChange = viewModel::searchLocation,
                label = { Text("Search address or place (OSM/Demo geocoder)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            state.geocodeSuggestions.forEach { suggestion ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.applySuggestion(suggestion) },
                    tonalElevation = 2.dp,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(suggestion.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        Text("${suggestion.displayAddress} (${suggestion.source})", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            OutlinedTextField(
                value = state.locationName,
                onValueChange = viewModel::updateLocationName,
                label = { Text("Location Name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Pin: ${((state.latitude * 10000).toInt() / 10000.0)}, ${((state.longitude * 10000).toInt() / 10000.0)}",
                    style = MaterialTheme.typography.labelMedium
                )
                OutlinedButton(onClick = { viewModel.toggleMapPicker(!state.showMapPicker) }) {
                    Icon(Icons.Filled.Map, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.showMapPicker) "Hide Map" else "Pick on Map")
                }
            }

            if (state.showMapPicker) {
                Text("Tap anywhere on the map to move pin:", style = MaterialTheme.typography.labelSmall)
                TripTalesMapView(
                    center = GeoPoint(state.latitude, state.longitude),
                    markers = emptyList(),
                    config = viewModel.appConfig,
                    selectedPin = GeoPoint(state.latitude, state.longitude),
                    zoom = 12.5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    onMapClick = { lat, lng -> viewModel.setCoordinates(lat, lng) }
                )
            }

            HorizontalDivider()
            Text("Photos", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = pickImage,
                    enabled = !state.isUploadingImage
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.isUploadingImage) "Uploading..." else "Pick Gallery Photo")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = imageUrlField,
                    onValueChange = { imageUrlField = it },
                    label = { Text("Or paste image URL") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    viewModel.updateImageUrlInput(imageUrlField)
                    imageUrlField = ""
                }) { Text("Add") }
            }

            if (state.imageUrls.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    state.imageUrls.forEach { url ->
                        Box(modifier = Modifier.size(96.dp)) {
                            AsyncImage(
                                model = url,
                                contentDescription = "Selected photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
                            )
                            IconButton(
                                onClick = { viewModel.removeImageUrl(url) },
                                modifier = Modifier.align(Alignment.TopEnd).size(24.dp)
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove photo")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(
                    onClick = viewModel::submit,
                    enabled = !state.isSubmitting,
                    modifier = Modifier.weight(2f)
                ) {
                    Text(
                        if (state.isSubmitting) "Saving..."
                        else if (state.editingPostId != null) "Save Changes"
                        else "Publish Story"
                    )
                }
            }
        }
    }
}
