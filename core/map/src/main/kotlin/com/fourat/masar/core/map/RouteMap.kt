package com.fourat.masar.core.map

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Color as AColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fourat.masar.core.designsystem.R as DsR
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.LatLng
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng as MlLatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * Free vector maps: MapLibre with OpenFreeMap tiles (OpenStreetMap data, no API key, no billing).
 * The route is drawn as a dark casing under a bright line so it reads on light and dark tiles;
 * after a workout the line can be coloured by pace along its length.
 */
object MapStyles {
    const val LIGHT = "https://tiles.openfreemap.org/styles/liberty"
    const val DARK = "https://tiles.openfreemap.org/styles/dark"
}

/** A plain background, shown until the streets have been downloaded once, so the route itself always shows. */
private fun offlineStyle(background: Int) =
    """{"version":8,"sources":{},"layers":[{"id":"background","type":"background","paint":{"background-color":"${hex(Color(background))}"}}]}"""

enum class CameraMode { FIT_ROUTE, FOLLOW }

/** Lets the screen that owns the map bring it back to the user, from a button of its own. */
@Stable
class RouteMapState {
    /** The camera stays on the user until they move the map themselves. */
    var following by mutableStateOf(true)
        internal set

    /** Counts the requests, so a second tap works even when the map already follows. */
    internal var requests by mutableIntStateOf(0)

    fun recenter() {
        following = true
        requests++
    }
}

@Composable
fun rememberRouteMapState() = remember { RouteMapState() }

private const val SRC_ROUTE = "masar-route"
private const val SRC_GAPS = "masar-gaps"
private const val SRC_ENDS = "masar-ends"
private const val LAYER_CASING = "masar-route-casing"
private const val LAYER_LINE = "masar-route-line"
private const val LAYER_GAPS = "masar-gaps-line"
private const val LAYER_GAPS_HALO = "masar-gaps-halo"
private const val LAYER_ENDS = "masar-ends"

/**
 * @param speeds optional per-point speeds; when given the line is coloured slow→fast.
 * @param segments optional per-point segment ids: between segments (pauses, GPS outages) the line
 *   is thin and dashed, because nobody knows the way that was really taken there.
 * @param interactive false for previews inside scrolling lists (no gestures).
 * @param fallbackCenter where the map waits while there is no route yet; without one it shows the
 *   whole world rather than a place the user is not in.
 * @param position the user's position now, drawn as a dot while there is no route yet.
 * @param bottomInset height covered by the screen's own panels: the user is centred above it.
 */
@Composable
fun RouteMap(
    points: List<LatLng>,
    modifier: Modifier = Modifier,
    cameraMode: CameraMode = CameraMode.FIT_ROUTE,
    speeds: List<Double>? = null,
    segments: List<Int>? = null,
    interactive: Boolean = true,
    edgePadding: Dp = 48.dp,
    bottomInset: Dp = 0.dp,
    fallbackCenter: LatLng? = null,
    position: LatLng? = null,
    state: RouteMapState = rememberRouteMapState(),
) {
    val context = LocalContext.current
    val c = MasarTheme.colors
    val dark = c.isDark
    val lineColor = c.accent
    val casing = c.routeCasing
    val slow = c.pace
    val density = LocalDensity.current
    val padPx = with(density) { edgePadding.roundToPx() }
    val bottomPx = with(density) { bottomInset.roundToPx() }
    remember { MapLibre.getInstance(context.applicationContext) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val styles = remember { MapStyleStore(File(context.applicationContext.filesDir, "map-styles")) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        // Until the first style is drawn MapLibre covers the map with a colour of its own, a light
        // one: in the dark theme every map opened with a flash.
        val options = MapLibreMapOptions.createFromAttributes(context).foregroundLoadColor(c.surfaceSunken.toArgb())
        MapView(context, options).apply {
            onCreate(null)
            getMapAsync { m ->
                m.uiSettings.apply {
                    isCompassEnabled = false
                    isLogoEnabled = false
                    isAttributionEnabled = true
                    isRotateGesturesEnabled = interactive
                    isScrollGesturesEnabled = interactive
                    isZoomGesturesEnabled = interactive
                    isTiltGesturesEnabled = false
                    isDoubleTapGesturesEnabled = interactive
                }
                m.addOnCameraMoveStartedListener { reason ->
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) state.following = false
                }
                map = m
            }
        }
    }
    DisposableEffect(lifecycle) {
        var started = false
        var resumed = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { mapView.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> { mapView.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> { mapView.onPause(); resumed = false }
                Lifecycle.Event.ON_STOP -> { mapView.onStop(); started = false }
                else -> Unit
            }
        }
        val memory = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = mapView.onLowMemory()
            override fun onTrimMemory(level: Int) { if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) mapView.onLowMemory() }
        }
        // Adding the observer replays every event up to the current state, so nothing else is needed here.
        lifecycle.addObserver(observer)
        context.registerComponentCallbacks(memory)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterComponentCallbacks(memory)
            if (resumed) mapView.onPause()
            if (started) mapView.onStop()
            mapView.onDestroy()
        }
    }
    LaunchedEffect(map, dark) {
        val m = map ?: return@LaunchedEffect
        fun show(json: String) {
            style = null
            m.setStyle(Style.Builder().fromJson(json)) { s ->
                addRouteLayers(s, casing, c.onBackground, c.background)
                style = s
            }
        }
        // Never wait for the internet before drawing: it can take minutes outdoors, or never come.
        val url = if (dark) MapStyles.DARK else MapStyles.LIGHT
        val stored = styles.stored(url)
        show(stored ?: offlineStyle(c.surfaceSunken.toArgb()))
        when {
            stored == null -> show(styles.fetch(url))
            styles.isOld(url) -> styles.tryFetch(url) // for next time; swapping now would flash
        }
    }
    LaunchedEffect(style, points, speeds, segments, position) {
        val s = style ?: return@LaunchedEffect
        // A long route is thousands of points: build the shapes off the main thread.
        val (route, gaps, ends) = withContext(Dispatchers.Default) {
            val geo = points.map { Point.fromLngLat(it.longitude, it.latitude) }
            val pieces = routePieces(points, segments, speeds).map { p ->
                Feature.fromGeometry(LineString.fromLngLats(geo.subList(p.from, p.to + 1))).apply {
                    addStringProperty("color", hex(if (p.speedFraction == null) lineColor else lerp(slow, lineColor, p.speedFraction)))
                }
            }
            val gaps = routeGaps(points, segments).map { i -> Feature.fromGeometry(LineString.fromLngLats(geo.subList(i, i + 2))) }
            val ends = buildList {
                if (geo.isEmpty() && position != null) add(endFeature(Point.fromLngLat(position.longitude, position.latitude), lineColor, 8.0))
                if (geo.isNotEmpty()) add(endFeature(geo.first(), slow.takeIf { cameraMode == CameraMode.FIT_ROUTE } ?: lineColor, 6.0))
                if (geo.size >= 2) add(endFeature(geo.last(), if (cameraMode == CameraMode.FOLLOW) lineColor else Color(0xFF15181A), if (cameraMode == CameraMode.FOLLOW) 8.0 else 6.0))
            }
            Triple(FeatureCollection.fromFeatures(pieces), FeatureCollection.fromFeatures(gaps), FeatureCollection.fromFeatures(ends))
        }
        if (!s.isFullyLoaded) return@LaunchedEffect
        (s.getSource(SRC_ROUTE) as? GeoJsonSource)?.setGeoJson(route)
        (s.getSource(SRC_GAPS) as? GeoJsonSource)?.setGeoJson(gaps)
        (s.getSource(SRC_ENDS) as? GeoJsonSource)?.setGeoJson(ends)
    }
    // Before there is a route the map waits at [fallbackCenter], and moves there when the first
    // position arrives, unless the user has already moved the map.
    val following = state.following
    val waitingAt = (position ?: fallbackCenter).takeIf { points.isEmpty() && following }
    LaunchedEffect(map, points, following, waitingAt, bottomPx, state.requests) {
        val m = map ?: return@LaunchedEffect
        when {
            waitingAt != null -> {
                val there = CameraUpdateFactory.newCameraPosition(above(waitingAt, 15.5, bottomPx))
                // A tap on the button is seen to do something; the first position is simply there.
                if (state.requests > 0) m.easeCamera(there, 600) else m.moveCamera(there)
            }
            // Nothing known, or no longer: the whole world, not the place that was shown before.
            points.isEmpty() -> if (following) m.moveCamera(CameraUpdateFactory.newCameraPosition(above(WORLD, 0.0, bottomPx)))
            cameraMode == CameraMode.FOLLOW && !following -> Unit
            cameraMode == CameraMode.FOLLOW || points.size < 2 -> {
                val last = points.last()
                m.easeCamera(CameraUpdateFactory.newCameraPosition(above(last, 16.2, if (cameraMode == CameraMode.FOLLOW) bottomPx else 0)), 600)
            }
            else -> {
                val b = LatLngBounds.Builder()
                points.forEach { b.include(MlLatLng(it.latitude, it.longitude)) }
                runCatching {
                    m.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), padPx, padPx, padPx, padPx + bottomPx))
                }
            }
        }
    }
    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        AnimatedVisibility(
            visible = cameraMode == CameraMode.FOLLOW && interactive && !following,
            enter = scaleIn(MasarMotion.bounce()) + fadeIn(),
            exit = scaleOut(MasarMotion.exit()) + fadeOut(MasarMotion.exit()),
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = bottomInset + 16.dp),
        ) {
            CircleIconButton(Icons.Rounded.MyLocation, stringResource(DsR.string.map_recenter), { state.recenter() })
        }
    }
}

private val WORLD = LatLng(20.0, 10.0)

/** Centred in the part of the map that is not covered by the panel at the bottom. */
private fun above(at: LatLng, zoom: Double, bottomPx: Int) = CameraPosition.Builder()
    .target(MlLatLng(at.latitude, at.longitude)).zoom(zoom).padding(0.0, 0.0, 0.0, bottomPx.toDouble()).build()

private fun addRouteLayers(s: Style, casing: Color, gapColor: Color, haloColor: Color) {
    s.addSource(GeoJsonSource(SRC_ROUTE))
    s.addSource(GeoJsonSource(SRC_GAPS))
    s.addSource(GeoJsonSource(SRC_ENDS))
    // A pale band under the dashes, so they stand out from roads and street names.
    s.addLayer(
        LineLayer(LAYER_GAPS_HALO, SRC_GAPS).withProperties(
            PropertyFactory.lineColor(haloColor.toArgb()),
            PropertyFactory.lineWidth(8f),
            PropertyFactory.lineOpacity(0.8f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        ),
    )
    s.addLayer(
        LineLayer(LAYER_GAPS, SRC_GAPS).withProperties(
            PropertyFactory.lineColor(gapColor.toArgb()),
            PropertyFactory.lineWidth(3f),
            PropertyFactory.lineOpacity(0.9f),
            PropertyFactory.lineDasharray(arrayOf(1.5f, 1.5f)),
        ),
    )
    s.addLayer(
        LineLayer(LAYER_CASING, SRC_ROUTE).withProperties(
            PropertyFactory.lineColor(casing.toArgb()),
            PropertyFactory.lineWidth(9f),
            PropertyFactory.lineOpacity(0.85f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    s.addLayer(
        LineLayer(LAYER_LINE, SRC_ROUTE).withProperties(
            PropertyFactory.lineColor(Expression.get("color")),
            PropertyFactory.lineWidth(5f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    s.addLayer(
        CircleLayer(LAYER_ENDS, SRC_ENDS).withProperties(
            PropertyFactory.circleRadius(Expression.get("r")),
            PropertyFactory.circleColor(Expression.get("fill")),
            PropertyFactory.circleStrokeColor(AColor.WHITE),
            PropertyFactory.circleStrokeWidth(2.5f),
        ),
    )
}

private fun endFeature(p: Point, color: Color, radius: Double) = Feature.fromGeometry(p).apply {
    addStringProperty("fill", hex(color))
    addNumberProperty("r", radius)
}

private fun hex(color: Color) = String.format("#%06X", 0xFFFFFF and color.toArgb())

private fun lerp(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f,
)
