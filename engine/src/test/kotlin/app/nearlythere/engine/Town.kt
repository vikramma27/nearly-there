package app.nearlythere.engine

import java.io.ByteArrayOutputStream

/** Draws small made-up towns for the tests, in the same format as the real road file. */
class Town {
    private val places = mutableListOf<Spot>(); private val roads = mutableListOf<IntArray>()

    fun place(lat: Double, lon: Double): Int { places += Spot(lat, lon); return places.size - 1 }
    fun road(a: Int, b: Int, metres: Int = metres(places[a], places[b]).toInt(), kind: Int = SECONDARY): Town { roads += intArrayOf(a, b, metres, kind); return this }

    fun bytes(): ByteArray {
        val out = ByteArrayOutputStream()
        fun u32(n: Int) = repeat(4) { out.write(n ushr (8 * it)) }
        fun varint(v: Int) { var n = v; while (n > 127) { out.write(n and 127 or 128); n = n ushr 7 }; out.write(n) }
        fun zigzag(n: Int) = varint(if (n >= 0) n shl 1 else (-n shl 1) - 1)
        out.write("NTR1".toByteArray()); u32(places.size); u32(roads.size)
        var y = 0; var x = 0
        for (p in places) { val a = Math.round(p.lat * 1e5).toInt(); val b = Math.round(p.lon * 1e5).toInt(); zigzag(a - y); zigzag(b - x); y = a; x = b }
        var last = 0
        for ((s, e, d, k) in roads.sortedBy { it[0] }) { varint(s - last); zigzag(e - s); varint(d); out.write(k); last = s }
        return out.toByteArray()
    }
    fun build() = Roads.parse(bytes())

    companion object {
        const val MOTORWAY = 0; const val SECONDARY = 3; const val RESIDENTIAL = 6
        const val NO_BACK = 16; const val NO_MOTOR = 32; const val NO_FOOT = 64

        /** A square net of streets with [n] by [n] corners, [step] degrees apart. */
        fun net(n: Int, step: Double = .005, lat: Double = 13.0, lon: Double = 80.0) = Town().apply {
            for (i in 0 until n) for (j in 0 until n) place(lat + i * step, lon + j * step)
            for (i in 0 until n) for (j in 0 until n) { if (j + 1 < n) road(i * n + j, i * n + j + 1); if (i + 1 < n) road(i * n + j, i * n + n + j) }
        }
    }
}

fun venue(id: String, lat: Double, lon: Double, c: Category = Category.CAFE, trust: Trust = Trust.UNVERIFIED, name: String = id, tamil: String? = null) =
    Venue(id, c, name, Spot(lat, lon), tamil, trust = trust, second = true)
