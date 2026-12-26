package app.nearlythere.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.nearlythere.R
import app.nearlythere.engine.Spot
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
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
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

data class Pin(val spot: Spot, val kind: Kind, val letter: String = "", val faded: Boolean = false) { enum class Kind { ME, FRIEND, PLACE } }

private fun LatLng.spot() = Spot(latitude.coerceIn(-90.0, 90.0), longitude.coerceIn(-180.0, 180.0))
private fun Spot.latLng() = LatLng(lat, lon)

/** A round badge with the first letter of the name, or the app's bubble for the place. Drawn once for each look. */
internal fun badge(c: Context, p: Pin): Bitmap {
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

private val faces = java.util.concurrent.ConcurrentHashMap<Boolean, android.graphics.Typeface>()
/** Made once and kept. With a new one for every name, Android measures and draws every letter from scratch, and a map with many names held up the app for seconds. */
private fun face(c: Context, strong: Boolean) = faces.getOrPut(strong) { Paint().apply { typeface = c.resources.getFont(ANEK); fontVariationSettings = if (strong) "'wght' 700" else "'wght' 550" }.typeface }

/**
 * A name on a map. The phone draws it itself, in the letters of the app, and the map gets it as a picture. So Tamil letters join as they should, names need no network,
 * and they look the same on every phone. What comes before the bar says what the name belongs to.
 * In both styles the opacity of pictures depends on the feature, although it is always 1: a fixed one makes the map library paint them white.
 */
internal fun label(c: Context, id: String): Bitmap {
    val d = c.resources.displayMetrics.density; val look = id[0]; val text = id.drop(2).trim()
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = face(c, look == 'T'); textAlign = Paint.Align.CENTER; strokeJoin = Paint.Join.ROUND
        textSize = d * when (look) { 'T' -> 16f; 'P', 'B' -> 13f; else -> 12f }
    }
    // Streets are one line. Parts of the city may have a few.
    val lines = ArrayList<String>()
    if (look == 'S' || look == 'B') lines += if (text.length > 34) text.take(32).trimEnd() + "…" else text
    else for (w in text.split(' ')) if (lines.isEmpty() || lines.last().length + w.length > 12) lines += w else lines[lines.size - 1] = lines.last() + " " + w
    val f = p.fontMetrics; val high = (f.descent - f.ascent) * .92f; val edge = d * if (look == 'B') 9 else 3; val rim = if (look == 'B') 3 * d else 2 * d
    val b = Bitmap.createBitmap((lines.maxOf { p.measureText(it) } + 2 * edge).toInt().coerceAtLeast(1), (high * lines.size + 2 * rim).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888); val k = Canvas(b); val x = b.width / 2f
    if (look == 'B') { p.color = 0xD917153B.toInt(); k.drawRoundRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), 9 * d, 9 * d, p) }
    lines.forEachIndexed { i, l ->
        val y = rim + high * i - f.ascent * .96f
        if (look != 'B') { p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.color = 0xE617153B.toInt(); k.drawText(l, x, y, p); p.style = Paint.Style.FILL }
        p.color = when (look) { 'T' -> 0xFFECEBFF; 'P' -> 0xFFB7B3E6; 'W' -> 0xFF7F9FE0; 'B' -> 0xFFE4E2FA; else -> 0xFFC4C0EF }.toInt(); k.drawText(l, x, y, p)
    }
    return b
}

/** Whenever the map meets a name for the first time, it asks for its picture. */
internal fun MapView.names(c: Context, map: () -> MapLibreMap?) = addOnStyleImageMissingListener { id -> if (id.length > 2 && id[1] == '|') map()?.style?.addImage(id, label(c, id)) }

/** The style of a map from the app, with names in the language of the app where the map knows them. */
internal fun style(c: Context, file: String): Style.Builder {
    val s = c.assets.open(file).use { it.readBytes() }.decodeToString(); val tamil = c.resources.configuration.locales[0].language == "ta"
    return Style.Builder().fromJson(if (tamil) s.replace("[\"coalesce\",", "[\"coalesce\",[\"get\",\"name:ta\"],") else s)
}

fun firstLetter(name: String): String {
    val t = name.trim(); if (t.isEmpty()) return "?"
    // One whole written sign, so that a Tamil letter keeps its vowel mark and an emoji is not cut in half.
    val i = java.text.BreakIterator.getCharacterInstance().apply { setText(t) }
    return t.substring(0, i.next().coerceIn(1, t.length)).uppercase()
}

private class Held { var map: MapLibreMap? = null; var framed: Set<Pin.Kind>? = null; val shown = HashMap<Pin.Kind, Spot>() }

private fun between(a: Spot, b: Spot, t: Float) = Spot(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)

/**
 * The map. Everything on it is also written as text elsewhere on the screen, so nobody depends on seeing it.
 * With [onMove] it is a picker: the middle of the map is the chosen spot.
 */
@Composable
fun MapBox(modifier: Modifier, description: String, pins: List<Pin>, centre: Spot, zoom: Double = 12.0, jump: Int = 0, mine: List<Spot> = emptyList(), theirs: List<Spot> = emptyList(), foot: Dp = 0.dp, brow: Dp = 0.dp, onMove: ((Spot) -> Unit)? = null) {
    val c = LocalContext.current; val moving = rememberMoving()
    var broken by remember { mutableStateOf(false) }; var full by remember { mutableStateOf(false) }
    // The style comes with the app, so without a network nothing fails; the streets just never come.
    LaunchedEffect(full) { if (!full) { delay(20_000); broken = true } }
    val held = remember { Held() }
    var ready by remember { mutableStateOf(false) }
    var free by remember { mutableStateOf(false) }
    val moved by rememberUpdatedState(onMove)
    val view = remember {
        MapLibre.getInstance(c)
        MapView(c, MapLibreMapOptions.createFromAttributes(c).textureMode(true).foregroundLoadColor(0xFF17153B.toInt()).compassEnabled(false).rotateGesturesEnabled(false).tiltGesturesEnabled(false)).apply {
            onCreate(null)
            // Else the page would scroll away under a finger that wants to move the map.
            @android.annotation.SuppressLint("ClickableViewAccessibility")
            setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false }
            addOnDidFailLoadingMapListener { broken = true; held.map?.let { m -> if (m.style == null) m.setStyle(Style.Builder().fromJson(EMPTY)) { ready = true } } }
            addOnDidFinishLoadingMapListener { full = true; broken = false }
            names(c) { held.map }
            getMapAsync { m ->
                held.map = m
                m.moveCamera(CameraUpdateFactory.newLatLngZoom(centre.latLng(), zoom))
                m.setMaxZoomPreference(18.0)
                // The map's makers must stay readable above the sheet.
                val f = (foot.value * c.resources.displayMetrics.density).toInt(); val e = (8 * c.resources.displayMetrics.density).toInt()
                m.uiSettings.setLogoMargins(e, 0, 0, f + e); m.uiSettings.setAttributionMargins(e + (92 * c.resources.displayMetrics.density).toInt(), 0, 0, f + e)
                m.setStyle(style(c, "map.json")) { ready = true }
                m.addOnCameraMoveStartedListener { why -> if (why == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) free = true }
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
    LaunchedEffect(mine, theirs, ready) {
        val st = held.map?.style?.takeIf { it.isFullyLoaded || ready } ?: return@LaunchedEffect
        for ((id, way, colour) in listOf(Triple("theirs", theirs, "#E8452C"), Triple("mine", mine, "#FFC93C"))) {
            val line = FeatureCollection.fromFeatures(if (way.size < 2) emptyList() else listOf(Feature.fromGeometry(LineString.fromLngLats(way.map { Point.fromLngLat(it.lon, it.lat) }))))
            val old = st.getSourceAs<GeoJsonSource>(id)
            if (old != null) { old.setGeoJson(line); continue }
            st.addSource(GeoJsonSource(id, line))
            fun layer(name: String, width: Float, ink: String, strength: Float, blur: Float) = LineLayer(name, id).withProperties(PropertyFactory.lineColor(ink), PropertyFactory.lineWidth(width), PropertyFactory.lineOpacity(strength), PropertyFactory.lineBlur(blur), PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND))
            for (l in listOf(layer("$id-glow", 20f, colour, .34f, 10f), layer("$id-edge", 9f, "#17153B", .85f, 0f), layer("$id-line", 5.5f, colour, 1f, 0f))) if (st.getLayer("pins") != null) st.addLayerBelow(l, if (st.getLayer("ping") != null) "ping" else "pins") else st.addLayer(l)
        }
    }
    LaunchedEffect(pins, ready) {
        val m = held.map ?: return@LaunchedEffect; val s = m.style?.takeIf { it.isFullyLoaded || ready } ?: return@LaunchedEffect
        for (p in pins) if (s.getImage(key(p)) == null) s.addImage(key(p), badge(c, p))
        val from = HashMap(held.shown)
        fun show(t: Float) {
            // Pins glide to a fresh position like the people themselves. After a gap they jump: nobody knows the way in between.
            val at = pins.map { p -> val f = from[p.kind]; p to if (f == null || app.nearlythere.engine.metres(f, p.spot) > 3_000) p.spot else between(f, p.spot, t) }
            for ((p, spot) in at) held.shown[p.kind] = spot
            val all = FeatureCollection.fromFeatures(at.map { (p, spot) -> Feature.fromGeometry(Point.fromLngLat(spot.lon, spot.lat)).apply { addStringProperty("look", key(p)); addNumberProperty("strength", if (p.faded) 0.45 else 1.0); addNumberProperty("live", if (p.kind != Pin.Kind.PLACE && !p.faded) 1 else 0) } })
            val old = s.getSourceAs<GeoJsonSource>("pins")
            if (old != null) old.setGeoJson(all) else {
                s.addSource(GeoJsonSource("pins", all))
                s.addLayer(CircleLayer("ping", "pins").withFilter(Expression.eq(Expression.get("live"), 1)).withProperties(PropertyFactory.circleColor("#FFC93C"), PropertyFactory.circleOpacity(0f)))
                s.addLayer(SymbolLayer("pins", "pins").withProperties(PropertyFactory.iconImage(Expression.get("look")), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true), PropertyFactory.iconOpacity(Expression.get("strength"))))
            }
        }
        val first = s.getSource("pins") == null
        show(if (first || !moving) 1f else 0f)
        if (moving) animate(0f, 1f, animationSpec = tween(1_300)) { t, _ ->
            if (m.style === s) { if (!first) show(t); s.getLayer("ping")?.setProperties(PropertyFactory.circleRadius(16f + 30f * t), PropertyFactory.circleOpacity(.4f * (1 - t))) }
        }
    }
    // Keeps both people and the place in view and comes closer as they do, until the person takes the map into their own hands.
    LaunchedEffect(pins, mine, theirs, ready, free) {
        val m = held.map ?: return@LaunchedEffect
        if (onMove != null || !ready || free || pins.size < 2) return@LaunchedEffect
        while (view.width == 0) delay(50)
        val all = pins.map { it.spot } + mine + theirs
        if (all.none { app.nearlythere.engine.metres(it, all[0]) > 100 }) return@LaunchedEffect
        val d = c.resources.displayMetrics.density; val e = 46 * d; val f = foot.value * d; val b0 = brow.value * d
        fun at(s: Spot) = m.projection.toScreenLocation(s.latLng())
        val outside = pins.any { p -> at(p.spot).let { it.x < e / 2 || it.y < b0 + e / 2 || it.x > view.width - e / 2 || it.y > view.height - f - e / 2 } }
        val a = at(Spot(all.maxOf { it.lat }, all.minOf { it.lon })); val b = at(Spot(all.minOf { it.lat }, all.maxOf { it.lon }))
        val small = maxOf((b.x - a.x) / (view.width - 2 * e), (b.y - a.y) / (view.height - f - b0 - 2 * e)) < .5f && m.cameraPosition.zoom < 16.5
        val kinds = pins.map { it.kind }.toSet()
        if (kinds == held.framed && !outside && !small) return@LaunchedEffect
        held.framed = kinds
        runCatching {
            val u = CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(all.map { it.latLng() }).build(), e.toInt(), (e + b0).toInt(), e.toInt(), (e + f).toInt())
            if (moving) m.animateCamera(u, 1_600) else m.moveCamera(u)
        }
    }
    Box(modifier.semantics { contentDescription = description }) {
        AndroidView({ view }, Modifier.fillMaxSize())
        if (free && onMove == null && pins.size > 1) Surface({ held.framed = null; free = false }, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = foot + 12.dp).size(48.dp), shape = CircleShape, color = Ink.yellow, contentColor = Ink.night, shadowElevation = 4.dp) {
            Box(contentAlignment = Alignment.Center) { Pic(R.drawable.i_here, stringResource(R.string.show_all)) }
        }
        if (onMove != null) Pic(R.drawable.i_pin, null, Modifier.align(Alignment.Center).size(48.dp).offset(y = (-20).dp), Ink.red)
        if (broken) Text(stringResource(R.string.map_down), Modifier.align(Alignment.TopCenter).padding(12.dp).padding(top = brow).background(Ink.yellow, Bubble).padding(16.dp, 10.dp), color = Ink.night, style = type.bodyMedium)
    }
}

private fun key(p: Pin) = p.kind.name + p.letter
private const val EMPTY = """{"version":8,"sources":{},"layers":[{"id":"ground","type":"background","paint":{"background-color":"#17153B"}}]}"""
