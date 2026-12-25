package app.nearlythere.watch

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import app.nearlythere.engine.Eta
import app.nearlythere.engine.Glance
import app.nearlythere.ui.Ink
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Seconds that go on with every picture of the screen. They stand still when the arm is down or the person has switched movement off. */
@Composable
private fun time(still: Boolean): State<Float> {
    val c = LocalContext.current; val calm = remember { Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    return produceState(0f, still) { if (!still && !calm) { val from = withFrameNanos { it } - (value * 1e9f).toLong(); while (true) withFrameNanos { value = (it - from) / 1e9f } } }
}

// --- the way ahead ---

/** The eye floats behind and above the person and looks down on the road. */
private class Eye(val w: Float, val h: Float) {
    private val c = cos(TILT); private val s = sin(TILT); private val f = h * .92f
    fun depth(y: Float, z: Float) = (y + BACK) * c - (z - UP) * s
    fun at(x: Float, y: Float, z: Float): Offset { val v = z - UP; val d = y + BACK; val far = (d * c - v * s).coerceAtLeast(4f); return Offset(w / 2 + x * f / far, h * .665f - (d * s + v * c) * f / far) }
    private companion object { const val UP = 40f; const val BACK = 46f; const val TILT = .56f }
}

@Composable
fun Way3D(turn: Glance.Turn, at: Long, asleep: Boolean) {
    val t by time(asleep); val now by rememberUpdatedState(turn); val since by rememberUpdatedState(at)
    // Heights are drawn larger than they are: on a screen as small as this one has to see at a glance which road goes up.
    val ink = if (asleep) Color.White else Ink.yellow
    Canvas(Modifier.fillMaxSize()) {
        val g = now; val on = if (asleep) 0f else { t; g.speed * ((SystemClock.elapsedRealtime() - since) / 1000f).coerceIn(0f, 2f) }
        // Heights count from the person. On a flyover the street is therefore below zero, and so is the ground of the picture. Inside an underpass all is flat.
        val deep = g.above < -1; val low = if (deep) 0f else -g.above; fun even(a: Glance.Ahead) = if (deep) Glance.Ahead(a.x, a.y, FloatArray(a.size), a.back) else a
        val eye = Eye(size.width, size.height); val ahead = even(g.ahead.after(on)); val other = even(g.other.after(on, g.ahead)); val left = g.left - on
        if (!asleep) {
            drawRect(Brush.verticalGradient(0f to Color.Black, .4f to Color(0xFF14113A), 1f to Color(0xFF1E1A52)))
            // Lines on the ground run past at the speed of the person.
            for (i in 0..11) { val y = i * 24f - 34 + (left % 24f + 24) % 24f; val a = eye.at(-160f, y, low * TALL); val b = eye.at(160f, y, low * TALL); drawLine(Color(0xFF4A44A0).copy(alpha = (.42f - y / 700).coerceIn(.04f, .42f)), a, b, 1.2f) }
            for (i in -5..5) drawLine(Color(0xFF4A44A0).copy(alpha = .22f), eye.at(i * 26f, -34f, low * TALL), eye.at(i * 26f, 260f, low * TALL), 1.2f)
        }
        if (other.size > 1) ribbon(eye, other, 8f, Color(0xFF8B85D6), Color(0xFF514A9C), asleep, null, low)
        if (ahead.size > 1) ribbon(eye, ahead, 9.5f, ink, Color(0xFFB07F10), asleep, left, low)
        // The upper part fades out, because the sign stands there.
        if (!asleep) drawRect(Brush.verticalGradient(0f to Color.Black, .3f to Color.Black.copy(alpha = .82f), .47f to Color.Transparent), size = Size(size.width, size.height * .5f))
        person(eye, asleep, t)
        // The rest of the way to the turn, as a ring that closes.
        val r = 3.2f * density; val part = (1 - g.metres.coerceIn(0, 500) / 500f)
        if (!asleep) { drawArc(Color.White.copy(alpha = .1f), 0f, 360f, false, Offset(r, r), Size(size.width - 2 * r, size.height - 2 * r), style = Stroke(1.4f * r)); drawArc(ink, -90f, 360 * part, false, Offset(r, r), Size(size.width - 2 * r, size.height - 2 * r), style = Stroke(1.4f * r, cap = StrokeCap.Round)) }
    }
}

/** A road as a band. Where it is up in the air it has a side, pillars and a shadow, below the ground it is only a hint. */
private fun DrawScope.ribbon(eye: Eye, a: Glance.Ahead, wide: Float, ink: Color, side: Color, asleep: Boolean, left: Float?, low: Float) {
    val n = a.size; val lx = FloatArray(n); val ly = FloatArray(n); val rx = FloatArray(n); val ry = FloatArray(n)
    for (i in 0 until n) { val p = maxOf(0, i - 1); val q = minOf(n - 1, i + 1); val dx = a.x[q] - a.x[p]; val dy = a.y[q] - a.y[p]; val l = hypot(dx, dy).coerceAtLeast(.01f); lx[i] = a.x[i] - dy / l * wide / 2; ly[i] = a.y[i] + dx / l * wide / 2; rx[i] = a.x[i] + dy / l * wide / 2; ry[i] = a.y[i] - dx / l * wide / 2 }
    val ground = low * TALL
    fun quad(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float, x4: Float, y4: Float, z4: Float, c: Color) {
        val path = Path().apply { eye.at(x1, y1, z1).let { moveTo(it.x, it.y) }; eye.at(x2, y2, z2).let { lineTo(it.x, it.y) }; eye.at(x3, y3, z3).let { lineTo(it.x, it.y) }; eye.at(x4, y4, z4).let { lineTo(it.x, it.y) }; close() }
        if (asleep) drawPath(path, c, style = Stroke(1.5f)) else drawPath(path, c)
    }
    for (i in n - 2 downTo 0) {
        if (eye.depth(a.y[i], a.z[i]) < 8 || eye.depth(a.y[i + 1], a.z[i + 1]) < 8) continue
        val z = a.z[i] * TALL; val w = a.z[i + 1] * TALL; val far = (1 - a.y[i] / 330f).coerceIn(.25f, 1f)
        if (z > ground + 1.5f || w > ground + 1.5f) {
            if (!asleep) quad(lx[i], ly[i], ground, lx[i + 1], ly[i + 1], ground, rx[i + 1], ry[i + 1], ground, rx[i], ry[i], ground, Color.Black.copy(alpha = .45f))
            if (i % 3 == 0) { val c = if (asleep) Color.Gray else Color(0xFF6A62BE); drawLine(c, eye.at(a.x[i], a.y[i], ground), eye.at(a.x[i], a.y[i], z), 3.2f * size.height / eye.depth(a.y[i], 0f)) }
            if (!asleep) { quad(lx[i], ly[i], z, lx[i + 1], ly[i + 1], w, lx[i + 1], ly[i + 1], w - 2.6f, lx[i], ly[i], z - 2.6f, side); quad(rx[i], ry[i], z, rx[i + 1], ry[i + 1], w, rx[i + 1], ry[i + 1], w - 2.6f, rx[i], ry[i], z - 2.6f, side) }
        }
        val below = z < ground - 1.5f
        val c = if (asleep) (if (left == null) Color.DarkGray else ink) else lerp(Color(0xFF14113A), ink, far).copy(alpha = if (below) .5f else 1f)
        if (below) quad(lx[i], ly[i], ground, lx[i + 1], ly[i + 1], ground, rx[i + 1], ry[i + 1], ground, rx[i], ry[i], ground, c.copy(alpha = if (i % 2 == 0) .55f else .2f))
        else {
            // Each piece reaches a little under the one behind it. Otherwise a fine line shows at every joint.
            val dx = a.x[i + 1] - a.x[i]; val dy = a.y[i + 1] - a.y[i]; val l = hypot(dx, dy).coerceAtLeast(.01f) / .5f; val ex = dx / l; val ey = dy / l
            quad(lx[i], ly[i], z, lx[i + 1] + ex, ly[i + 1] + ey, w, rx[i + 1] + ex, ry[i + 1] + ey, w, rx[i], ry[i], z, c)
        }
    }
    // Small arrows on the way, fixed to the road, so that they come towards the person.
    if (left != null && !asleep) for (k in 0..9) {
        val m = k * 26f + (left % 26f + 26) % 26f + 4; val i = ((a.back + m) / Glance.Ahead.STEP).toInt(); if (i + 1 >= n || a.z[i] < low - 1) continue
        val z = a.z[i] * TALL + .1f; val dx = a.x[i + 1] - a.x[i]; val dy = a.y[i + 1] - a.y[i]; val l = hypot(dx, dy).coerceAtLeast(.01f); val fx = dx / l; val fy = dy / l; val o = (a.back + m) / Glance.Ahead.STEP - i; val x = a.x[i] + dx * o; val y = a.y[i] + dy * o
        val p = Path().apply { eye.at(x - fy * 2.6f - fx * 2, y + fx * 2.6f - fy * 2, z).let { moveTo(it.x, it.y) }; eye.at(x + fx * 1.6f, y + fy * 1.6f, z).let { lineTo(it.x, it.y) }; eye.at(x + fy * 2.6f - fx * 2, y - fx * 2.6f - fy * 2, z).let { lineTo(it.x, it.y) } }
        drawPath(p, Ink.night.copy(alpha = (.75f - m / 340).coerceIn(.12f, .75f)), style = Stroke((1.3f * size.height * .92f / eye.depth(y, z)).coerceAtLeast(1f), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
private const val TALL = 1.7f

private fun DrawScope.person(eye: Eye, asleep: Boolean, t: Float) {
    val c = eye.at(0f, 0f, 0f); val k = (t % 1.8f) / 1.8f
    if (!asleep) { val r = size.width * (.05f + .09f * k); drawOval(Color.White.copy(alpha = .4f * (1 - k)), Offset(c.x - r, c.y - r * .6f), Size(2 * r, 1.2f * r)) }
    fun shape(z: Float) = Path().apply { listOf(0f to 9f, 6.4f to -7f, 0f to -3.6f, -6.4f to -7f).forEachIndexed { i, (x, y) -> eye.at(x, y, z).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }; close() }
    if (asleep) return drawPath(shape(1f), Color.White, style = Stroke(2.5f, join = StrokeJoin.Round))
    for (i in 0..5) drawPath(shape(i * .35f), Color(0xFF9C2717))
    drawPath(shape(2.2f), Ink.red); drawPath(shape(2.2f), Color.White, style = Stroke(size.width * .009f, join = StrokeJoin.Round))
}

// --- two lights ---

/** Remembers how long each of the two had to go at most since the trip began. */
class Race {
    private var place = ""; private var mine = 0; private var theirs = 0
    fun take(g: Glance) { if (g.place != place || g.phase != Glance.Phase.TRIP) { place = g.place; mine = 0; theirs = 0 }; mine = maxOf(mine, g.mine?.seconds ?: 0); theirs = maxOf(theirs, g.theirs?.seconds ?: 0) }
    /** From the start at 0 to the place at 1. The longer way fills the ring, the shorter one starts part of the way up. */
    fun part(me: Boolean, e: Eta?): Float? { val most = maxOf(mine, theirs, 60); return e?.let { (1 - it.seconds / most.toFloat()).coerceIn(0f, 1f) } }
}

@Composable
fun Lights(mine: Float?, theirs: Float?, how: Glance.How, asleep: Boolean) {
    val t by time(asleep); val a by animateFloatAsState(mine ?: 0f, tween(1400, easing = FastOutSlowInEasing), label = "me"); val b by animateFloatAsState(theirs ?: 0f, tween(1400, easing = FastOutSlowInEasing), label = "friend")
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2 - 9 * density; val m = Offset(size.width / 2, size.height / 2); val sweep = 158f
        // Both start at the bottom. The place is at the top.
        fun at(part: Float, side: Int): Offset { val g = (180 + side * (22 + part * (sweep - 6))) * PI / 180; return Offset(m.x + (sin(g) * r).toFloat(), m.y - (cos(g) * r).toFloat()) }
        fun light(part: Float?, side: Int, ink: Color, live: Boolean) {
            val box = Size(2 * r, 2 * r); val o = Offset(m.x - r, m.y - r); val from = 90f + side * 22
            drawArc(Color.White.copy(alpha = .13f), from, side * (sweep - 6), false, o, box, style = Stroke(4 * density, cap = StrokeCap.Round))
            if (part == null) return
            if (asleep) { drawCircle(Color.White, 5 * density, at(part, side), style = Stroke(2f)); return }
            for (i in 0..15) { val f = i / 16f; drawArc(ink.copy(alpha = .12f + .88f * f * f), from + side * (sweep - 6) * part * f, side * (sweep - 6) * part / 16f + side * .5f, false, o, box, style = Stroke(5.5f * density, cap = StrokeCap.Butt)) }
            val p = at(part, side); val beat = if (live) .5f + .5f * sin(t * 3.2f) else 0f
            drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = .75f), ink.copy(alpha = 0f)), p, (13 + 5 * beat) * density), (13 + 5 * beat) * density, p); drawCircle(Color.White, 4.2f * density, p)
        }
        light(mine, 1, Ink.yellow, true); light(theirs, -1, Ink.red, how == Glance.How.MOVING)
        bubble(Offset(m.x, m.y - r + 11 * density), 27 * density, if (asleep) 0f else t, true, asleep)
    }
}

// --- the bubble of the app's icon ---

/** A speech bubble that is a map pin. The two dots in it are the two people: they look around, and stand close when there is a place. */
private fun DrawScope.bubble(c: Offset, w: Float, t: Float, close: Boolean, asleep: Boolean) {
    val u = w / 50; fun p(x: Float, y: Float) = Offset(c.x + x * u, c.y + y * u)
    val body = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(p(-25f, -24f).x, p(-25f, -24f).y, p(25f, 9f).x, p(25f, 9f).y, CornerRadius(8 * u))); val a = p(-8.5f, 8.5f); moveTo(a.x, a.y); p(0f, 20.5f).let { lineTo(it.x, it.y) }; p(8.5f, 8.5f).let { lineTo(it.x, it.y) }; close() }
    if (asleep) { drawPath(body, Color.White, style = Stroke(1.6f)); return }
    drawPath(body, Ink.yellow); val look = sin(t * .9f) * 2.4f; val gap = if (close) 6.6f else 7.5f + 3.5f * (1 + sin(t * .7f)); val hop = kotlin.math.abs(sin(t * 2.6f)) * 1.8f
    drawCircle(Ink.red, 4.3f * u, p(-gap + look, -7.5f - hop)); drawCircle(Ink.night, 4.3f * u, p(gap + look, -7.5f - (1.8f - hop)))
}

@Composable
fun Bubble(modifier: Modifier, close: Boolean, asleep: Boolean) {
    val t by time(asleep)
    Canvas(modifier) {
        val lift = if (asleep) 0f else sin(t * 1.8f) * 2.5f * density; val s = (1 - lift / (12 * density)) * size.width * .2f
        if (!asleep) drawOval(Ink.green, Offset(size.width / 2 - s, size.height * .9f - s * .3f), Size(2 * s, .6f * s))
        bubble(Offset(size.width / 2, size.height * .5f - lift), size.width * .86f, t, close, asleep)
    }
}

// --- arrived ---

/** Fireworks over the bubble when both are there. One small one when the friend is still on the way. */
@Composable
fun Burst(both: Boolean, asleep: Boolean) {
    val t by time(asleep)
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height * .31f)
        if (!asleep) for (n in 0 until if (both) 4 else 1) {
            val round = 2.6f; val k = ((t + n * .65f) % round) / round; val seed = n * 7 + (t / round).toInt(); val o = if (n == 0) c else Offset(size.width * (.24f + .52f * ((seed * 37) % 100) / 100f), size.height * (.2f + .26f * ((seed * 61) % 100) / 100f)); val far = size.width * (if (both) .34f else .24f) * (1 - (1 - k) * (1 - k) * (1 - k))
            for (i in 0 until 18) { val g = i * 2 * PI / 18 + n; val l = far * if (i % 2 == 0) 1f else .68f; val p = Offset(o.x + (cos(g) * l).toFloat(), o.y + (sin(g) * l).toFloat() + k * k * size.height * .06f); drawCircle(listOf(Ink.yellow, Ink.red, Color.White, Ink.green)[i % 4].copy(alpha = (1 - k).coerceIn(0f, 1f)), (3.4f - 2 * k) * density, p) }
        }
        bubble(c, size.width * .3f, if (asleep) 0f else t, true, asleep)
    }
}
