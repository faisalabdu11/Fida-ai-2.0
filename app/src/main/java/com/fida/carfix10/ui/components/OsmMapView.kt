package com.fida.carfix10.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fida.carfix10.data.GeoPoint
import com.fida.carfix10.data.MapLayerType
import com.fida.carfix10.data.NavRoute
import com.fida.carfix10.data.NearbyPlace
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint as OsmGeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.io.File

/**
 * Lifecycle-safe Jetpack Compose wrapper for OpenStreetMap (osmdroid).
 * Works completely without API keys or billing, with dark automotive tile tinting,
 * Street/Satellite/Terrain layers, real GPS trail, OSRM routes, and nearby Overpass markers.
 */
@Composable
fun OsmMapView(
    centerLat: Double,
    centerLon: Double,
    zoomLevel: Double,
    bearing: Float,
    nightMode: Boolean,
    mapLayerType: MapLayerType,
    interactive: Boolean,
    followUser: Boolean,
    trailPoints: List<GeoPoint>,
    navRoutes: List<NavRoute>,
    activeRouteIndex: Int,
    routeColor: Color,
    destinationLabel: String,
    nearbyPlaces: List<NearbyPlace>,
    onPlaceClick: (NearbyPlace) -> Unit = {},
    onMapViewReady: (MapView) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val satelliteSource: OnlineTileSourceBase = remember {
        object : XYTileSource(
            "EsriWorldImagery",
            0,
            19,
            256,
            ".jpg",
            arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")
        ) {
            override fun getTileURLString(pMapTileIndex: Long): String {
                val z = MapTileIndex.getZoom(pMapTileIndex)
                val x = MapTileIndex.getX(pMapTileIndex)
                val y = MapTileIndex.getY(pMapTileIndex)
                return "$baseUrl$z/$y/$x"
            }
        }
    }

    // Automotive dark night color filter (inverts bright OSM street tiles to sleek dark cockpit navy)
    val darkFilter = remember {
        val invert = floatArrayOf(
            -0.88f, 0f, 0f, 0f, 218f,
            0f, -0.84f, 0f, 0f, 224f,
            0f, 0f, -0.70f, 0f, 238f,
            0f, 0f, 0f, 1f, 0f
        )
        ColorMatrixColorFilter(ColorMatrix(invert))
    }

    val mapView = remember {
        val cfg = Configuration.getInstance()
        cfg.userAgentValue = context.packageName
        val basePath = File(context.cacheDir, "osmdroid").apply { mkdirs() }
        cfg.osmdroidBasePath = basePath
        cfg.osmdroidTileCache = File(basePath, "tiles").apply { mkdirs() }

        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(interactive)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            isTilesScaledToDpi = true
            minZoomLevel = 3.0
            maxZoomLevel = 19.5
            controller.setZoom(zoomLevel)
            controller.setCenter(OsmGeoPoint(centerLat, centerLon))
        }
    }

    LaunchedEffect(mapView) {
        onMapViewReady(mapView)
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val obs = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            runCatching { mapView.onDetach() }
        }
    }

    LaunchedEffect(followUser, centerLat, centerLon, bearing, interactive) {
        if (followUser) {
            mapView.controller.animateTo(OsmGeoPoint(centerLat, centerLon))
            if (interactive && bearing >= 0f) {
                mapView.mapOrientation = -bearing
            } else if (!interactive && bearing >= 0f) {
                mapView.mapOrientation = -bearing
            }
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { mv ->
            val targetSource = when (mapLayerType) {
                MapLayerType.NORMAL -> TileSourceFactory.MAPNIK
                MapLayerType.SATELLITE -> satelliteSource
                MapLayerType.TERRAIN -> TileSourceFactory.OpenTopo
            }
            if (mv.tileProvider.tileSource.name() != targetSource.name()) {
                mv.setTileSource(targetSource)
            }
            mv.setMultiTouchControls(interactive)
            val applyDark = nightMode && mapLayerType == MapLayerType.NORMAL
            mv.overlayManager.tilesOverlay.setColorFilter(if (applyDark) darkFilter else null)

            // Rebuild lightweight vector overlays cleanly (tiles stay cached & untouched)
            mv.overlays.clear()

            // Real recorded GPS trail
            if (trailPoints.size >= 2) {
                val glow = Polyline(mv).apply {
                    setPoints(trailPoints.map { OsmGeoPoint(it.lat, it.lon) })
                    outlinePaint.color = routeColor.copy(alpha = 0.35f).toArgb()
                    outlinePaint.strokeWidth = 18f
                    outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                    outlinePaint.strokeJoin = android.graphics.Paint.Join.ROUND
                }
                val core = Polyline(mv).apply {
                    setPoints(trailPoints.map { OsmGeoPoint(it.lat, it.lon) })
                    outlinePaint.color = routeColor.toArgb()
                    outlinePaint.strokeWidth = 8f
                    outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                    outlinePaint.strokeJoin = android.graphics.Paint.Join.ROUND
                }
                mv.overlays.add(glow)
                mv.overlays.add(core)
            }

            // Alternative routes behind active route
            navRoutes.forEachIndexed { idx, route ->
                if (idx != activeRouteIndex && route.polyline.size >= 2) {
                    val altLine = Polyline(mv).apply {
                        setPoints(route.polyline.map { OsmGeoPoint(it.lat, it.lon) })
                        outlinePaint.color = Color(0xAA64748B).toArgb()
                        outlinePaint.strokeWidth = 10f
                        outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                    }
                    mv.overlays.add(altLine)
                }
            }

            // Active OSRM driving route
            val active = navRoutes.getOrNull(activeRouteIndex)
            if (active != null && active.polyline.size >= 2) {
                val activeGlow = Polyline(mv).apply {
                    setPoints(active.polyline.map { OsmGeoPoint(it.lat, it.lon) })
                    outlinePaint.color = routeColor.copy(alpha = 0.35f).toArgb()
                    outlinePaint.strokeWidth = 22f
                    outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                    outlinePaint.strokeJoin = android.graphics.Paint.Join.ROUND
                }
                val activeLine = Polyline(mv).apply {
                    setPoints(active.polyline.map { OsmGeoPoint(it.lat, it.lon) })
                    outlinePaint.color = routeColor.toArgb()
                    outlinePaint.strokeWidth = 11f
                    outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                    outlinePaint.strokeJoin = android.graphics.Paint.Join.ROUND
                }
                mv.overlays.add(activeGlow)
                mv.overlays.add(activeLine)

                if (interactive) {
                    val destPt = active.polyline.last()
                    val destMarker = Marker(mv).apply {
                        position = OsmGeoPoint(destPt.lat, destPt.lon)
                        title = destinationLabel.ifBlank { active.summary.ifBlank { "Destination" } }
                        snippet = "${active.distanceText} · ${active.durationText}"
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    }
                    mv.overlays.add(destMarker)
                }
            }

            // Nearby Overpass POI markers
            if (interactive) {
                nearbyPlaces.forEach { place ->
                    val m = Marker(mv).apply {
                        position = OsmGeoPoint(place.lat, place.lon)
                        title = place.name
                        snippet = place.address
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        setOnMarkerClickListener { marker, _ ->
                            marker.showInfoWindow()
                            onPlaceClick(place)
                            true
                        }
                    }
                    mv.overlays.add(m)
                }
            }

            mv.invalidate()
        }
    )
}
