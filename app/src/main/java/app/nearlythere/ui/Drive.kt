package app.nearlythere.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.nearlythere.*
import app.nearlythere.R
import app.nearlythere.engine.*
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.tile.TileOperation
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

/**
 * The directions: the night city from behind the person, in three dimensions. Flyovers stand on their pillars and the way to take glows on top of them or
 * runs underneath. All roads come from the app itself, so this works without a network; then only water, parks and houses are missing.
 */
@Composable
fun DriveScreen(nt: NearlyThere, friend: Triple<String, Eta?, Mode>?, sharing: Boolean, otherApp: () -> Unit, close: () -> Unit) {
    val s by nt.guide.state.collectAsState(); val c = LocalContext.current; val spoken by nt.guide.spoken.collectAsState()
    val able by nt.guide.able.collectAsState(); val say = LocalSay.current; val noVoice = stringResource(R.string.g_no_voice); val map = stringResource(R.string.g_map)
    LaunchedEffect(able) { if (!able) say(noVoice) }
    var whole by remember { mutableStateOf(false) }; var foot by remember { mutableIntStateOf(0) }; var head by remember { mutableIntStateOf(0) }
    val v = LocalView.current
    DisposableEffect(Unit) { v.keepScreenOn = true; onDispose { v.keepScreenOn = false } }
    BackHandler(onBack = close)
    LaunchedEffect(whole) { if (whole) { delay(if (BuildConfig.TRIAL) 90_000 else 20_000); whole = false } }
    val watch by nt.wrist.watch.collectAsState(); val scope = rememberCoroutineScope(); val shown = stringResource(R.string.w_shown); val failed = stringResource(R.string.w_failed)
    LaunchedEffect(Unit) { while (true) { delay(if (nt.wrist.look() == Wrist.Watch.READY) 30_000 else 60_000) } }
    MaterialTheme(night, typography = type) {
        Box(Modifier.fillMaxSize().background(Ink.night)) {
            val on = s as? Guide.State.On
            City3D(on, nt.guide.place?.spot, whole, head, foot, Modifier.fillMaxSize().semantics { contentDescription = map })
            Box(Modifier.fillMaxWidth().height(210.dp).background(Brush.verticalGradient(listOf(Ink.night, Ink.night.copy(alpha = .75f), Color.Transparent))))
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 600.dp).fillMaxWidth().safeDrawingPadding().onSizeChanged { head = it.height }.padding(12.dp, 8.dp)) {
                when (val x = s) {
                    is Guide.State.On -> {
                        Card(x)
                        if (x.now.lost) Pill(stringResource(R.string.g_lost)) else if (x.weak) Pill(stringResource(R.string.g_weak))
                        else x.now.on?.let { l -> val left = Words.distance(c, Caller.round(l.to - x.now.at)); Pill(stringResource(if (l.level > 0) R.string.g_on_flyover else R.string.g_in_underpass, left)) }
                    }
                    is Guide.State.None -> Plain(stringResource(R.string.g_none), false)
                    else -> Plain(stringResource(R.string.g_preparing), true)
                }
            }
            Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 600.dp).fillMaxWidth()) {
                if (on != null) Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.End) {
                    // Only for someone whose watch is there and has the app.
                    if (watch == Wrist.Watch.READY) { Knob(R.drawable.i_watch, stringResource(R.string.w_show)) { scope.launch { say(if (nt.wrist.show()) shown else failed) } }; Spacer(Modifier.width(10.dp)) }
                    Knob(if (spoken) R.drawable.i_voice else R.drawable.i_voice_off, stringResource(if (spoken) R.string.g_voice_off else R.string.g_voice_on)) { nt.guide.speak(!spoken) }
                    Spacer(Modifier.width(10.dp))
                    Knob(if (whole) R.drawable.i_here else R.drawable.i_whole, stringResource(if (whole) R.string.g_follow else R.string.g_whole)) { whole = !whole }
                }
                Surface(Modifier.fillMaxWidth().onSizeChanged { foot = it.height }, shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp), color = colours.surface, contentColor = colours.onSurface) {
                    Column(Modifier.navigationBarsPadding().padding(20.dp, 16.dp, 20.dp, 12.dp)) {
                        if (on != null) Times(on, friend)
                        Row(Modifier.fillMaxWidth().padding(top = if (on != null) 10.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton({ nt.guide.stop(); close() }, Modifier.weight(1f).heightIn(min = 52.dp), shape = Bubble) { Text(stringResource(R.string.g_end), style = type.labelLarge, maxLines = 2) }
                            if (s is Guide.State.None) Button({ nt.guide.stop(); close(); otherApp() }, Modifier.weight(1f).heightIn(min = 52.dp), shape = Bubble) { Text(stringResource(R.string.navigate), style = type.labelLarge, maxLines = 2) }
                            // Stopping to share is one tap away on every screen.
                            else if (sharing) Button({ nt.session.stop() }, Modifier.weight(1f).heightIn(min = 52.dp), shape = Bubble, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB92F1A), contentColor = Color.White)) { Text(stringResource(R.string.stop_sharing), style = type.labelLarge, maxLines = 2) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Knob(pic: Int, text: String, onClick: () -> Unit) = Surface(onClick, Modifier.size(54.dp), shape = CircleShape, color = colours.surfaceVariant, contentColor = Color.White, shadowElevation = 4.dp) { Box(contentAlignment = Alignment.Center) { Pic(pic, text) } }

@Composable
private fun Pill(text: String) = Surface(Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(14.dp), color = colours.surface, contentColor = Color.White) { Text(text, Modifier.padding(14.dp, 7.dp), style = type.bodyMedium) }

@Composable
private fun Plain(text: String, busy: Boolean) = Surface(Modifier.fillMaxWidth(), shape = Bubble, color = Ink.yellow, contentColor = Ink.night) {
    Row(Modifier.padding(18.dp, 16.dp), verticalAlignment = Alignment.CenterVertically) { if (busy) { CircularProgressIndicator(Modifier.size(24.dp), color = Ink.night, strokeWidth = 3.dp); Spacer(Modifier.width(14.dp)) }; Text(text, style = type.titleMedium) }
}

/** The one yellow card: how far, what to do, on which of the two roads. */
@Composable
private fun Card(x: Guide.State.On) {
    val c = LocalContext.current; val sign = x.now.sign ?: x.scene.way.signs.last()
    val title = if (x.arrived) stringResource(R.string.g_arrived) else Words.title(c, sign); val detail = Words.detail(c, sign, x.place.name)
    AnimatedContent(sign to x.arrived, transitionSpec = { (slideInVertically(tween(420, easing = FastOutSlowInEasing)) { -it / 2 } + fadeIn(tween(300))) togetherWith (slideOutVertically(tween(260)) { -it / 3 } + fadeOut(tween(180))) using SizeTransform(false) }, label = "sign") { (g, _) ->
        Surface(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, shape = Bubble, color = Ink.yellow, contentColor = Ink.night, shadowElevation = 6.dp) {
            Row(Modifier.padding(14.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
                SignPic(g.kind, g.exit, Modifier.size(78.dp)); Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    // Only the newest sign counts down; the one that slides away keeps its words.
                    if (!x.arrived) Text(Words.distance(c, if (g == sign) Caller.round(x.now.gap) else 0), style = type.headlineMedium)
                    Text(if (g == sign) title else Words.title(c, g), style = type.titleLarge)
                    val d = if (g == sign) detail else Words.detail(c, g, x.place.name)
                    if (d.isNotEmpty()) Text(d, style = type.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    val then = x.now.then
    if (then != null && !x.arrived && then.at - sign.at < 160 && x.now.gap < 600) Surface(Modifier.padding(start = 14.dp, top = 6.dp), shape = RoundedCornerShape(14.dp), color = colours.surface, contentColor = Color.White) {
        Row(Modifier.padding(8.dp, 5.dp, 14.dp, 5.dp), verticalAlignment = Alignment.CenterVertically) { SignPic(then.kind, then.exit, Modifier.size(34.dp), Color.White); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.g_then, Words.title(c, then)), style = type.bodyMedium) }
    }
}

/** Both people's times side by side: this app is about two. */
@Composable
private fun Times(x: Guide.State.On, friend: Triple<String, Eta?, Mode>?) {
    val c = LocalContext.current; val mine = Eta(x.left)
    val clock = android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date(System.currentTimeMillis() + mine.seconds * 1000L))
    // Roads change slowly, but whoever could not fetch the newest ones for days has to know it.
    if (System.currentTimeMillis() - x.roads > 4 * 86_400_000L) Text(stringResource(R.string.g_old, day(x.roads)), Modifier.padding(bottom = 6.dp), style = type.bodySmall, color = Ink.yellow)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Dot(Ink.yellow); Column(Modifier.weight(1f)) { Text(say(mine), style = type.headlineMedium); Text("${Words.distance(c, Caller.round(x.now.metres))} · ${stringResource(R.string.g_arrival, clock)}", style = type.bodyMedium, color = colours.onSurfaceVariant) }
        if (friend != null) { Spacer(Modifier.width(12.dp)); Dot(Ink.red); Column { Text(friend.second?.let { say(it) } ?: "–", style = type.headlineMedium); Text(friend.first, Modifier.widthIn(max = 120.dp), style = type.bodyMedium, color = colours.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    }
}
@Composable private fun Dot(ink: Color) = Box(Modifier.padding(end = 10.dp).size(14.dp).background(ink, CircleShape))

// --- the city ---

private class Seen { var map: MapLibreMap? = null; var at = 0f; var scene: Picture? = null; var aim: Aim? = null; var turned = 1f; var whole = true; var began = 0L; var asked = 0L; var put = false; var idle = false; var shown: CameraPosition? = null; var looked = 0L; var drawn = false; var still = true; var ghost = 0f
    // What the map tells by itself. To ask it (queryRenderedFeatures) makes the whole app wait for its drawing thread, on a slow phone for seconds.
    val sent = HashSet<String>(); val fed = HashSet<String>(); private val open = HashMap<String, HashSet<String>>(); private val laid = HashSet<String>(); private val ok = HashMap<String, Int>(); private var frames = 0
    fun again(t: Long) { drawn = false; looked = t; frames = 0; ok.clear() }
    /** The line has reached the map. Only now its layers are switched on: else the map prepares an empty line first, and says that it is ready. */
    fun arrived(id: String) { if (id in sent && fed.add(id)) { map?.style?.layers?.forEach { if (it is LineLayer && it.sourceId == id) it.setProperties(PropertyFactory.visibility(Property.VISIBLE)) }; again(System.nanoTime()) } }
    fun tile(op: TileOperation, id: String, key: String) { val o = open.getOrPut(id) { HashSet() }; if (op == TileOperation.StartParse) o += key else if (op == TileOperation.EndParse || op == TileOperation.Error || op == TileOperation.Cancelled) { o -= key; if (op == TileOperation.EndParse) laid += id } }
    /** A picture is finished. The first ones after a change may have been under way before it. A line is on the picture when no part of it was still being prepared. */
    fun picture() { frames++; if (frames >= 3) for (id in WAYS) if (id in fed && id in laid && open[id].isNullOrEmpty()) ok[id] = (ok[id] ?: 0) + 1 }
    /** From far above the map draws the thin line, near the ground the road itself. A finished picture reaches the screen a little later, for certain by the time the next one is finished. */
    fun shows(zoom: Float) = (ok[if (zoom < 15.2f) "far" else "way"] ?: 0) >= 2
    companion object { val WAYS = setOf("far", "way") }
}

@Composable
private fun City3D(on: Guide.State.On?, first: Spot?, whole: Boolean, head: Int, foot: Int, modifier: Modifier) {
    val c = LocalContext.current; val seen = remember { Seen() }; var ready by remember { mutableStateOf(false) }; val moving = rememberMoving()
    val view = remember {
        MapLibre.getInstance(c)
        MapView(c, MapLibreMapOptions.createFromAttributes(c).textureMode(true).foregroundLoadColor(0xFF17153B.toInt()).camera(CameraPosition.Builder().target(first?.let { LatLng(it.lat, it.lon) }).zoom(13.5).build()).compassEnabled(false).rotateGesturesEnabled(false).tiltGesturesEnabled(false).scrollGesturesEnabled(false).zoomGesturesEnabled(false).doubleTapGesturesEnabled(false).quickZoomGesturesEnabled(false)).apply {
            onCreate(null)
            names(c) { seen.map }; addOnDidBecomeIdleListener { if (seen.put) seen.idle = true }
            addOnDidFinishRenderingFrameListener(MapView.OnDidFinishRenderingFrameListener { _, _, _ -> seen.picture() })
            addOnSourceChangedListener { id -> if (id in Seen.WAYS) seen.arrived(id) }
            addOnTileActionListener { op, x, y, z, wrap, over, id -> if (id in Seen.WAYS) seen.tile(op, id, "$z/$x/$y/$wrap/$over") }
            getMapAsync { m ->
                seen.map = m; m.setMaxZoomPreference(20.0); m.setMaxPitchPreference(60.0)
                m.setStyle(style(c, "drive.json")) { st -> st.addImage("place", badge(c, Pin(Spot(0.0, 0.0), Pin.Kind.PLACE))); ready = true }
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
    // The makers of the map stay readable above the sheet.
    LaunchedEffect(foot, ready) { val e = with(c.resources.displayMetrics) { (10 * density).toInt() }; seen.map?.uiSettings?.apply { setLogoMargins(e, 0, 0, foot + e); setAttributionMargins(e + (92 * c.resources.displayMetrics.density).toInt(), 0, 0, foot + e) } }

    val scene = on?.scene
    fun put(id: String, json: String) { seen.sent += id; seen.map?.style?.getSourceAs<GeoJsonSource>(id)?.setGeoJson(json) }
    // The way and its end: once for every new way.
    LaunchedEffect(scene, ready) {
        if (scene == null || !ready) return@LaunchedEffect
        val (line, end) = withContext(Dispatchers.Default) { Geo.line(scene.way.net.plane, scene.route) to Geo.point(scene.way.place) }
        put("far", line); put("place", end)
    }
    // The roads around the person, renewed every few hundred metres.
    val part = on?.let { (it.now.at / 260).toInt() } ?: 0
    val tamil = LocalConfiguration.current.locales[0].language == "ta"
    LaunchedEffect(scene, part, tamil, ready) {
        if (scene == null || !ready) return@LaunchedEffect
        val t = System.nanoTime(); val at = part * 260f + 130
        val (streets, solid, names) = withContext(Dispatchers.Default) { val p = scene.route.at(at); val (s, b) = scene.around(p.x, p.y, 950f); val n = scene.way.net.plane; Triple(Geo.strips(n, s), Geo.blocks(n, b), Geo.names(n, scene.labels(s), tamil)) }
        put("streets", streets); put("solid", solid); put("names", names); android.util.Log.i("NearlyThere", "picture: ${streets.length / 1000 + solid.length / 1000} KB in ${(System.nanoTime() - t) / 1_000_000} ms")
    }
    val gone = on?.let { (it.now.at / 25).toInt() } ?: 0; val sign = on?.now?.sign
    LaunchedEffect(scene, gone, sign, ready) {
        if (scene == null || !ready) return@LaunchedEffect
        val (lines, blocks) = withContext(Dispatchers.Default) { val a = gone * 25f - 30; val (s, b) = scene.ahead(a, a + 1500); Geo.strips(scene.way.net.plane, s) to Geo.blocks(scene.way.net.plane, b + sign?.takeIf { it.at - a < 900 }?.let { scene.arrow(it) }.orEmpty()) }
        put("way", lines); put("glow", blocks); seen.put = true
    }

    // The camera and the person move with every picture of the screen, not only once a second with the satellites.
    val now by rememberUpdatedState(on); val all by rememberUpdatedState(whole); val top by rememberUpdatedState(head); val low by rememberUpdatedState(foot)
    val me = remember { mutableStateOf<Me3D?>(null) }; val sketch = remember { mutableStateOf<Sketch?>(null) }
    LaunchedEffect(Unit) {
        var camera: Camera? = null; var last = 0L; var opening = true; var start = 0L
        while (true) withFrameNanos { t ->
            val m = seen.map?.takeIf { ready }; val g = now ?: return@withFrameNanos; val r = g.scene.route
            val dt = if (last == 0L) .016f else ((t - last) / 1e9f).coerceAtMost(.25f); last = t
            val cam = camera ?: Camera(g.scene.way.place.lat).also { camera = it }
            if (seen.scene !== g.scene) { seen.scene = g.scene; seen.at = g.now.at }
            // Between two readings the person goes on at the same speed, but never further than two seconds.
            val want = (g.now.at + g.now.speed * ((SystemClock.elapsedRealtime() - g.since) / 1000f).coerceIn(0f, 2f)).coerceAtMost(r.long)
            seen.at = if (kotlin.math.abs(want - seen.at) > 60) want else if (want > seen.at) seen.at + (want - seen.at) * (1 - kotlin.math.exp(-dt * 2.5f)) else seen.at
            val d = view.resources.displayMetrics.density; val w = view.width / d; val h = view.height / d
            if (w <= 0 || h <= 0) return@withFrameNanos
            val behind = cam.behind(r, seen.at, g.now.speed, g.now.sign, dt)
            fun above() = cam.whole(r, seen.at, w * .74f, (h - top / d - low / d) * .74f)
            // It opens with the whole way from above, as soon as the city is drawn, but nobody waits long for that. Then the camera comes down behind the person.
            // Whoever comes back in the middle of the drive sees the road at once.
            if (start == 0L) { start = t; seen.looked = t; seen.ghost = .001f; opening = moving && g.now.at < 40; if (!opening) seen.whole = all }
            if (seen.asked == 0L && m != null) seen.asked = t
            if (seen.began == 0L && (seen.idle || seen.asked != 0L && t - seen.asked > 2_200_000_000L || t - start > 6_000_000_000L)) seen.began = t
            val wantWhole = all || opening && (seen.began == 0L || t - seen.began < 1_300_000_000L); if (!wantWhole) opening = false
            if (wantWhole != seen.whole) { seen.whole = wantWhole; seen.turned = 1 - seen.turned; seen.again(t) }
            seen.turned = if (!moving) 1f else (seen.turned + dt / if (wantWhole) 1.6f else 2.8f).coerceAtMost(1f)
            val a = if (seen.aim == null && wantWhole) above() else if (seen.turned >= 1f) (if (wantWhole) above() else behind) else if (wantWhole) Camera.between(behind, above(), seen.turned) else Camera.between(above(), behind, seen.turned)
            seen.aim = a
            // Behind the person the person stands low on the screen; from above the way fills the free part of it.
            val k = a.tilt / 60; val free = h - low / d; val y = ((top / d + free) / 2) * (1 - k) + (top / d + (free - top / d) * .74f) * k
            val s = g.scene.way.net.plane.spot(a.x, a.y)
            val shot = (CameraPosition.Builder().target(LatLng(s.lat, s.lon)).zoom(a.zoom.toDouble()).tilt(a.tilt.toDouble()).bearing(a.bearing.toDouble())
                .padding(doubleArrayOf(0.0, if (2 * y > h) ((2 * y - h) * d).toDouble() else 0.0, 0.0, if (2 * y < h) ((h - 2 * y) * d).toDouble() else 0.0)).build())
            // While nothing moves, at a red light for example, nothing is drawn anew. That spares the battery.
            if (m != null && shot != seen.shown) { seen.shown = shot; m.moveCamera(CameraUpdateFactory.newCameraPosition(shot)) }
            val p = r.at(seen.at); val mpp = cam.metres(a.zoom); val tilt = Math.toRadians(a.tilt.toDouble()); val spin = Math.toRadians(a.bearing.toDouble())
            // The place of the person on the screen, worked out with the same camera that the map uses: 1.5 screen heights away from the middle.
            val far = 1.5 * h
            fun depth(px: Float, py: Float, pz: Float): Double { val ay = (px - a.x) / mpp * sin(spin) + (py - a.y) / mpp * cos(spin); return far + ay * sin(tilt) - pz.coerceAtLeast(0f) / mpp * cos(tilt) }
            fun seenAt(px: Float, py: Float, pz: Float): Offset {
                val ex = (px - a.x) / mpp; val ey = (py - a.y) / mpp; val ax = ex * cos(spin) - ey * sin(spin); val ay = ex * sin(spin) + ey * cos(spin); val f = far / depth(px, py, pz).coerceAtLeast(far * .2)
                return Offset(((w / 2 + ax * f) * d).toFloat(), ((y - (ay * cos(tilt) + pz.coerceAtLeast(0f) / mpp * sin(tilt)) * f) * d).toFloat())
            }
            val here = seenAt(p.x, p.y, p.z)
            me.value = Me3D(here, turn(a.bearing, p.heading), a.tilt, t)
            // Until the map has drawn the way, the app draws it itself with the same camera. Nobody on a two-wheeler ever looks at an empty night.
            // During a flight of the camera a piece of the way near the person is enough; once it holds still, all of it has to be there.
            val still = seen.turned >= 1f; if (still != seen.still) { seen.still = still; seen.again(t) }
            if (!seen.drawn) {
                seen.drawn = seen.shows(a.zoom)
                if (seen.drawn) android.util.Log.i("NearlyThere", "the map shows the way ${if (!still) "in flight" else if (wantWhole) "from above" else "from behind"}, ${(t - start) / 1_000_000} ms after the start")
                else if (seen.ghost == 0f && t - seen.looked > 300_000_000L) seen.ghost = .001f
            }
            if (seen.ghost > 0f) seen.ghost = (seen.ghost + (if (seen.drawn) -dt else dt) / .3f).coerceIn(0f, 1f)
            sketch.value = if (seen.ghost <= 0f) null else {
                // At the start the way grows from the person to the place.
                val end = if (wantWhole) r.long else minOf(r.long, seen.at + 1100); val grown = if (opening) seen.at + (end - seen.at) * Picture.smooth((t - start) / 1.3e9f) else end
                val step = ((end - seen.at) / 220).coerceAtLeast(5f); val o = ArrayList<Float>(700); var q = (seen.at - 25).coerceAtLeast(0f)
                while (true) { val z = r.at(q); val e = depth(z.x, z.y, z.z); if (e > far * .3) { val s2 = seenAt(z.x, z.y, z.z); o += s2.x; o += s2.y; o += (maxOf(7f / mpp * (far / e).toFloat(), 5f) * d) }; if (q >= grown) break; q = minOf(q + step, grown) }
                Sketch(o.toFloatArray(), seen.ghost)
            }
        }
    }
    // Until the first picture of the city is there, the night is seen, not an empty sheet.
    val lit by animateFloatAsState(if (ready) 1f else 0f, tween(500), label = "lit")
    Box(modifier) { AndroidView({ view }, Modifier.fillMaxSize().graphicsLayer { alpha = lit }); Canvas(Modifier.fillMaxSize()) { sketch.value?.let { way(it) }; me.value?.let { person(it) } } }
}

/** The way as the app draws it itself: x, y and width of every point on the screen. */
private class Sketch(val p: FloatArray, val light: Float)

private fun DrawScope.way(s: Sketch) {
    for ((wider, light) in listOf(2.6f to .16f, 1f to 1f)) for (i in 3 until s.p.size step 3) drawLine(Ink.yellow, Offset(s.p[i - 3], s.p[i - 2]), Offset(s.p[i], s.p[i + 1]), s.p[i + 2] * wider, if (wider > 1f) StrokeCap.Butt else StrokeCap.Round, alpha = light * s.light)
}

private class Me3D(val at: Offset, val turn: Float, val tilt: Float, val time: Long)

/** The person as a solid arrow that lies on the road, with a light that breathes. */
private fun DrawScope.person(m: Me3D) {
    val u = 1.dp.toPx(); val a = Math.toRadians(m.turn.toDouble()); val flat = cos(Math.toRadians(m.tilt.toDouble())).toFloat().coerceAtLeast(.42f)
    val t = (m.time / 1_000_000 % 1800) / 1800f; val r = (24 + 30 * t) * u
    drawOval(Ink.yellow.copy(alpha = .35f * (1 - t)), Offset(m.at.x - r, m.at.y - r * flat), Size(2 * r, 2 * r * flat))
    fun shape(k: Float, lift: Float) = Path().apply {
        listOf(0f to 27f, 19f to -20f, 0f to -10f, -19f to -20f).forEachIndexed { i, (side, on) -> val x = (side * cos(a) + on * sin(a)).toFloat() * k; val y = (-on * cos(a) + side * sin(a)).toFloat() * k * flat; if (i == 0) moveTo(m.at.x + x * u, m.at.y + (y - lift) * u) else lineTo(m.at.x + x * u, m.at.y + (y - lift) * u) }; close()
    }
    val thick = 7f * sqrt(1 - flat * flat).coerceAtLeast(.2f)
    drawPath(shape(1.12f, -3f), Color.Black.copy(alpha = .35f))
    var l = 0f; while (l < thick) { drawPath(shape(1f, l), Color(0xFF9C2717)); l += 1f }
    drawPath(shape(1f, thick), Ink.red); drawPath(shape(1f, thick), Color.White, style = Stroke(2.6f * u, join = StrokeJoin.Round))
}

/** Writes the picture down in the way the map library reads it. */
private object Geo {
    private fun StringBuilder.at(p: Plane, x: Float, y: Float) { val s = p.spot(x, y); append('[').append((s.lon * 1e7).roundToLong() / 1e7).append(',').append((s.lat * 1e7).roundToLong() / 1e7).append(']') }
    private fun Double.roundToLong() = Math.round(this)
    private fun all(f: StringBuilder.() -> Unit) = StringBuilder(1 shl 16).append("""{"type":"FeatureCollection","features":[""").apply(f).append("]}").toString()
    private fun quote(s: String) = org.json.JSONObject.quote(s)

    fun line(p: Plane, t: Track) = all { append("""{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":["""); for (i in t.x.indices) { if (i > 0) append(','); at(p, t.x[i], t.y[i]) }; append("]}}") }
    fun point(s: Spot) = """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"Point","coordinates":[${s.lon},${s.lat}]}}]}"""
    fun strips(p: Plane, l: List<Strip>) = all {
        for ((n, s) in l.withIndex()) {
            if (n > 0) append(',')
            append("""{"type":"Feature","properties":{"what":"""").append(s.what.name).append("""","wide":""").append((s.wide * 10).roundToInt() / 10f)
            append("""},"geometry":{"type":"LineString","coordinates":["""); for (i in s.xy.indices step 2) { if (i > 0) append(','); at(p, s.xy[i], s.xy[i + 1]) }; append("]}}")
        }
    }
    fun names(p: Plane, l: List<Label>, tamil: Boolean) = all {
        l.forEachIndexed { n, s -> if (n > 0) append(','); append("""{"type":"Feature","properties":{"look":""").append(quote("B|" + if (tamil) s.tamil.ifEmpty { s.name } else s.name)).append("""},"geometry":{"type":"Point","coordinates":"""); at(p, s.x, s.y); append("}}") }
    }
    fun blocks(p: Plane, l: List<Block>) = all {
        for ((n, b) in l.withIndex()) {
            if (n > 0) append(',')
            append("""{"type":"Feature","properties":{"what":"""").append(b.what.name).append("""","base":""").append((b.base * 100).roundToInt() / 100f).append(""","top":""").append((b.top * 100).roundToInt() / 100f)
            append("""},"geometry":{"type":"Polygon","coordinates":[["""); for (i in b.ring.indices step 2) { at(p, b.ring[i], b.ring[i + 1]); append(',') }; at(p, b.ring[0], b.ring[1]); append("]]}}")
        }
    }
}

/** The directions over everything else, for as long as they are open. */
@Composable
fun Drive(nt: NearlyThere) {
    val c = LocalContext.current; val state by nt.session.state.collectAsState(); val live by nt.session.friend.collectAsState(); val sharing by nt.session.sharing.collectAsState()
    val f = (state as? Session.State.Open)?.friend
    val eta = if (f?.trip == app.nearlythere.engine.Trip.ARRIVED) Eta.HERE else live?.eta?.let { Eta(it, f?.rough == true || live?.weak == true) }
    DriveScreen(nt, f?.let { Triple(it.name, eta, it.mode) }, sharing, { nt.guide.place?.let { openMaps(c, it, nt.guide.mode) } }) { nt.guide.open.value = false }
}
