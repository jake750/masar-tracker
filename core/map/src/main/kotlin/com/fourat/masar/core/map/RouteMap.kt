package com.fourat.masar.core.map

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
import org.maplibre.android.style.sources.GeoJsonOptions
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
 * @param speeds optional per-point speeds; when given the line is a slow→fast gradient.
 * @param interactive false for previews inside scrolling lists (no gestures).
 */
@Composable
fun RouteMap(
    points: List<LatLng>,
    modifier: Modifier = Modifier,
    cameraMode: CameraMode = CameraMode.FIT_ROUTE,
    speeds: List<Double>? = null,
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
            s.addSource(GeoJsonSource(SRC_ROUTE, GeoJsonOptions().withLineMetrics(true)))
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
                    PropertyFactory.lineColor(lineColor.toArgb()),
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
    LaunchedEffect(style, points, speeds) {
        val s = style ?: return@LaunchedEffect
        val m = map ?: return@LaunchedEffect
        val geo = points.map { Point.fromLngLat(it.longitude, it.latitude) }
        (s.getSource(SRC_ROUTE) as? GeoJsonSource)?.setGeoJson(
            if (geo.size >= 2) FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(geo))) else FeatureCollection.fromFeatures(emptyList()),
        )
        val ends = buildList {
            if (geo.isNotEmpty()) add(endFeature(geo.first(), slow.takeIf { cameraMode == CameraMode.FIT_ROUTE } ?: lineColor, 6.0))
            if (geo.size >= 2) add(endFeature(geo.last(), if (cameraMode == CameraMode.FOLLOW) lineColor else Color(0xFF15181A), if (cameraMode == CameraMode.FOLLOW) 8.0 else 6.0))
        }
        (s.getSource(SRC_ENDS) as? GeoJsonSource)?.setGeoJson(FeatureCollection.fromFeatures(ends))
        val line = s.getLayer(LAYER_LINE)
        if (speeds != null && speeds.size == points.size && points.size >= 2) {
            line?.setProperties(PropertyFactory.lineGradient(paceGradient(points, speeds, slow, lineColor)))
        }
        when {
            points.isEmpty() && fallbackCenter != null ->
                m.cameraPosition = CameraPosition.Builder().target(MlLatLng(fallbackCenter.latitude, fallbackCenter.longitude)).zoom(15.5).build()
            points.isEmpty() -> Unit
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
    AndroidView(factory = { mapView }, modifier = modifier)
}

private fun endFeature(p: Point, color: Color, radius: Double) = Feature.fromGeometry(p).apply {
    addStringProperty("fill", String.format("#%06X", 0xFFFFFF and color.toArgb()))
    addNumberProperty("r", radius)
}

/** Builds a line-progress gradient from per-point speed: slow segments cool, fast ones Volt. */
private fun paceGradient(points: List<LatLng>, speeds: List<Double>, slow: Color, fast: Color): Expression {
    val cumulative = DoubleArray(points.size)
    for (i in 1 until points.size) {
        cumulative[i] = cumulative[i - 1] + com.fourat.masar.core.tracking.Geo.distance(points[i - 1].latitude, points[i - 1].longitude, points[i].latitude, points[i].longitude)
    }
    val total = cumulative.last().coerceAtLeast(1.0)
    val sorted = speeds.filter { it > 0.3 }.sorted()
    val lo = sorted.getOrElse((sorted.size * 0.1).toInt()) { 0.0 }
    val hi = sorted.getOrElse((sorted.size * 0.9).toInt()) { 1.0 }.coerceAtLeast(lo + 0.1)
    val stops = 24
    val exprStops = (0..stops).map { k ->
        val f = k / stops.toDouble()
        val target = f * total
        val idx = cumulative.indexOfFirst { it >= target }.let { if (it < 0) points.lastIndex else it }
        val window = speeds.subList((idx - 3).coerceAtLeast(0), (idx + 4).coerceAtMost(speeds.size)).average()
        val t = ((window - lo) / (hi - lo)).coerceIn(0.0, 1.0).toFloat()
        Expression.stop(f, Expression.color(lerp(slow, fast, t).toArgb()))
    }
    return Expression.interpolate(Expression.linear(), Expression.lineProgress(), *exprStops.toTypedArray())
}

private fun lerp(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f,
)
