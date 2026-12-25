package app.nearlythere.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.nearlythere.R
import app.nearlythere.engine.Spot
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

data class Pin(val spot: Spot, val kind: Kind, val letter: String = "", val faded: Boolean = false) { enum class Kind { ME, FRIEND, PLACE } }

private fun LatLng.spot() = Spot(latitude.coerceIn(-90.0, 90.0), longitude.coerceIn(-180.0, 180.0))
private fun Spot.latLng() = LatLng(lat, lon)

/** A round badge with the first letter of the name, or the app's bubble for the place. Drawn once for each look. */
private fun badge(c: Context, p: Pin): Bitmap {
    val d = c.resources.displayMetrics.density; val size = (46 * d).toInt()
    val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val k = Canvas(b)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); setShadowLayer(3 * d, 0f, d, 0x66000000) }
    k.drawCircle(size / 2f, size / 2f, 20 * d, paint); paint.clearShadowLayer()
    paint.color = when (p.kind) { Pin.Kind.ME -> 0xFFFFC93C.toInt(); Pin.Kind.FRIEND -> 0xFFE8452C.toInt(); Pin.Kind.PLACE -> 0xFF1F9D6B.toInt() }
    k.drawCircle(size / 2f, size / 2f, 17 * d, paint)
    if (p.kind == Pin.Kind.PLACE) c.getDrawable(R.drawable.i_pin)?.apply { setTint(0xFFFFFFFF.toInt()); val m = (12 * d).toInt(); setBounds(m, m, size - m, size - m); draw(k) }
    else {
        paint.color = if (p.kind == Pin.Kind.ME) 0xFF17153B.toInt() else 0xFFFFFFFF.toInt(); paint.textSize = 18 * d; paint.textAlign = Paint.Align.CENTER; paint.isFakeBoldText = true
        k.drawText(p.letter, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    }
    return b
}

fun firstLetter(name: String): String {
    val t = name.trim(); if (t.isEmpty()) return "?"
    // One whole written sign, so that a Tamil letter keeps its vowel mark and an emoji is not cut in half.
    val i = java.text.BreakIterator.getCharacterInstance().apply { setText(t) }
    return t.substring(0, i.next().coerceIn(1, t.length)).uppercase()
}

private class Held { var map: MapLibreMap? = null; var framed = false }

/**
 * The map. Everything on it is also written as text elsewhere on the screen, so nobody depends on seeing it.
 * With [onMove] it is a picker: the middle of the map is the chosen spot.
 */
@Composable
fun MapBox(modifier: Modifier, description: String, pins: List<Pin>, centre: Spot, zoom: Double = 12.0, jump: Int = 0, onMove: ((Spot) -> Unit)? = null) {
    val c = LocalContext.current; val dark = isSystemInDarkTheme()
    var broken by remember { mutableStateOf(false) }
    val held = remember { Held() }
    var ready by remember { mutableStateOf(false) }
    val moved by rememberUpdatedState(onMove)
    val view = remember {
        MapLibre.getInstance(c)
        MapView(c, MapLibreMapOptions.createFromAttributes(c).textureMode(true).compassEnabled(false).rotateGesturesEnabled(false).tiltGesturesEnabled(false)).apply {
            onCreate(null)
            // Else the page would scroll away under a finger that wants to move the map.
            @android.annotation.SuppressLint("ClickableViewAccessibility")
            setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
            addOnDidFailLoadingMapListener { broken = true; held.map?.let { m -> if (m.style == null) m.setStyle(Style.Builder().fromJson(EMPTY)) { ready = true } } }
            getMapAsync { m ->
                held.map = m
                m.moveCamera(CameraUpdateFactory.newLatLngZoom(centre.latLng(), zoom))
                m.setMaxZoomPreference(18.0)
                m.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/" + if (dark) "dark" else "positron")) { ready = true; broken = false }
                m.addOnCameraIdleListener { m.cameraPosition.target?.let { moved?.invoke(it.spot()) } }
            }
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, e -> when (e) { Lifecycle.Event.ON_START -> view.onStart(); Lifecycle.Event.ON_RESUME -> view.onResume(); Lifecycle.Event.ON_PAUSE -> view.onPause(); Lifecycle.Event.ON_STOP -> view.onStop(); else -> {} } }
        owner.lifecycle.addObserver(o)
        onDispose {
            owner.lifecycle.removeObserver(o)
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }
    LaunchedEffect(centre, jump) { if (onMove != null) held.map?.animateCamera(CameraUpdateFactory.newLatLngZoom(centre.latLng(), zoom)) }
    LaunchedEffect(pins, ready) {
        val m = held.map ?: return@LaunchedEffect; val s = m.style?.takeIf { it.isFullyLoaded || ready } ?: return@LaunchedEffect
        for (p in pins) if (s.getImage(key(p)) == null) s.addImage(key(p), badge(c, p))
        val all = FeatureCollection.fromFeatures(pins.map { p -> Feature.fromGeometry(Point.fromLngLat(p.spot.lon, p.spot.lat)).apply { addStringProperty("look", key(p)); addNumberProperty("strength", if (p.faded) 0.45 else 1.0) } })
        val old = s.getSourceAs<GeoJsonSource>("pins")
        if (old != null) old.setGeoJson(all) else {
            s.addSource(GeoJsonSource("pins", all))
            s.addLayer(SymbolLayer("pins", "pins").withProperties(PropertyFactory.iconImage(Expression.get("look")), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true), PropertyFactory.iconOpacity(Expression.get("strength"))))
        }
        // Shows everyone once, then leaves the map to the person's fingers.
        if (onMove == null && !held.framed && pins.size > 1) {
            held.framed = true
            val far = pins.any { app.nearlythere.engine.metres(it.spot, pins[0].spot) > 100 }
            if (far) view.post { runCatching { m.moveCamera(CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(pins.map { it.spot.latLng() }).build(), (56 * c.resources.displayMetrics.density).toInt())) } }
        }
    }
    Box(modifier.semantics { contentDescription = description }) {
        AndroidView({ view }, Modifier.fillMaxSize())
        if (onMove != null) Pic(R.drawable.i_pin, null, Modifier.align(Alignment.Center).size(48.dp).offset(y = (-20).dp), Ink.red)
        if (broken) Text(stringResource(R.string.map_down), Modifier.align(Alignment.TopCenter).padding(12.dp).background(Ink.yellow, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(12.dp, 8.dp), color = Ink.night, style = type.bodyMedium)
    }
}

private fun key(p: Pin) = p.kind.name + p.letter
private const val EMPTY = """{"version":8,"sources":{},"layers":[{"id":"ground","type":"background","paint":{"background-color":"#D9D2BE"}}]}"""
