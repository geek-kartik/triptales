package com.triptales.shared.core.maps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.triptales.shared.core.common.AppConfig
import com.triptales.shared.domain.models.GeoPoint
import com.triptales.shared.domain.models.Place
import com.triptales.shared.domain.models.Post
import kotlinx.serialization.json.jsonPrimitive
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.interaction.ClickResult
import org.maplibre.compose.interaction.MapInteractions
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.rememberMapState
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.spatialk.geojson.Position

data class MapMarkerItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val latitude: Double,
    val longitude: Double,
    val isPlace: Boolean = false
)

fun Post.toMapMarker(): MapMarkerItem = MapMarkerItem(
    id = id,
    title = title,
    subtitle = "$category • $locationName",
    latitude = latitude,
    longitude = longitude,
    isPlace = false
)

fun Place.toMapMarker(): MapMarkerItem = MapMarkerItem(
    id = id,
    title = name,
    subtitle = "$category • $address",
    latitude = latitude,
    longitude = longitude,
    isPlace = true
)

private fun buildGeoJsonString(items: List<MapMarkerItem>): String {
    val features = items.joinToString(",") { item ->
        val safeTitle = item.title.replace("\"", "'")
        """{"type":"Feature","properties":{"id":"${item.id}","title":"$safeTitle","kind":"${if (item.isPlace) "place" else "post"}"},"geometry":{"type":"Point","coordinates":[${item.longitude},${item.latitude}]}}"""
    }
    return """{"type":"FeatureCollection","features":[$features]}"""
}

@Composable
fun TripTalesMapView(
    center: GeoPoint,
    markers: List<MapMarkerItem>,
    config: AppConfig,
    modifier: Modifier = Modifier,
    zoom: Double = 11.5,
    selectedPin: GeoPoint? = null,
    onMarkerClick: ((MapMarkerItem) -> Unit)? = null,
    onMapClick: ((Double, Double) -> Unit)? = null
) {
    val postMarkers = remember(markers) { markers.filter { !it.isPlace } }
    val placeMarkers = remember(markers) { markers.filter { it.isPlace } }

    val mapState = rememberMapState(
        baseStyle = BaseStyle.Uri(config.mapStyleUrl),
        initialCameraPosition = CameraPosition(
            center = Position(longitude = center.longitude, latitude = center.latitude),
            zoom = zoom
        )
    ) {
        val postsSource = rememberGeoJsonSource(
            data = GeoJsonData.JsonString(buildGeoJsonString(postMarkers))
        )
        CircleLayer(
            id = "triptales-posts-layer",
            source = postsSource,
            radius = const(9.dp),
            color = const(Color(0xFFD95D39)),
            strokeWidth = const(2.dp),
            strokeColor = const(Color.White),
            hitPadding = 8.dp,
            onClick = { features ->
                val clickedId = features.firstOrNull()?.properties?.get("id")?.jsonPrimitive?.content
                val match = postMarkers.firstOrNull { it.id == clickedId }
                if (match != null && onMarkerClick != null) {
                    onMarkerClick(match)
                    ClickResult.Consume
                } else {
                    ClickResult.Pass
                }
            }
        )

        val placesSource = rememberGeoJsonSource(
            data = GeoJsonData.JsonString(buildGeoJsonString(placeMarkers))
        )
        CircleLayer(
            id = "triptales-places-layer",
            source = placesSource,
            radius = const(8.dp),
            color = const(Color(0xFF1E6F5C)),
            strokeWidth = const(2.dp),
            strokeColor = const(Color.White),
            hitPadding = 8.dp,
            onClick = { features ->
                val clickedId = features.firstOrNull()?.properties?.get("id")?.jsonPrimitive?.content
                val match = placeMarkers.firstOrNull { it.id == clickedId }
                if (match != null && onMarkerClick != null) {
                    onMarkerClick(match)
                    ClickResult.Consume
                } else {
                    ClickResult.Pass
                }
            }
        )

        if (selectedPin != null) {
            val pinGeoJson = buildGeoJsonString(
                listOf(MapMarkerItem("selected-pin", "Selected", "", selectedPin.latitude, selectedPin.longitude))
            )
            val pinSource = rememberGeoJsonSource(data = GeoJsonData.JsonString(pinGeoJson))
            CircleLayer(
                id = "triptales-selected-pin",
                source = pinSource,
                radius = const(11.dp),
                color = const(Color(0xFF2563EB)),
                strokeWidth = const(3.dp),
                strokeColor = const(Color.White)
            )
        }
    }

    val interactions = remember(onMapClick) {
        MapInteractions {
            if (onMapClick != null) {
                callbacks {
                    click {
                        onEvent { event ->
                            event.position?.let { pos ->
                                onMapClick(pos.latitude, pos.longitude)
                                ClickResult.Consume
                            } ?: ClickResult.Pass
                        }
                    }
                }
            }
        }
    }

    Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        MaplibreMap(
            modifier = Modifier.fillMaxSize(),
            state = mapState,
            interactions = interactions
        )

        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp),
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
        ) {
            Text(
                text = config.mapAttribution,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}
