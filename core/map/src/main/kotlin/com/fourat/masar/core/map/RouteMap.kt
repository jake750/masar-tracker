package com.fourat.masar.core.map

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.fourat.masar.core.designsystem.component.CircleIconButton
import com.fourat.masar.core.designsystem.theme.MasarMotion
import com.fourat.masar.core.designsystem.R as DsR
import android.content.Context
import android.graphics.Color as AColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.LatLng
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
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
import org.maplibre.android.geometry.LatLng as MlLatLng

/**
 * Free vector maps: MapLibre with OpenFreeMap tiles (OpenStreetMap data, no API key, no billing).
 * The route is drawn as a dark casing under a bright line so it reads on light and dark tiles;
 * after a workout the line can be coloured by pace along its length.
 */
object MapStyles {
    const val LIGHT = "https://tiles.openfreemap.org/styles/liberty"
    const val DARK = "https://tiles.openfreemap.org/styles/dark"
}

enum class CameraMode { FIT_ROUTE, FOLLOW }

private const val SRC_ROUTE = "masar-route"
private const val SRC_ENDS = "masar-ends"
private const val LAYER_CASING = "masar-route-casing"
private const val LAYER_LINE = "masar-route-line"
private const val LAYER_ENDS = "masar-ends"

private fun ensureMapLibre(context: Context) {
    MapLibre.getInstance(context.applicationContext)
}

/**
 * @param speeds optional per-point speeds; when given the line is coloured slow→fast.
 * @param segments optional per-point segment ids: the line breaks between segments (pauses,
 *   GPS outages) instead of drawing a straight line across the gap.
 * @param interactive false for previews inside scrolling lists (no gestures).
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
    remember { ensureMapLibre(context) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    // FOLLOW keeps the runner centred until they pan the map themselves; then it stays where
    // they put it and a button brings the camera back.
    var following by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapView(context).apply {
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
                    if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) following = false
                }
                map = m
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onPause(); mapView.onStop(); mapView.onDestroy()
        }
    }
    LaunchedEffect(map, dark) {
        val m = map ?: return@LaunchedEffect
        style = null
        m.setStyle(Style.Builder().fromUri(if (dark) MapStyles.DARK else MapStyles.LIGHT)) { s ->
            s.addSource(GeoJsonSource(SRC_ROUTE))
            s.addSource(GeoJsonSource(SRC_ENDS))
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
            style = s
        }
    }
    LaunchedEffect(style, points, speeds, segments) {
        val s = style ?: return@LaunchedEffect
        val geo = points.map { Point.fromLngLat(it.longitude, it.latitude) }
        val pieces = routePieces(points, segments, speeds)
        (s.getSource(SRC_ROUTE) as? GeoJsonSource)?.setGeoJson(
            FeatureCollection.fromFeatures(
                pieces.map { p ->
                    Feature.fromGeometry(LineString.fromLngLats(geo.subList(p.from, p.to + 1))).apply {
                        addStringProperty("color", hex(if (p.speedFraction == null) lineColor else lerp(slow, lineColor, p.speedFraction)))
                    }
                },
            ),
        )
        val ends = buildList {
            if (geo.isNotEmpty()) add(endFeature(geo.first(), slow.takeIf { cameraMode == CameraMode.FIT_ROUTE } ?: lineColor, 6.0))
            if (geo.size >= 2) add(endFeature(geo.last(), if (cameraMode == CameraMode.FOLLOW) lineColor else Color(0xFF15181A), if (cameraMode == CameraMode.FOLLOW) 8.0 else 6.0))
        }
        (s.getSource(SRC_ENDS) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(ends))
    }
    LaunchedEffect(map, points, following) {
        val m = map ?: return@LaunchedEffect
        when {
            points.isEmpty() && fallbackCenter != null ->
                m.cameraPosition = CameraPosition.Builder().target(MlLatLng(fallbackCenter.latitude, fallbackCenter.longitude)).zoom(15.5).build()
            points.isEmpty() -> Unit
            cameraMode == CameraMode.FOLLOW && !following -> Unit
            cameraMode == CameraMode.FOLLOW || points.size < 2 -> {
                val last = points.last()
                m.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(MlLatLng(last.latitude, last.longitude)).zoom(16.2).build()), 600)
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
            CircleIconButton(Icons.Rounded.MyLocation, stringResource(DsR.string.map_recenter), { following = true })
        }
    }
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
