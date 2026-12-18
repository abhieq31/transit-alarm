package io.github.abhieq31.transitalarm.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.view.MotionEvent
import androidx.core.app.ActivityCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.abhieq31.transitalarm.BuildConfig
import io.github.abhieq31.transitalarm.data.Place
import io.github.abhieq31.transitalarm.data.PlaceSearch
import io.github.abhieq31.transitalarm.util.Permissions
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.util.Locale

private val OsmHttpsTileSource = XYTileSource(
    "OSM-HTTPS",
    0,
    19,
    256,
    ".png",
    arrayOf("https://tile.openstreetmap.org/"),
    "© OpenStreetMap contributors",
)

@Composable
fun MapPicker(
    latitude: Double,
    longitude: Double,
    radiusMeters: Int,
    onLocationSelected: (lat: Double, lon: Double, placeName: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val userAgent = remember { "TransitAlarm/${BuildConfig.VERSION_NAME} (+https://github.com/abhieq31/transit-alarm)" }

    val latestLat by rememberUpdatedState(latitude)
    val latestLon by rememberUpdatedState(longitude)
    val latestOnSelect by rememberUpdatedState(onLocationSelected)

    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var locating by remember { mutableStateOf(false) }

    fun centerMap(lat: Double, lon: Double, zoom: Double? = null) {
        mapViewRef?.let { mv ->
            if (zoom != null) mv.controller.setZoom(zoom)
            mv.controller.animateTo(GeoPoint(lat, lon))
        }
    }

    fun selectTap(lat: Double, lon: Double) {
        val fallback = String.format(Locale.US, "%.5f, %.5f", lat, lon)
        latestOnSelect(lat, lon, fallback)
        scope.launch {
            val resolved = PlaceSearch.reverse(lat, lon, userAgent)
            if (!resolved.isNullOrBlank() && latestLat == lat && latestLon == lon) {
                latestOnSelect(lat, lon, resolved)
            }
        }
    }

    fun moveToCurrentLocation() {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val lm = context.getSystemService(LocationManager::class.java)
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { it in lm.allProviders }

        val bestLast: Location? = providers.mapNotNull { p ->
            try {
                lm.getLastKnownLocation(p)
            } catch (_: SecurityException) {
                null
            }
        }.maxByOrNull { it.time }

        if (bestLast != null && System.currentTimeMillis() - bestLast.time < 120_000L) {
            centerMap(bestLast.latitude, bestLast.longitude, 15.5)
            selectTap(bestLast.latitude, bestLast.longitude)
            return
        }

        val provider = providers.firstOrNull() ?: return
        locating = true
        try {
            LocationManagerCompat.getCurrentLocation(
                lm,
                provider,
                null as android.os.CancellationSignal?,
                ContextCompat.getMainExecutor(context),
            ) { loc ->
                locating = false
                if (loc != null) {
                    centerMap(loc.latitude, loc.longitude, 15.5)
                    selectTap(loc.latitude, loc.longitude)
                } else if (bestLast != null) {
                    centerMap(bestLast.latitude, bestLast.longitude, 15.5)
                    selectTap(bestLast.latitude, bestLast.longitude)
                }
            }
        } catch (_: SecurityException) {
            locating = false
        } catch (_: Exception) {
            locating = false
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) moveToCurrentLocation()
    }

    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        focusManager.clearFocus()
        searchError = null
        searching = true
        scope.launch {
            try {
                val found = PlaceSearch.search(q, latestLat, latestLon, userAgent)
                results = found
                if (found.isEmpty()) {
                    searchError = "No places found for \"$q\""
                } else if (found.size == 1 && PlaceSearch.parseCoordinates(q) != null) {
                    val only = found.first()
                    results = emptyList()
                    centerMap(only.latitude, only.longitude, 15.5)
                    latestOnSelect(only.latitude, only.longitude, only.name)
                }
            } catch (e: Exception) {
                searchError = "Search failed: check internet or enter lat, lon"
            } finally {
                searching = false
            }
        }
    }

    DisposableEffect(lifecycleOwner, mapViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapViewRef?.onDetach()
        }
    }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                searchError = null
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("Search stop, area, or lat, lon") },
            placeholder = { Text("e.g. Silk Board, Bengaluru") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { runSearch() }),
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = {
                            query = ""
                            results = emptyList()
                            searchError = null
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                    if (searching) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(onClick = ::runSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    }
                }
            },
        )

        if (searchError != null) {
            Text(
                text = searchError!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (results.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                Column {
                    results.forEachIndexed { idx, place ->
                        if (idx > 0) HorizontalDivider()
                        Text(
                            text = place.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    results = emptyList()
                                    centerMap(place.latitude, place.longitude, 15.5)
                                    latestOnSelect(place.latitude, place.longitude, place.name)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(OsmHttpsTileSource)
                        setMultiTouchControls(true)
                        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                        controller.setZoom(15.0)
                        controller.setCenter(GeoPoint(latestLat, latestLon))

                        // Prevent vertical ScrollView/Column from stealing map drag gestures.
                        @SuppressLint("ClickableViewAccessibility")
                        setOnTouchListener { v, event ->
                            when (event.actionMasked) {
                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                            }
                            false
                        }

                        val circle = Polygon(this).apply {
                            fillPaint.color = android.graphics.Color.argb(48, 0, 105, 92)
                            outlinePaint.color = android.graphics.Color.rgb(0, 105, 92)
                            outlinePaint.strokeWidth = 4f
                            setInfoWindow(null)
                        }
                        val marker = Marker(this).apply {
                            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                            setInfoWindow(null)
                        }
                        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                                results = emptyList()
                                selectTap(p.latitude, p.longitude)
                                return true
                            }

                            override fun longPressHelper(p: GeoPoint): Boolean = false
                        })

                        overlays.add(eventsOverlay)
                        overlays.add(circle)
                        overlays.add(marker)
                        tag = Pair(circle, marker)
                        mapViewRef = this
                    }
                },
                update = { mv ->
                    val pt = GeoPoint(latitude, longitude)
                    @Suppress("UNCHECKED_CAST")
                    val pair = mv.tag as? Pair<Polygon, Marker>
                    pair?.let { (circle, marker) ->
                        circle.points = Polygon.pointsAsCircle(pt, radiusMeters.toDouble())
                        marker.position = pt
                    }
                    mv.invalidate()
                },
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.End,
            ) {
                FilledTonalIconButton(
                    onClick = {
                        if (Permissions.hasPreciseLocation(context)) {
                            moveToCurrentLocation()
                        } else {
                            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    },
                    modifier = Modifier.size(40.dp),
                ) {
                    if (locating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.LocationOn, contentDescription = "Use my location")
                    }
                }
                FilledTonalIconButton(
                    onClick = { mapViewRef?.controller?.zoomIn() },
                    modifier = Modifier.size(36.dp),
                ) {
                    Text("+", style = MaterialTheme.typography.titleMedium)
                }
                FilledTonalIconButton(
                    onClick = { mapViewRef?.controller?.zoomOut() },
                    modifier = Modifier.size(36.dp),
                ) {
                    Text("−", style = MaterialTheme.typography.titleMedium)
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            ) {
                Text(
                    text = "© OpenStreetMap",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        Text(
            text = "Tap the map to drop or move the stop pin",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
