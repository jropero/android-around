package uk.co.ekult.around

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.hypot
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.textAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textField
import org.maplibre.android.style.layers.PropertyFactory.textFont
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point as GeoPoint

/** OpenStreetMap data, no key. Its server sees which area is looked at, not what was found there. */
private const val STYLE_URL = "https://tiles.openfreemap.org/styles/liberty"
private const val ZOOM = 15.5
/** In degrees, some 200 m: closer together they fit at [ZOOM]. */
private const val CLOSE = 0.002
private const val ABOUT_METRES = 150
private const val BLUE = "#0050EF"
private const val RED = "#E51400"

/** A place on the map. */
data class Mark(val key: Long, val label: String, val place: Place) {
    val text get() = if (place.about) "~$label" else label
}

/** [onTap]: for many marks, as small dots: it gets the keys of those under the finger, the nearest first. Where something was found; the one with the key [chosen] is red and in the middle. Without it, all are in view. The only part of the app that uses the internet. */
@Composable
fun PlacesMap(marks: List<Mark>, chosen: Long?, hidden: Boolean, about: String = "Where your phone heard it best: the thing itself can be tens of metres away.", onTap: ((List<Long>) -> Unit)? = null) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (hidden) return@Column Small("The map is hidden, because names are hidden.")
    if (marks.isEmpty()) return@Column Small("No position was known when it was heard, so there is no map.")
    var failed by remember { mutableStateOf(false) }
    Map(marks, chosen, Modifier.fillMaxWidth().height(if (onTap == null) 320.dp else 420.dp), onTap) { failed = it }
    if (failed) Small("The map could not be loaded. It needs the internet.", Metro.Strong)
    if (chosen != null && marks.none { it.key == chosen }) Small("The chosen scan has no position.")
    if (marks.any { it.place.about }) Small("~: GPS did not know it then. Worked out from the Wi-Fi around, which your own scans know from other times, or from where you were before and after. Within about $ABOUT_METRES m.")
    Small("$about Map © OpenStreetMap contributors, by OpenFreeMap.")
}

@SuppressLint("ClickableViewAccessibility") // the listener only claims the gesture
@Composable
private fun Map(marks: List<Mark>, chosen: Long?, modifier: Modifier, onTap: ((List<Long>) -> Unit)?, onFailed: (Boolean) -> Unit) {
    val context = LocalContext.current
    val view = remember {
        MapLibre.getInstance(context)
        // Texture mode: a surface would not scroll with the page.
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {
            onCreate(null)
            // Moving the map is not scrolling the page.
            setOnTouchListener { v, _ ->
                v.parent.requestDisallowInterceptTouchEvent(true)
                false
            }
        }
    }
    var ready by remember { mutableStateOf<Pair<MapLibreMap, Style>?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, view) {
        var started = false
        var resumed = false
        fun pause() {
            if (resumed) view.onPause()
            resumed = false
        }
        fun stop() {
            pause()
            if (started) view.onStop()
            started = false
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> { view.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> { view.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> pause()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        view.addOnDidFailLoadingMapListener { onFailed(true) }
        view.getMapAsync { map ->
            map.setStyle(STYLE_URL) { style ->
                addLayers(style, if (onTap == null) 13f else 7f)
                onFailed(false)
                ready = map to style
            }
        }
        onDispose {
            lifecycle.removeObserver(observer)
            ready = null
            stop()
            view.onDestroy()
        }
    }
    val tapped by rememberUpdatedState(onTap)
    val shown by rememberUpdatedState(marks)
    val finger = with(LocalDensity.current) { 24.dp.toPx() }
    DisposableEffect(ready) {
        val map = ready?.first
        val listener = MapLibreMap.OnMapClickListener { where ->
            val at = map!!.projection.toScreenLocation(where)
            tapped?.invoke(
                shown.map { mark -> mark.key to map.projection.toScreenLocation(LatLng(mark.place.lat, mark.place.lon)).let { hypot(it.x - at.x, it.y - at.y) } }
                    .filter { it.second <= finger }.sortedBy { it.second }.map { it.first },
            )
            tapped != null
        }
        map?.addOnMapClickListener(listener)
        onDispose { map?.removeOnMapClickListener(listener) }
    }
    LaunchedEffect(ready, marks, chosen) {
        val (map, style) = ready ?: return@LaunchedEffect
        // The chosen one last, above the others.
        listOf("others" to marks.filter { it.key != chosen }, "chosen" to marks.filter { it.key == chosen }).forEach { (source, list) ->
            style.getSourceAs<GeoJsonSource>(source)?.setGeoJson(
                FeatureCollection.fromFeatures(list.map { mark -> Feature.fromGeometry(GeoPoint.fromLngLat(mark.place.lon, mark.place.lat)).apply { addStringProperty("label", mark.text) } }),
            )
        }
        val middle = (marks.find { it.key == chosen } ?: marks.first()).place
        val far = marks.any { abs(it.place.lat - middle.lat) > CLOSE || abs(it.place.lon - middle.lon) > CLOSE }
        if (far && marks.none { it.key == chosen }) {
            val all = LatLngBounds.Builder().apply { marks.forEach { include(LatLng(it.place.lat, it.place.lon)) } }.build()
            map.moveCamera(CameraUpdateFactory.newLatLngBounds(all, 90))
        } else {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(middle.lat, middle.lon), ZOOM))
        }
    }
    AndroidView({ view }, modifier)
}

private fun addLayers(style: Style, radius: Float) = listOf("others" to BLUE, "chosen" to RED).forEach { (name, color) ->
    style.addSource(GeoJsonSource(name))
    style.addLayer(CircleLayer(name, name).withProperties(circleColor(color), circleRadius(radius), circleStrokeColor("#FFFFFF"), circleStrokeWidth(2f)))
    style.addLayer(
        SymbolLayer("$name-labels", name)
            .withProperties(textField(get("label")), textFont(arrayOf("Noto Sans Regular")), textSize(15f), textColor("#FFFFFF"), textAllowOverlap(true)),
    )
}
