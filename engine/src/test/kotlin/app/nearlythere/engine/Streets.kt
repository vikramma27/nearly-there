package app.nearlythere.engine

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlin.math.floor

/** Draws small made-up streets for the tests, in the same format as the real file for directions. Places are given in metres east and north of [origin]. */
class Streets(private val origin: Spot = Spot(13.05, 80.25)) {
    private class Road(val a: Int, val b: Int, val kind: Int, val more: Int, val text: String, val bends: List<Pair<Double, Double>>)
    private val places = ArrayList<Pair<Double, Double>>(); private val roads = ArrayList<Road>(); private val signals = HashSet<Int>(); private val rules = ArrayList<IntArray>()
    private val plane = Plane(origin)

    fun place(x: Number, y: Number): Int { places += x.toDouble() to y.toDouble(); return places.size - 1 }
    fun spot(x: Number, y: Number) = plane.spot(x.toFloat(), y.toFloat())
    fun signal(p: Int) { signals += p }
    /** From a, over p, to b: forbidden, or the only way that is allowed. */
    fun rule(a: Int, p: Int, b: Int, only: Boolean = false) { rules += intArrayOf(a, p, b, if (only) 1 else 0) }
    fun road(vararg p: Int, kind: Int = 3, name: String = "", tamil: String = "", number: String = "", flyover: String = "", level: Int = 0, oneWay: Boolean = false, slip: Boolean = false, round: Boolean = false, noMotor: Boolean = false, bends: List<Pair<Int, Int>> = emptyList()): Streets {
        val text = listOf(name, tamil, number, flyover).joinToString("\t").takeIf { it.isNotBlank() } ?: ""
        for (i in 1 until p.size) roads += Road(p[i - 1], p[i], kind or (if (oneWay) 16 else 0) or (if (noMotor) 32 else 0) or (if (slip) 128 else 0), level + 3 or (if (round) 8 else 0), text, bends.map { it.first.toDouble() to it.second.toDouble() })
        return this
    }

    fun bytes(): ByteArray {
        fun whole(p: Pair<Double, Double>) = plane.spot(p.first.toFloat(), p.second.toFloat()).let { intArrayOf(Math.round(it.lat * 1e5).toInt(), Math.round(it.lon * 1e5).toInt()) }
        val at = places.map(::whole); val square = at.map { floor(it[0] / 1e4).toInt() to floor(it[1] / 1e4).toInt() }
        val packed = square.distinct().sortedWith(compareBy({ it.first }, { it.second })).map { sq ->
            val c = List(10) { ByteArrayOutputStream() }
            fun varint(i: Int, v: Int) { var n = v; while (n > 127) { c[i].write(n and 127 or 128); n = n ushr 7 }; c[i].write(n) }
            fun zigzag(i: Int, n: Int) = varint(i, if (n >= 0) n shl 1 else (-n shl 1) - 1)
            val mine = places.indices.filter { square[it] == sq }; val inside = roads.filter { square[it.a] == sq }.sortedBy { it.a }; val texts = listOf("") + inside.map { it.text }.filter { it != "" }.distinct()
            varint(0, texts.size - 1); for (t in texts.drop(1)) t.toByteArray().let { varint(0, it.size); c[0].write(it) }
            varint(1, mine.size); var id = 0; var y = sq.first * 10_000; var x = sq.second * 10_000
            for (p in mine) { varint(1, p - id); id = p; zigzag(2, at[p][0] - y); zigzag(3, at[p][1] - x); y = at[p][0]; x = at[p][1] }
            val lit = mine.indices.filter { mine[it] in signals }; varint(4, lit.size); var last = 0; for (i in lit) { varint(4, i - last); last = i }
            varint(5, inside.size); last = 0
            for (r in inside) {
                val s = mine.indexOf(r.a); varint(5, s - last); last = s; zigzag(5, r.b - r.a); varint(5, r.bends.size); c[6].write(r.kind); c[7].write(r.more); varint(7, texts.indexOf(r.text))
                var q = at[r.a]; for (b in r.bends.map(::whole) + if (square[r.b] == sq) emptyList() else listOf(at[r.b])) { zigzag(8, b[0] - q[0]); zigzag(8, b[1] - q[1]); q = b }
            }
            val here = rules.filter { square[it[1]] == sq }; varint(9, here.size); for (r in here) { varint(9, mine.indexOf(r[1])); zigzag(9, r[0] - r[1]); zigzag(9, r[2] - r[1]); c[9].write(r[3]) }
            val open = ByteArrayOutputStream(); for (o in c) { for (k in 0..3) open.write(o.size() ushr (8 * k)); o.writeTo(open) }
            val z = Deflater(9, true); z.setInput(open.toByteArray()); z.finish(); val b = ByteArray(open.size() * 2 + 64); val n = z.deflate(b); z.end()
            Triple(sq, b.copyOf(n), open.size())
        }
        val out = ByteArrayOutputStream(); fun put(n: Int, bytes: Int) = repeat(bytes) { out.write(n ushr (8 * it)) }
        out.write("NTG1".toByteArray()); put(packed.size, 4); var offset = 8 + 16 * packed.size
        for ((sq, b, open) in packed) { put(sq.first, 2); put(sq.second, 2); put(offset, 4); put(b.size, 4); put(open, 4); offset += b.size }
        for (p in packed) out.write(p.second)
        return out.toByteArray()
    }

    fun file() = bytes().let { b -> NetFile { o, n -> b.copyOfRange(o, o + n) } }
    fun net() = file().around(listOf(origin), origin)
}
