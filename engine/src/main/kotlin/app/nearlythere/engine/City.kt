package app.nearlythere.engine

import kotlin.math.cos

/**
 * Real roads as strokes on a flat sheet, for the picture behind the screens. [roads] holds one list for each kind of road, the biggest first;
 * a stroke is x, y, x, y… in metres east and south of [origin].
 */
class City(val origin: Spot, val roads: List<List<FloatArray>>) {
    private val squeeze = cos(Math.toRadians(origin.lat)) * METRES
    fun x(lon: Double) = ((lon - origin.lon) * squeeze).toFloat()
    fun y(lat: Double) = ((origin.lat - lat) * METRES).toFloat()
    fun x(s: Spot) = x(s.lon)
    fun y(s: Spot) = y(s.lat)
    private companion object { const val METRES = 111_195.0 }
}
