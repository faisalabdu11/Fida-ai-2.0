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
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
import com.fida.carfix10.ui.theme.GoogleMapStyles
import com.fida.carfix10.ui.theme.LocalFidaPalette
import com.fida.carfix10.ui.theme.SpeedColorEngine
import com.fida.carfix10.ui.theme.hslToColor
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen in-app Google Maps navigation screen.
 * Renders official Google Maps SDK + real Routes/Places when MAPS_API_KEY is configured.
 * When no API key is present, honestly displays an API-key setup banner while keeping live
 * GPS coordinates, heading, accuracy, and real recorded GPS trail visible (zero fake maps).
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
    val scope = rememberCoroutineScope()
    val speedLight = SpeedColorEngine.evaluate(state.speedKmh)
    var searchText by remember { mutableStateOf(state.mapDestination) }

    val hasValidGps = state.lat != 0.0 || state.lon != 0.0
    val currentLatLng = remember(state.lat, state.lon) {
        if (hasValidGps) LatLng(state.lat, state.lon) else LatLng(24.7136, 46.6753)
    }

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

    val cameraState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(currentLatLng, if (hasValidGps) 15.5f else 5f)
    }
    var followUser by remember { mutableStateOf(true) }

    LaunchedEffect(state.lat, state.lon, state.bearing) {
        if (state.hasMapsApiKey && hasValidGps && followUser) {
            val targetPos = CameraPosition.Builder()
                .target(LatLng(state.lat, state.lon))
                .zoom(max(cameraState.position.zoom, 15.5f))
                .bearing(if (state.bearing >= 0f && state.speedKmh > 6.0) state.bearing else cameraState.position.bearing)
                .build()
            cameraState.animate(CameraUpdateFactory.newCameraPosition(targetPos), durationMs = 500)
        }
    }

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
        // Real Google Maps SDK layer when valid MAPS_API_KEY is configured
        if (state.hasMapsApiKey) {
            val mapType = when (state.mapLayerType) {
                MapLayerType.NORMAL -> MapType.NORMAL
                MapLayerType.SATELLITE -> MapType.SATELLITE
                MapLayerType.TERRAIN -> MapType.TERRAIN
            }
            val mapStyle = remember(state.config.nightMode, mapType) {
                if (state.config.nightMode && mapType == MapType.NORMAL) {
                    MapStyleOptions(GoogleMapStyles.DARK_AUTOMOTIVE_JSON)
                } else null
            }
            val mapProps = remember(mapType, state.permStatus.fineLocation, mapStyle) {
                MapProperties(
                    mapType = mapType,
                    isMyLocationEnabled = state.permStatus.fineLocation,
                    isTrafficEnabled = true,
                    isBuildingEnabled = true,
                    mapStyleOptions = mapStyle
                )
            }
            val uiSettings = remember {
                MapUiSettings(
                    compassEnabled = true,
                    myLocationButtonEnabled = false,
                    zoomControlsEnabled = false,
                    rotationGesturesEnabled = true,
                    tiltGesturesEnabled = true
                )
            }

            GoogleMap(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("google_map_view"),
                cameraPositionState = cameraState,
                properties = mapProps,
                uiSettings = uiSettings
            ) {
                // Recorded real GPS trail
                if (state.trailPoints.size >= 2) {
                    Polyline(
                        points = state.trailPoints.map { LatLng(it.lat, it.lon) },
                        color = speedLight.primaryColor.copy(alpha = 0.75f),
                        width = 9f
                    )
                }

                // Alternative routes (drawn behind active route)
                state.navRoutes.forEachIndexed { idx, route ->
                    if (idx != state.activeRouteIndex && route.polyline.size >= 2) {
                        Polyline(
                            points = route.polyline.map { LatLng(it.lat, it.lon) },
                            color = Color(0xAA64748B),
                            width = 10f,
                            clickable = true,
                            onClick = { onSelectRoute(idx) }
                        )
                    }
                }

                // Active Google Directions route
                if (activeRoute != null && activeRoute.polyline.size >= 2) {
                    Polyline(
                        points = activeRoute.polyline.map { LatLng(it.lat, it.lon) },
                        color = speedLight.primaryColor,
                        width = 14f
                    )
                    val destPt = activeRoute.polyline.last()
                    Marker(
                        state = MarkerState(position = LatLng(destPt.lat, destPt.lon)),
                        title = state.mapDestination.ifBlank { activeRoute.summary },
                        snippet = "${activeRoute.distanceText} · ${activeRoute.durationText}"
                    )
                }

                // Nearby Google Places markers
                state.nearbyPlaces.forEach { place ->
                    Marker(
                        state = MarkerState(position = LatLng(place.lat, place.lon)),
                        title = place.name,
                        snippet = place.address,
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE),
                        onInfoWindowClick = { onSearchDestination("${place.lat},${place.lon}") }
                    )
                }
            }
        } else {
            // Honest telemetry grid fallback when MAPS_API_KEY is missing (NO fake street map or fake routes)
            NoKeyTelemetryCanvas(state = state, speedColor = speedLight.primaryColor)
        }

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

            // Missing API key or authorization failure honest banner
            if (!state.hasMapsApiKey || state.mapsAuthFailed) {
                val bannerTitle = if (!state.hasMapsApiKey) str.mapKeyMissingTitle else str.mapAuthErrorTitle
                val bannerBody = if (!state.hasMapsApiKey) str.mapKeyMissingBody else str.mapAuthErrorBody
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (!state.hasMapsApiKey) Color(0xEB2A1C0A) else Color(0xEB350D14))
                        .border(1.dp, if (!state.hasMapsApiKey) palette.mid else palette.bad, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("map_key_status_banner"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = if (!state.hasMapsApiKey) palette.mid else palette.bad,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bannerTitle,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (!state.hasMapsApiKey) Color(0xFFFFE0A3) else Color(0xFFFFC1CC)
                        )
                        Text(
                            text = bannerBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!state.hasMapsApiKey) Color(0xE0F5E6CC) else Color(0xE0FFE0E6)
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
            if (state.hasMapsApiKey) {
                MapControlChip(
                    icon = Icons.Rounded.Layers,
                    label = layerLabel,
                    tint = speedLight.primaryColor,
                    onClick = onCycleMapLayer
                )
                MapControlIcon(Icons.Rounded.Add, "Zoom in") {
                    followUser = false
                    scope.launch { cameraState.animate(CameraUpdateFactory.zoomIn()) }
                }
                MapControlIcon(Icons.Rounded.Remove, "Zoom out") {
                    followUser = false
                    scope.launch { cameraState.animate(CameraUpdateFactory.zoomOut()) }
                }
                MapControlIcon(Icons.Rounded.MyLocation, "Current location", tint = if (followUser) speedLight.primaryColor else palette.textPrimary) {
                    followUser = true
                    if (hasValidGps) {
                        scope.launch { cameraState.animate(CameraUpdateFactory.newLatLngZoom(currentLatLng, 16f)) }
                    }
                }
                MapControlIcon(Icons.Rounded.Explore, "Reset north") {
                    scope.launch {
                        cameraState.animate(
                            CameraUpdateFactory.newCameraPosition(
                                CameraPosition.Builder(cameraState.position).bearing(0f).tilt(0f).build()
                            )
                        )
                    }
                }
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
private fun NoKeyTelemetryCanvas(state: DashboardUiState, speedColor: Color) {
    val infinite = rememberInfiniteTransition(label = "telemetry_arrow_rgb")
    val rgbHue by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "arrow_hue"
    )
    val arrowColor = if (state.speedKmh >= 120.0) speedColor else hslToColor(rgbHue, 1f, 0.62f)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val center = Offset(w / 2f, h / 2f)
        val minDim = min(w, h)

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF132244), Color(0xFF070B16)),
                center = center,
                radius = minDim * 0.85f
            )
        )

        val step = 56f
        val gridColor = Color(0x2296B4FF)
        var x = 0f
        while (x <= w) {
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.2f)
            x += step
        }
        var y = 0f
        while (y <= h) {
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.2f)
            y += step
        }

        // Static subtle reference circles (no spinning outer border)
        listOf(minDim * 0.16f, minDim * 0.30f, minDim * 0.43f).forEach { r ->
            drawCircle(Color(0x268FA3C4), radius = r, center = center, style = Stroke(width = 1.5f))
        }

        // Real GPS trail ONLY (no fabricated roads)
        var vehiclePos = center
        if (state.trailPoints.size >= 2) {
            val minLat = state.trailPoints.minOf { it.lat }
            val maxLat = state.trailPoints.maxOf { it.lat }
            val minLon = state.trailPoints.minOf { it.lon }
            val maxLon = state.trailPoints.maxOf { it.lon }
            val spanLat = max(0.0005, maxLat - minLat)
            val spanLon = max(0.0005, maxLon - minLon)
            val padX = w * 0.18f
            val padY = h * 0.24f
            val path = Path()
            state.trailPoints.forEachIndexed { idx, pt ->
                val px = padX + (((pt.lon - minLon) / spanLon).toFloat() * (w - padX * 2f))
                val py = padY + ((1f - ((pt.lat - minLat) / spanLat).toFloat()) * (h - padY * 2f))
                if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                if (idx == state.trailPoints.lastIndex) vehiclePos = Offset(px, py)
            }
            val rgbBrush = Brush.linearGradient(
                colors = listOf(
                    hslToColor(rgbHue, 1f, 0.62f),
                    hslToColor(rgbHue + 120f, 1f, 0.62f),
                    hslToColor(rgbHue + 240f, 1f, 0.62f)
                )
            )
            drawPath(path, brush = rgbBrush, style = Stroke(width = 16f, cap = StrokeCap.Round, join = StrokeJoin.Round), alpha = 0.28f)
            drawPath(path, brush = rgbBrush, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // Inner moving vehicle arrow in vivid RGB
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(arrowColor.copy(alpha = 0.55f), Color.Transparent),
                center = vehiclePos,
                radius = 52f
            ),
            radius = 52f,
            center = vehiclePos
        )
        val rotDeg = if (state.bearing >= 0f) state.bearing else 0f
        rotate(degrees = rotDeg, pivot = vehiclePos) {
            val arrow = Path().apply {
                moveTo(vehiclePos.x, vehiclePos.y - 26f)
                lineTo(vehiclePos.x + 18f, vehiclePos.y + 18f)
                lineTo(vehiclePos.x, vehiclePos.y + 10f)
                lineTo(vehiclePos.x - 18f, vehiclePos.y + 18f)
                close()
            }
            val arrowBrush = Brush.linearGradient(
                colors = listOf(arrowColor, hslToColor(rgbHue + 110f, 1f, 0.62f)),
                start = Offset(vehiclePos.x - 18f, vehiclePos.y + 18f),
                end = Offset(vehiclePos.x + 18f, vehiclePos.y - 26f)
            )
            drawPath(arrow, brush = arrowBrush)
            drawPath(arrow, color = Color.White, style = Stroke(width = 2.5f))
        }

        drawRoundRect(
            color = Color(0x3058D6FF),
            topLeft = Offset(1f, 1f),
            size = Size(w - 2f, h - 2f),
            cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
            style = Stroke(width = 1.dp.toPx())
        )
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
