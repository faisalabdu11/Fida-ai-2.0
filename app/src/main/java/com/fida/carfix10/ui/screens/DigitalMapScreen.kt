package com.fida.carfix10.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fida.carfix10.data.AppStrings
import com.fida.carfix10.data.DashboardUiState
import com.fida.carfix10.data.MapLayerType
import com.fida.carfix10.data.NearbyPlace
import com.fida.carfix10.ui.components.OsmMapView
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.SpeedColorEngine
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.views.MapView
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Full-screen in-app OpenStreetMap (osmdroid) navigation screen.
 * 100% free & zero API key: live street/satellite/terrain tiles, Nominatim geocoding,
 * OSRM driving routes with turn-by-turn guidance, and Overpass nearby places.
 */
@Composable
fun DigitalMapScreen(
    state: DashboardUiState,
    onBack: () -> Unit,
    onLimitClick: () -> Unit,
    onClearTrail: () -> Unit,
    onSearchDestination: (String) -> Unit,
    onStopNavigation: () -> Unit,
    onSelectRoute: (Int) -> Unit,
    onCycleMapLayer: () -> Unit,
    onSearchNearby: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val palette = LocalFidaPalette.current
    val str = AppStrings.get(state.config.lang)
    val focusManager = LocalFocusManager.current
    val speedLight = SpeedColorEngine.evaluate(state.speedKmh)
    var searchText by remember { mutableStateOf(state.mapDestination) }
    var osmMapView by remember { mutableStateOf<MapView?>(null) }

    val hasValidGps = state.lat != 0.0 || state.lon != 0.0
    val displayLat = if (hasValidGps) state.lat else 24.7136
    val displayLon = if (hasValidGps) state.lon else 46.6753

    val headingDir = if (state.bearing >= 0f) {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        "${dirs[((state.bearing / 45f).roundToInt()) % 8]} ${state.bearing.roundToInt()}°"
    } else "--"
    val accText = if (state.accuracyMeters >= 0f) "${state.accuracyMeters.roundToInt()} m" else "--"
    val remText = if (state.distanceRemainingMeters > 0) {
        if (state.distanceRemainingMeters >= 1000) {
            String.format(Locale.US, "%.1f km", state.distanceRemainingMeters / 1000.0)
        } else {
            "${state.distanceRemainingMeters} m"
        }
    } else "--"

    val activeRoute = state.navRoutes.getOrNull(state.activeRouteIndex)
    val categories = remember(str) {
        listOf(
            Triple("gas_station", str.placePetrol, "petrol station"),
            Triple("hospital", str.placeHospital, "hospital"),
            Triple("restaurant", str.placeRestaurant, "restaurant"),
            Triple("lodging", str.placeHotel, "hotel"),
            Triple("parking", str.placeParking, "parking"),
            Triple("shopping_mall", str.placeMall, "mall"),
            Triple("atm", str.placeAtm, "atm"),
            Triple("mosque", str.placeMosque, "mosque")
        )
    }

    val layerLabel = when (state.mapLayerType) {
        MapLayerType.NORMAL -> str.mapLayerNormal
        MapLayerType.SATELLITE -> str.mapLayerSatellite
        MapLayerType.TERRAIN -> str.mapLayerTerrain
    }

    var followUser by remember { mutableStateOf(true) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070B16))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(8.dp)
            .clip(RoundedCornerShape(20.dp))
            .border(1.5.dp, palette.borderSoft, RoundedCornerShape(20.dp))
            .testTag("digital_map_screen")
    ) {
        OsmMapView(
            centerLat = displayLat,
            centerLon = displayLon,
            zoomLevel = if (hasValidGps) 15.5 else 5.0,
            bearing = if (state.bearing >= 0f && state.speedKmh > 6.0) state.bearing else -1f,
            nightMode = state.config.nightMode,
            mapLayerType = state.mapLayerType,
            interactive = true,
            followUser = hasValidGps && followUser,
            trailPoints = state.trailPoints,
            navRoutes = state.navRoutes,
            activeRouteIndex = state.activeRouteIndex,
            routeColor = speedLight.primaryColor,
            destinationLabel = state.mapDestination,
            nearbyPlaces = state.nearbyPlaces,
            onPlaceClick = { place ->
                searchText = place.name
                onSearchDestination("${place.lat},${place.lon}")
            },
            onMapViewReady = { mv -> osmMapView = mv },
            modifier = Modifier
                .fillMaxSize()
                .testTag("osm_map_view")
        )

        // Top HUD: Back, Search Bar, Layer, Speed Limit
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.glassDark)
                        .border(1.dp, speedLight.primaryColor.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .clickable(onClick = onBack)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("map_back_button"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = str.mapBack,
                        tint = palette.textPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Destination search input
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.glassDark)
                        .border(1.dp, palette.borderSoft, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = speedLight.primaryColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchText.isEmpty()) {
                            Text(
                                text = str.mapSearchHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                            cursorBrush = SolidColor(speedLight.primaryColor),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                if (searchText.isNotBlank()) {
                                    focusManager.clearFocus()
                                    onSearchDestination(searchText.trim())
                                }
                            }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("map_search_input")
                        )
                    }
                    if (state.navLoading) {
                        CircularProgressIndicator(
                            color = speedLight.primaryColor,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else if (searchText.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(speedLight.primaryColor.copy(alpha = 0.22f))
                                .clickable {
                                    focusManager.clearFocus()
                                    onSearchDestination(searchText.trim())
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                .testTag("map_go_button")
                        ) {
                            Text(
                                text = str.mapGo,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = speedLight.primaryColor
                            )
                        }
                    }
                }

                if (activeRoute != null) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xD93B0A16))
                            .border(1.dp, palette.bad, RoundedCornerShape(12.dp))
                            .clickable(onClick = {
                                searchText = ""
                                onStopNavigation()
                            })
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("map_stop_nav_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = str.mapStopNav, tint = palette.bad, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(str.mapStopNav, style = MaterialTheme.typography.labelMedium, color = Color.White)
                    }
                }

                // Speed limit sign
                val hasLimit = state.effectiveLimitKmh > 0
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (hasLimit) Color.White else Color(0x28FFFFFF))
                        .border(3.5.dp, if (hasLimit) palette.signRed else Color(0x45FFFFFF), CircleShape)
                        .clickable(onClick = onLimitClick),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (hasLimit) state.effectiveLimitKmh.toString() else "--",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (hasLimit) Color(0xFF111111) else palette.textMuted
                    )
                }
            }

            // Active turn-by-turn instruction banner
            if (activeRoute != null && state.nextInstruction.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xEB0E1E3B))
                        .border(1.dp, speedLight.primaryColor.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.nextInstruction,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (activeRoute.summary.isNotBlank()) {
                            Text(
                                text = activeRoute.summary,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                    if (state.nextTurnDistanceText.isNotBlank()) {
                        Text(
                            text = state.nextTurnDistanceText,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = speedLight.primaryColor
                        )
                    }
                }
            }

            // Nearby places category chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { (type, label, _) ->
                    val selected = state.activePlaceCategory == type
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) speedLight.primaryColor.copy(alpha = 0.25f) else palette.glassDark)
                            .border(
                                1.dp,
                                if (selected) speedLight.primaryColor else palette.borderSoft,
                                RoundedCornerShape(50)
                            )
                            .clickable { onSearchNearby(type, label) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) speedLight.primaryColor else palette.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }

            // Live status or error message
            if (state.navStatus.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.glassDark)
                        .border(1.dp, palette.mid.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = state.navStatus,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFFFE0A3)
                    )
                }
            }
        }

        // Right-side map controls: Layers, Recenter, Compass, Zoom +, Zoom -, Clear trail
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.End
        ) {
            MapControlChip(
                icon = Icons.Rounded.Layers,
                label = layerLabel,
                tint = speedLight.primaryColor,
                onClick = onCycleMapLayer
            )
            MapControlIcon(Icons.Rounded.Add, "Zoom in") {
                followUser = false
                osmMapView?.controller?.zoomIn()
            }
            MapControlIcon(Icons.Rounded.Remove, "Zoom out") {
                followUser = false
                osmMapView?.controller?.zoomOut()
            }
            MapControlIcon(
                Icons.Rounded.MyLocation,
                "Current location",
                tint = if (followUser) speedLight.primaryColor else palette.textPrimary
            ) {
                followUser = true
                if (hasValidGps) {
                    osmMapView?.controller?.animateTo(OsmGeoPoint(displayLat, displayLon))
                    osmMapView?.controller?.setZoom(16.0)
                }
            }
            MapControlIcon(Icons.Rounded.Explore, "Reset north") {
                osmMapView?.mapOrientation = 0f
                osmMapView?.invalidate()
            }
            if (state.trailPoints.isNotEmpty()) {
                MapControlIcon(Icons.Rounded.DeleteOutline, str.mapClearTrail, onClick = onClearTrail)
            }
        }

        // Bottom container: Nearby places results + Alternative routes + Telemetry HUD
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.nearbyPlaces.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.nearbyPlaces.take(8).forEach { place ->
                        PlaceCard(
                            place = place,
                            accent = speedLight.primaryColor,
                            onClick = {
                                searchText = place.name
                                onSearchDestination("${place.lat},${place.lon}")
                            }
                        )
                    }
                }
            }

            if (state.navRoutes.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    state.navRoutes.forEachIndexed { idx, route ->
                        val active = idx == state.activeRouteIndex
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) speedLight.primaryColor.copy(alpha = 0.25f) else palette.glassDark)
                                .border(1.dp, if (active) speedLight.primaryColor else palette.borderSoft, RoundedCornerShape(10.dp))
                                .clickable { onSelectRoute(idx) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${str.mapAltRoutes} ${idx + 1}: ${route.distanceText} · ${route.durationText}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) speedLight.primaryColor else palette.textPrimary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.glassDark)
                    .border(1.dp, speedLight.primaryColor.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MapStatChip(str.unitKmh, state.speedKmh.roundToInt().toString(), speedLight.primaryColor)
                MapStatChip(str.mapRemaining, if (activeRoute != null) remText else "--", palette.textPrimary)
                MapStatChip(str.mapEta, if (activeRoute != null) state.remainingEtaText.ifBlank { activeRoute.etaText } else "--", palette.accent1)
                MapStatChip(str.mapHeading, headingDir, palette.textPrimary)
                MapStatChip(str.mapAccuracy, accText, palette.textMuted)
            }
        }
    }
}

@Composable
private fun MapControlIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    val palette = LocalFidaPalette.current
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(palette.glassDark)
            .border(1.dp, palette.borderSoft, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun MapControlChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    val palette = LocalFidaPalette.current
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(50))
            .background(palette.glassDark)
            .border(1.dp, tint.copy(alpha = 0.6f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
    }
}

@Composable
private fun PlaceCard(place: NearbyPlace, accent: Color, onClick: () -> Unit) {
    val palette = LocalFidaPalette.current
    val distStr = if (place.distanceMeters >= 1000) {
        String.format(Locale.US, "%.1f km", place.distanceMeters / 1000.0)
    } else "${place.distanceMeters} m"

    Column(
        modifier = Modifier
            .widthIn(min = 140.dp, max = 210.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.glassDark)
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = place.name,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "$distStr · ${place.address}",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MapStatChip(label: String, value: String, accent: Color) {
    val palette = LocalFidaPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = palette.textMuted)
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
            color = accent
        )
    }
}
