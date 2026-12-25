package app.nearlythere.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.nearlythere.engine.City
import app.nearlythere.engine.Spot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*
import kotlin.random.Random

/** What the picture behind the screens tells. */
enum class Act { MEETING, ALONE, CALLING, CHOOSING, SETTLED, TOGETHER, QUIET }

/** One moment of the film. Without a [city] it plays in Chennai, with two routes that come with the app. */
data class Shot(
    val act: Act, val me: String = "", val friend: String = "", val city: City? = null, val a: Spot? = null, val b: Spot? = null, val place: Spot? = null,
    val near: List<Spot> = emptyList(), val wayA: List<Spot> = emptyList(), val wayB: List<Spot> = emptyList(),
)

/** The one picture behind all screens. Screens only say what it should tell; it moves there by itself, so the app feels like one long shot. */
@Stable
class Stage {
    var shot by mutableStateOf(Shot(Act.QUIET)); private set
    /** The bar at the top, the free window under it, and how much of that window is covered by words at its lower end. In pixels. */
    var bar by mutableFloatStateOf(0f)
    var window by mutableFloatStateOf(0f)
    var words by mutableFloatStateOf(0f)
    /** How far down the picture can be seen. */
    val open get() = bar + window
    var scrolled by mutableFloatStateOf(0f)
    /** A real map lies over it: then nothing is drawn. */
    var covered by mutableStateOf(false)
    fun show(s: Shot) { shot = s }
}

val LocalStage = staticCompositionLocalOf { Stage() }

/** False when the person has switched animations off or the phone saves battery. Then every picture stands still. */
@Composable
fun rememberMoving(): Boolean {
    val c = LocalContext.current
    fun ask() = Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f && !c.getSystemService(PowerManager::class.java).isPowerSaveMode
    var moving by remember { mutableStateOf(ask()) }
    LifecycleResumeEffect(Unit) { moving = ask(); onPauseOrDispose { } }
    return moving
}

/** A short knock in the hand for the few moments that matter. */
fun knock(v: View) { v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS) }

/** For screens with a real map: the drawn picture rests while they are shown. */
@Composable
fun Cover() { val s = LocalStage.current; DisposableEffect(s) { s.covered = true; onDispose { s.covered = false } } }

@Composable
fun StageBox(s: Stage, modifier: Modifier) {
    val c = LocalContext.current; val view = LocalView.current; val moving = rememberMoving()
    var frame by remember { mutableIntStateOf(0) }; var loaded by remember { mutableIntStateOf(0) }
    // A still picture is made again when the size of the screen is known or changes.
    val film = remember { Film(c.resources.displayMetrics.density) { view.post { loaded++ } } }
    val city = s.shot.city
    LaunchedEffect(city) {
        val b = withContext(Dispatchers.Default) {
            val demo = Demo.of(c)
            try { Backdrop(city ?: demo.city, c.getSystemService(ActivityManager::class.java).isLowRamDevice, c.resources.displayMetrics.density) to demo } catch (e: OutOfMemoryError) { null to demo }
        }
        film.demo = b.second; film.next = b.first; loaded++
    }
    LaunchedEffect(moving, s.covered) {
        if (s.covered) return@LaunchedEffect
        if (!moving) snapshotFlow { listOf<Any>(s.shot, s.open, s.words, loaded) }.collect { film.still(s); frame++ }
        else {
            var last = 0L
            while (true) withFrameNanos { n ->
                // Quiet scenes need no more than 30 pictures a second.
                if (n - last > if (film.calm) 30_000_000L else 0L) { if (film.step(s, if (last == 0L) 0f else ((n - last) / 1e9f).coerceAtMost(.05f))) knock(view); last = n; frame++ }
            }
        }
    }
    Spacer(modifier.drawBehind { if (s.covered) drawRect(Ink.night) else { frame; drawIntoCanvas { film.draw(it.nativeCanvas, size.width, size.height, s) } } })
}

private fun ease(t: Float) = if (t < .5f) 4 * t * t * t else 1 - (-2 * t + 2).pow(3) / 2
private fun span(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

/** A line that knows how long it is. */
private class Line(val xy: FloatArray) {
    private val d = FloatArray(xy.size / 2)
    init { for (i in 1 until d.size) d[i] = d[i - 1] + hypot(xy[2 * i] - xy[2 * i - 2], xy[2 * i + 1] - xy[2 * i - 1]) }
    val length = d.lastOrNull() ?: 0f

    private fun index(at: Float): Int { val i = d.binarySearch(at); return (if (i < 0) -i - 1 else i).coerceIn(1, d.size - 1) }
    fun at(at: Float, out: FloatArray) {
        if (d.size < 2) { out[0] = xy[0]; out[1] = xy[1]; return }
        val i = index(at); val w = d[i] - d[i - 1]; val t = if (w > 0) ((at - d[i - 1]) / w).coerceIn(0f, 1f) else 0f
        out[0] = xy[2 * i - 2] + (xy[2 * i] - xy[2 * i - 2]) * t; out[1] = xy[2 * i - 1] + (xy[2 * i + 1] - xy[2 * i - 1]) * t
    }
    /** The piece between two distances, in pixels of the screen, and only where it can be seen: Android 8 draws nothing at all when a path is larger than its picture memory. */
    fun part(from: Float, to: Float, path: Path, p: FloatArray, view: Eye) {
        path.rewind(); if (to <= from || d.size < 2) return
        at(from, p); var x = view.x(p[0]); var y = view.y(p[1]); var pen = false
        fun go(u: Float, v: Float) {
            if (view.sees(x, y, u, v)) { if (!pen) path.moveTo(x, y); path.lineTo(u, v); pen = true } else pen = false
            x = u; y = v
        }
        var i = index(from)
        while (i < d.size && d[i] < to) { val u = view.x(xy[2 * i]); val v = view.y(xy[2 * i + 1]); if (kotlin.math.abs(u - x) + kotlin.math.abs(v - y) > 1.5f) go(u, v); i++ }
        at(to, p); go(view.x(p[0]), view.y(p[1]))
    }

    /** From metres to pixels. */
    class Eye(var cx: Float = 0f, var cy: Float = 0f, var cz: Float = 1f, var w: Float = 0f, var h: Float = 0f) {
        fun x(x: Float) = (x - cx) * cz + w / 2
        fun y(y: Float) = (y - cy) * cz + h / 2
        fun sees(x: Float, y: Float, u: Float, v: Float) = max(x, u) > -EDGE && min(x, u) < w + EDGE && max(y, v) > -EDGE && min(y, v) < h + EDGE
    }
    private companion object { const val EDGE = 60f }
}

/** Chennai with the routes of the landing page's film, cut out of the app's own data by tools/site/scene.py. */
private class Demo(val city: City, val a: FloatArray, val b: FloatArray, val x: Float, val y: Float) {
    companion object {
        private var kept: Demo? = null
        @Synchronized fun of(c: Context) = kept ?: run {
            val o = JSONObject(c.assets.open("city.json").use { it.readBytes() }.decodeToString())
            val north = o.getDouble("n"); val west = o.getDouble("w"); val city = City(Spot(north, west), emptyList())
            val unit = city.x(o.getDouble("e")) / 4000
            fun points(j: JSONArray, steps: Boolean): FloatArray { val f = FloatArray(j.length()) { j.getInt(it).toFloat() }; if (steps) for (i in 2 until f.size) f[i] += f[i - 2]; for (i in f.indices) f[i] *= unit; return f }
            val roads = o.getJSONArray("roads")
            val drawn = List(roads.length()) { k -> val r = roads.getJSONArray(k); List(r.length()) { points(r.getJSONArray(it), true) } }
            val at = o.getJSONArray("at")
            Demo(City(city.origin, drawn), points(o.getJSONArray("a"), false), points(o.getJSONArray("b"), false), at.getInt(0) * unit, at.getInt(1) * unit)
        }.also { kept = it }
    }
}

/** The roads, drawn once. Only their strength is kept, so that they can glow in any colour. */
private class Backdrop(val city: City, small: Boolean, density: Float) {
    val left: Float; val top: Float; val size: Float; val image: Bitmap; val lights: List<Light>
    class Light(val line: Line, var at: Float, val speed: Float)

    init {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (k in city.roads) for (l in k) for (i in l.indices step 2) { x0 = min(x0, l[i]); x1 = max(x1, l[i]); y0 = min(y0, l[i + 1]); y1 = max(y1, l[i + 1]) }
        if (x1 <= x0 || y1 <= y0) { x0 = -1f; y0 = -1f; x1 = 1f; y1 = 1f }
        val wide = max(x1 - x0, y1 - y0)
        size = wide / if (small) 1000 else 2000; left = x0 - 4 * size; top = y0 - 4 * size
        image = Bitmap.createBitmap(((x1 - x0) / size).toInt() + 9, ((y1 - y0) / size).toInt() + 9, Bitmap.Config.ALPHA_8).also { it.density = Bitmap.DENSITY_NONE }
        val k = Canvas(image); val path = Path()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        for (kind in city.roads.indices.reversed()) {
            p.alpha = (255 * STRENGTH.getOrElse(kind) { .16f }).toInt(); p.strokeWidth = WIDTH.getOrElse(kind) { .5f } * density * if (small) .55f else 1f
            for (l in city.roads[kind]) {
                path.rewind(); path.moveTo((l[0] - left) / size, (l[1] - top) / size)
                for (i in 2 until l.size step 2) path.lineTo((l[i] - left) / size, (l[i + 1] - top) / size)
                k.drawPath(path, p)
            }
        }
        val luck = Random(7); val long = city.roads.take(4).flatten().map(::Line).filter { it.length > wide / 28 }.sortedByDescending { it.length }.take(90)
        lights = long.flatMap { l -> List((l.length / (wide / 14)).toInt().coerceIn(1, 5)) { Light(l, luck.nextFloat() * l.length, wide / 1500 * (1 + luck.nextFloat()) * if (luck.nextBoolean()) 1 else -1) } }.take(150)
    }
    private companion object { val STRENGTH = floatArrayOf(.95f, .88f, .7f, .5f, .34f, .24f, .18f); val WIDTH = floatArrayOf(2.4f, 2f, 1.6f, 1.1f, .8f, .6f, .5f) }
}

/** Plays the scenes. Knows nothing about screens; everything it needs is in the [Shot]. */
private class Film(private val dp: Float, private val sized: () -> Unit) {
    var demo: Demo? = null; var next: Backdrop? = null
    val calm get() = act == Act.ALONE || act == Act.QUIET || act == Act.CHOOSING
    private var back: Backdrop? = null
    private var act = Act.QUIET; private var key: Any? = null; private var t = 0f; private var clock = 0f
    private var light = 0f // how bright the whole picture is, for the change from one city to another
    private var cx = 0f; private var cy = 0f; private var cz = 0f
    private class Dot { var x = 0f; var y = 0f; var seen = 0f; var on = false; var letter = "" }
    private val me = Dot(); private val other = Dot()
    private var wayA: Line? = null; private var wayB: Line? = null; private var ways: Pair<List<Spot>, List<Spot>>? = null; private var waysReal: Boolean? = null
    private var goA = 0f; private var goB = 0f; private var trail = 0f; private var pulse = false
    private var px = 0f; private var py = 0f; private var place = 0f; private var party = -1f
    private var near = FloatArray(0); private var calling = false; private var knocked = false
    private val p = FloatArray(2); private val aim = FloatArray(3)

    /** One picture that tells the whole scene, for phones without animations. */
    fun still(s: Stage) { if (next != null) { back = next; next = null }; light = 1f; if (!script(s, STILL)) return; cx = aim[0]; cy = aim[1]; cz = aim[2]; me.seen = if (me.on) 1f else 0f; other.seen = if (other.on) 1f else 0f }

    /** Returns true at the moment that is worth a knock. */
    fun step(s: Stage, dt: Float): Boolean {
        clock += dt
        if (next != null) { light -= dt * 4; if (light <= 0) { light = 0f; back = next; next = null; cz = 0f } } else if (back != null) light = min(1f, light + dt * 1.6f)
        val now = listOf(s.shot.act, s.shot.place, s.shot.city, s.shot.wayA.size, s.shot.wayB.size)
        if (now != key) { key = now; t = 0f; knocked = false }
        // The scene begins when its city is there, not before.
        if (!script(s, t)) { t = 0f; return false }
        t += dt
        // The camera glides after its aim. In a new city it starts from high above.
        if (cz == 0f) { cx = aim[0]; cy = aim[1]; cz = aim[2] * .62f }
        val f = 1 - exp(-dt * if (act == Act.TOGETHER || act == Act.SETTLED) 2.4f else 3.2f)
        cx += (aim[0] - cx) * f; cy += (aim[1] - cy) * f; cz = exp(ln(cz) + (ln(aim[2]) - ln(cz)) * f)
        for (d in arrayOf(me, other)) d.seen += ((if (d.on) 1f else 0f) - d.seen) * (1 - exp(-dt * 5))
        for (l in back?.lights.orEmpty()) { l.at += l.speed * dt * 6; if (l.at > l.line.length) l.at -= l.line.length; if (l.at < 0) l.at += l.line.length }
        val beat = !knocked && party >= 0 && (act == Act.SETTLED || act == Act.TOGETHER); if (beat) knocked = true
        return beat
    }

    private var width = 1f; private var height = 1f
    /** Points the camera so that all of these are in the free part of the picture. [least] is the smallest width to show, in metres. */
    private fun frame(s: Stage, least: Float, vararg xy: Float) {
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (i in xy.indices step 2) { x0 = min(x0, xy[i]); x1 = max(x1, xy[i]); y0 = min(y0, xy[i + 1]); y1 = max(y1, xy[i + 1]) }
        val up = s.bar + 14 * dp; val down = max(s.open - s.words - 24 * dp, up + 90 * dp); val w = width * .74f
        aim[2] = min(w / max(x1 - x0, least), (down - up) / max(y1 - y0, least * .45f)).coerceAtLeast(1e-6f)
        aim[0] = (x0 + x1) / 2; aim[1] = (y0 + y1) / 2 - ((up + down) / 2 - height / 2) / aim[2]
    }

    /** Says for second [t] of the scene who is where and what the camera looks at. */
    private fun script(s: Stage, t: Float): Boolean {
        val d = demo ?: return false; val b = back ?: return false; val o = s.shot
        // While another city is on its way, the old scene goes on.
        if ((o.city ?: d.city) !== b.city || height <= 1f || s.open < 1f) return false
        act = o.act; me.letter = o.me; other.letter = o.friend; calling = false; party = -1f; pulse = false; trail = 0f; place = 0f
        val still = t == STILL; val c = b.city; val real = o.city != null && o.a != null
        if (ways?.first !== o.wayA || ways?.second !== o.wayB || waysReal != real) {
            ways = o.wayA to o.wayB; waysReal = real
            fun line(w: List<Spot>) = if (w.size < 2) null else Line(FloatArray(w.size * 2) { val q = w[it / 2]; if (it % 2 == 0) c.x(q) else c.y(q) })
            wayA = if (real) line(o.wayA) else Line(d.a); wayB = if (real) line(o.wayB) else Line(d.b)
        }
        val ax = if (real) c.x(o.a!!) else d.a[0]; val ay = if (real) c.y(o.a!!) else d.a[1]
        val bx = if (real) o.b?.let { c.x(it) } ?: ax else d.b[0]; val by = if (real) o.b?.let { c.y(it) } ?: ay else d.b[1]
        px = o.place?.takeIf { real }?.let { c.x(it) } ?: d.x; py = o.place?.takeIf { real }?.let { c.y(it) } ?: d.y
        val apart = hypot(bx - ax, by - ay)
        if (near.size != o.near.size * 2) near = FloatArray(o.near.size * 2)
        o.near.forEachIndexed { i, q -> near[2 * i] = c.x(q); near[2 * i + 1] = c.y(q) }
        fun put(z: Dot, x: Float, y: Float) { z.x = x; z.y = y; z.on = true }
        fun ride(z: Dot, w: Line?, part: Float, x: Float, y: Float) { if (w == null) put(z, x + (px - x) * part, y + (py - y) * part) else { w.at(w.length * part, p); put(z, p[0], p[1]) } }

        when (act) {
            Act.MEETING -> {
                val u = if (still) 4.7f else t % 13f; val go = ease(span(u, .6f, 8.6f))
                ride(me, wayA, go, ax, ay); ride(other, wayB, go, bx, by); goA = go; goB = go; trail = 1 - span(u, 11.6f, 12.6f); place = trail
                if (u > 8.3f && u < 12.6f) party = u - 8.3f
                me.on = u < 12.4f && u > .1f; other.on = me.on
                val close = ease(span(u, 6.5f, 9.5f)) * (1 - ease(span(u, 11.4f, 12.8f)))
                frame(s, apart * .5f, ax + (px - ax) * close * .72f, ay + (py - ay) * close * .72f, bx + (px - bx) * close * .72f, by + (py - by) * close * .72f)
            }
            Act.ALONE, Act.QUIET -> {
                put(me, ax, ay); other.on = false
                frame(s, 9_000f, ax + if (still) 0f else sin(clock / 9) * 900, ay + if (still) 0f else cos(clock / 11) * 500)
            }
            Act.CALLING -> { put(me, ax, ay); other.on = false; calling = true; frame(s, 6_500f, ax, ay) }
            Act.CHOOSING -> {
                put(me, ax, ay); if (o.b != null || !real) put(other, bx, by) else other.on = false
                place = if (o.place != null) 1f else 0f; goA = 1f; goB = 1f; trail = if (o.place != null) .42f else 0f; pulse = !still && o.place != null
                if (o.place != null) frame(s, 1_500f, ax, ay, bx, by, px, py) else frame(s, 1_500f, ax, ay, bx, by)
            }
            Act.SETTLED -> {
                put(me, ax, ay); put(other, bx, by); val go = if (still) 1f else ease(span(t, .5f, 3f)); goA = go; goB = go; trail = 1f; place = if (go > .98f) 1f else .35f
                if (go > .985f) party = if (still) 1.2f else t - 2.8f
                val close = if (still) 0f else ease(span(t, 3.6f, 6.4f)) * .62f
                frame(s, 1_600f, ax + (px - ax) * close, ay + (py - ay) * close, bx + (px - bx) * close, by + (py - by) * close, px, py)
            }
            Act.TOGETHER -> {
                val go = if (still) 1f else .62f + .38f * ease(span(t, .2f, 2.6f)); ride(me, wayA, go, ax, ay); ride(other, wayB, go, bx, by); goA = go; goB = go; trail = 1f; place = 1f
                if (go > .985f) party = if (still) 1.4f else t - 2.3f
                val wide = max(apart * .8f, 1_800f)
                frame(s, if (still) wide * .5f else wide * (1 - .62f * ease(span(t, .8f, 3.4f))), px, py)
            }
        }
        if (act == Act.QUIET) me.on = false
        return true
    }

    // --- drawing ---

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = 17 * dp; isFakeBoldText = true }
    private val halo = Bitmap.createBitmap(128, 128, Bitmap.Config.ALPHA_8).also { b -> Canvas(b).drawCircle(64f, 64f, 64f, Paint().apply { shader = RadialGradient(64f, 64f, 64f, 0xAA000000.toInt(), 0, Shader.TileMode.CLAMP) }) }
    private val path = Path(); private val eye = Line.Eye(); private val box = android.graphics.RectF()
    private var shade: Shader? = null; private var shadeFor = 0f to 0f

    private fun colour(p: Paint, c: Int, a: Float) { p.color = c; p.alpha = ((c ushr 24) * (a * light).coerceIn(0f, 1f)).toInt() }

    fun draw(k: Canvas, w: Float, h: Float, s: Stage) {
        val fresh = height != h; width = w; height = h
        k.drawColor(NIGHT)
        if (fresh) sized()
        val b = back ?: return
        if (cz == 0f || s.open < 1f) return
        k.save(); k.clipRect(0f, 0f, w, min(h, s.open + 40 * dp)); k.translate(0f, -min(s.scrolled, s.open) * .42f)
        val eye = eye; eye.cx = cx; eye.cy = cy; eye.cz = cz; eye.w = w; eye.h = h
        fun sx(x: Float) = eye.x(x)
        fun sy(y: Float) = eye.y(y)
        fun roads(c: Int, a: Float) { colour(paint, c, a); k.save(); k.translate(sx(b.left), sy(b.top)); k.scale(b.size * cz, b.size * cz); k.drawBitmap(b.image, 0f, 0f, paint); k.restore() }
        roads(ROAD, .92f)

        for (l in b.lights) {
            l.line.at(l.at, p); val x = sx(p[0]); val y = sy(p[1])
            if (x > 0 && x < w && y > 0 && y < s.open) { colour(paint, if (l.speed > 0) LAMP else REAR, .85f); k.drawCircle(x, y, 1.5f * dp, paint) }
        }

        if (trail > 0) for ((line, go, c) in arrayOf(Triple(wayB, goB, RED), Triple(wayA, goA, YELLOW))) {
            line ?: continue
            line.part(0f, line.length * go, path, p, eye)
            for (i in 0..2) { stroke.strokeWidth = GLOW[i] * dp; colour(stroke, c, GLOWS[i] * trail); k.drawPath(path, stroke) }
            // While they choose, light runs along the way to the best place.
            if (pulse) { val at = (clock / 3.4f) % 1.25f; line.part(line.length * (at - .16f).coerceIn(0f, 1f), line.length * at.coerceIn(0f, 1f), path, p, eye); stroke.strokeWidth = 5 * dp; colour(stroke, c, 1f); k.drawPath(path, stroke) }
        }

        for (i in near.indices step 2) if (near[i] != px || near[i + 1] != py) {
            val beat = .55f + .45f * sin(clock * 2 + i); val x = sx(near[i]); val y = sy(near[i + 1])
            glow(k, x, y, 16 * dp, GREEN, .8f * beat); colour(paint, WHITE, .95f); k.drawCircle(x, y, 4.6f * dp, paint); colour(paint, GREEN, 1f); k.drawCircle(x, y, 3.2f * dp, paint)
        }
        if (calling) for (i in 0..3) { val u = (clock / 4.4f + i / 4f) % 1f; stroke.strokeWidth = 2.2f * dp; colour(stroke, YELLOW, (1 - u) * .75f); k.drawCircle(sx(me.x), sy(me.y), (20 + u * 150) * dp, stroke) }

        if (party >= 0) {
            val x = sx(px); val y = sy(py)
            // Light runs through the streets, away from where they met.
            if (act != Act.SETTLED || party < 2.6f) { val u = (party / 3.4f) % 1f; val r = u * hypot(w, s.open); path.rewind(); path.addCircle(x, y, r, Path.Direction.CW); path.addCircle(x, y, max(0f, r - 120 * dp), Path.Direction.CCW); k.save(); k.clipPath(path); roads(if (act == Act.SETTLED) MINT else YELLOW, 1 - u); k.restore() }
            for (i in 0..2) { val u = ((party + i * .85f) / 2.6f) % 1f; if (act == Act.SETTLED && party > 4f) break; stroke.strokeWidth = 3 * dp; colour(stroke, MINT, (1 - u) * .9f); k.drawCircle(x, y, (16 + u * 120) * dp, stroke) }
        }
        val pop = if (party in 0f..0.6f) 1 + .6f * sin(party / .6f * PI.toFloat()) else 1f
        if (place > 0) glow(k, sx(px), sy(py), 44 * dp * pop, GREEN, place)
        for ((d, c) in arrayOf(other to RED, me to YELLOW)) if (d.seen > .01f && (d === me || d.seen > .9f)) glow(k, sx(d.x), sy(d.y), 52 * dp, c, d.seen)
        if (place > 0) {
            val x = sx(px); val y = sy(py)
            colour(paint, WHITE, place); k.drawCircle(x, y, 12.5f * dp * pop, paint); colour(paint, GREEN, place); k.drawCircle(x, y, 9.5f * dp * pop, paint)
        }
        // Side by side when they meet, not on top of each other.
        val beside = if (act == Act.TOGETHER || act == Act.MEETING) span(goA, .93f, 1f) * 19 * dp else 0f
        for ((d, c, ink) in arrayOf(Triple(other, RED, WHITE), Triple(me, YELLOW, NIGHT))) if (d.seen > .01f) {
            val far = (1 - d.seen) * if (d === other) 180 * dp else 0f // the friend comes flying in
            val x = sx(d.x) + (if (d === me) -beside else beside) + far; val y = sy(d.y) - far * .6f; val r = 15.5f * dp * (.6f + .4f * d.seen)
            if (d === other && d.seen <= .9f) glow(k, x, y, 52 * dp, c, d.seen); colour(paint, WHITE, d.seen); k.drawCircle(x, y, r + 2.6f * dp, paint); colour(paint, c, d.seen); k.drawCircle(x, y, r, paint)
            if (d.letter.isNotEmpty()) { colour(text, ink, d.seen); k.drawText(d.letter, x, y - (text.ascent() + text.descent()) / 2, text) }
        }
        k.restore()

        // Words stand on dark ground.
        val from = max(0f, s.open - s.words - 70 * dp)
        if (shade == null || shadeFor != from to s.open) { shadeFor = from to s.open; shade = LinearGradient(0f, from, 0f, s.open, 0x0017153B, 0xF217153B.toInt(), Shader.TileMode.CLAMP) }
        if (s.words > 0) { paint.color = WHITE; paint.shader = shade; k.drawRect(0f, from, w, s.open + 40 * dp, paint); paint.shader = null }
        val gone = (s.scrolled / max(1f, s.open)).coerceIn(0f, 1f) * .7f
        if (gone > 0) { paint.color = NIGHT; paint.alpha = (255 * gone).toInt(); k.drawRect(0f, 0f, w, h, paint) }
    }

    private fun glow(k: Canvas, x: Float, y: Float, r: Float, c: Int, a: Float) { colour(paint, c, a * .8f); box.set(x - r, y - r, x + r, y + r); k.drawBitmap(halo, null, box, paint) }

    private companion object {
        const val STILL = 1e6f
        const val NIGHT = 0xFF17153B.toInt(); const val ROAD = 0xFF8E86F0.toInt(); const val YELLOW = 0xFFFFC93C.toInt(); const val RED = 0xFFE8452C.toInt(); const val GREEN = 0xFF1F9D6B.toInt()
        const val MINT = 0xFF4FD39B.toInt(); const val WHITE = 0xFFFFFFFF.toInt(); const val LAMP = 0xFFFFE9B0.toInt(); const val REAR = 0xFFFF8E79.toInt()
        val GLOW = floatArrayOf(15f, 8f, 4f); val GLOWS = floatArrayOf(.16f, .3f, 1f)
    }
}
