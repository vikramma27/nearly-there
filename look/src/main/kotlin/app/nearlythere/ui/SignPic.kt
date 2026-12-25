package app.nearlythere.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import app.nearlythere.engine.Sign
import kotlin.math.cos
import kotlin.math.sin

/** The road drawn as one sees it: at a fork both roads, the one to take thick, the other pale. */
@Composable
fun SignPic(kind: Sign.Kind, exit: Int, modifier: Modifier = Modifier, ink: Color = Ink.night) = Canvas(modifier) {
    val u = size.minDimension / 100; val pale = ink.copy(alpha = .28f)
    fun path(vararg p: Float) = Path().apply { moveTo(p[0] * u, p[1] * u); var i = 2; while (i < p.size) { if (p.size - i >= 6) { cubicTo(p[i] * u, p[i + 1] * u, p[i + 2] * u, p[i + 3] * u, p[i + 4] * u, p[i + 5] * u); i += 6 } else { lineTo(p[i] * u, p[i + 1] * u); i += 2 } } }
    fun road(p: Path, on: Boolean) = drawPath(p, if (on) ink else pale, style = Stroke((if (on) 12f else 8f) * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    fun tip(x: Float, y: Float, degrees: Float) { val a = Math.toRadians(degrees.toDouble()); fun at(f: Float, side: Float) = Offset(((x + sin(a) * f + cos(a) * side) * u).toFloat(), ((y - cos(a) * f + sin(a) * side) * u).toFloat())
    drawPath(Path().apply { at(17f, 0f).let { moveTo(it.x, it.y) }; at(-5f, 17f).let { lineTo(it.x, it.y) }; at(0f, 0f).let { lineTo(it.x, it.y) }; at(-5f, -17f).let { lineTo(it.x, it.y) }; close() }, ink) }
    when (kind) {
        Sign.Kind.UP, Sign.Kind.BELOW -> {
            // Seen from the side: the flyover climbs away from the ground on its pillars.
            val up = kind == Sign.Kind.UP
            for (x in listOf(54f, 72f)) drawLine(if (up) ink.copy(alpha = .55f) else pale, Offset(x * u, (if (x < 60) 44f else 34f) * u), Offset(x * u, 72f * u), 4 * u)
            road(path(8f, 82f, 34f, 82f, 40f, 30f, 72f, 28f), up); road(path(8f, 82f, 74f, 82f), !up)
            if (up) tip(75f, 28f, 90f) else tip(77f, 82f, 90f)
        }
        Sign.Kind.DOWN, Sign.Kind.OVER -> {
            val down = kind == Sign.Kind.DOWN
            road(path(8f, 26f, 34f, 26f, 40f, 78f, 72f, 80f), down); road(path(8f, 26f, 74f, 26f), !down)
            if (down) tip(75f, 80f, 90f) else tip(77f, 26f, 90f)
        }
        Sign.Kind.ROUNDABOUT -> {
            drawCircle(pale, 22 * u, Offset(50 * u, 46 * u), style = Stroke(9 * u)); road(path(50f, 94f, 50f, 68f), true)
            // In India one goes round clockwise: first way out to the left.
            val out = when (exit) { 1 -> 270f; 2 -> 0f; 3 -> 90f; else -> 150f }
            drawArc(ink, 90f, ((out + 180 + 360) % 360).let { if (it == 0f) 360f else it }, false, Offset(28 * u, 24 * u), Size(44 * u, 44 * u), style = Stroke(12 * u, cap = StrokeCap.Round))
            val a = Math.toRadians(out.toDouble()); fun at(r: Double) = Offset(((50 + sin(a) * r) * u).toFloat(), ((46 - cos(a) * r) * u).toFloat())
            drawLine(ink, at(22.0), at(32.0), 12 * u, StrokeCap.Round); tip((50 + sin(a) * 32).toFloat(), (46 - cos(a) * 32).toFloat(), out)
        }
        Sign.Kind.U_TURN -> { road(Path().apply { moveTo(30 * u, 92 * u); lineTo(30 * u, 38 * u); cubicTo(30 * u, 10 * u, 72 * u, 10 * u, 72 * u, 38 * u); lineTo(72 * u, 60 * u) }, true); tip(72f, 64f, 180f) }
        Sign.Kind.ARRIVE -> { drawCircle(Ink.green, 34 * u, Offset(50 * u, 42 * u)); drawPath(Path().apply { moveTo(34 * u, 70 * u); lineTo(50 * u, 96 * u); lineTo(66 * u, 70 * u); close() }, Ink.green); drawCircle(Color.White, 13 * u, Offset(50 * u, 42 * u)) }
        Sign.Kind.KEEP_LEFT, Sign.Kind.KEEP_RIGHT -> { val m = if (kind == Sign.Kind.KEEP_LEFT) -1 else 1; fun x(v: Float) = 50 + m * v
        road(path(50f, 92f, 50f, 60f, x(-26f), 56f, x(-26f), 22f), false); road(path(50f, 92f, 50f, 60f, x(26f), 56f, x(26f), 26f), true); tip(x(26f), 24f, 0f) }
        else -> {
            val turn = when (kind) { Sign.Kind.LEFT -> -90f; Sign.Kind.RIGHT -> 90f; Sign.Kind.SLIGHT_LEFT -> -42f; Sign.Kind.SLIGHT_RIGHT -> 42f; Sign.Kind.SHARP_LEFT -> -140f; else -> 140f }
            val m = if (turn < 0) -1 else 1; val from = 50f - m * 14; val a = Math.toRadians(turn.toDouble()); val ex = from + (sin(a) * 38).toFloat(); val ey = 48f - (cos(a) * 32).toFloat()
            road(path(from, 92f, from, 52f), true); road(Path().apply { moveTo(from * u, 54 * u); quadraticTo(from * u, 48 * u, ex * u, ey * u) }, true); tip(ex, ey, turn)
        }
    }
}
