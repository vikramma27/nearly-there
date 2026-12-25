package app.nearlythere.engine

import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** One point on the map. The confirmed venue's Spot is stored once and handed on unchanged, so navigation always opens the same place. */
data class Spot(val lat: Double, val lon: Double) {
    init { require(lat in -90.0..90.0 && lon in -180.0..180.0) { "not a place on earth" } }

    /** Always with a dot and six decimals, also on phones set to a language that writes decimals with a comma or its own digits. */
    fun text(): String = String.format(Locale.ROOT, "%.6f,%.6f", lat, lon)
}

fun metres(a: Spot, b: Spot): Double {
    val p = Math.PI / 180
    val h = sin((b.lat - a.lat) * p / 2).let { it * it } + cos(a.lat * p) * cos(b.lat * p) * sin((b.lon - a.lon) * p / 2).let { it * it }
    return 2 * 6_371_000 * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

enum class Mode { TWO_WHEELER, CAR, WALK, TRANSIT }
