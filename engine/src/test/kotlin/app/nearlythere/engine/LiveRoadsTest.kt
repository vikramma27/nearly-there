package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Only the squares that have changed are fetched, and a damaged one is never used. */
class LiveRoadsTest {
    private val asset = File("../app/src/main/assets/guide.ntr")
    private val from = Spot(13.0585, 80.2565); private val to = Spot(13.0365, 80.2440)

    /** The same list of squares that data/publish.py makes. */
    private fun index(b: ByteArray): ByteArray {
        val i = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN); val n = i.getInt(4); val o = ByteBuffer.allocate(8 + 20 * n).order(ByteOrder.LITTLE_ENDIAN); o.put("NTI1".toByteArray()).putInt(n)
        for (k in 0 until n) { val at = 8 + 16 * k; val offset = i.getInt(at + 4); val packed = i.getInt(at + 8); o.putShort(i.getShort(at)).putShort(i.getShort(at + 2)).putInt(offset).putInt(packed).putInt(i.getInt(at + 12)).putInt(NetFile.sum(b.copyOfRange(offset, offset + packed))) }
        return o.array()
    }

    @Test fun `the newest roads give the same way, square by square`() {
        assumeTrue(asset.exists()); val b = asset.readBytes(); val f = RandomAccessFile(asset, "r"); val own = NetFile { o, n -> ByteArray(n).also { f.seek(o.toLong()); f.readFully(it) } }
        var pieces = 0; val live = NetFile.live(index(b)) { q -> pieces++; b.copyOfRange(q.offset, q.offset + q.packed) }
        val need = live.needed(listOf(from, to)); assertTrue("${need.size}", need.size in 1..9); assertTrue("unchanged squares are known by their sum", need.all { NetFile.sum(own.packed(it.row, it.column)!!) == it.sum })
        val x = own.around(listOf(from, to), from).goal(to, Mode.CAR)!!.way(from)!!; val y = live.around(listOf(from, to), from).goal(to, Mode.CAR)!!.way(from)!!
        assertEquals(need.size, pieces); assertEquals(x.long, y.long, 0f); assertEquals(x.signs.map { it.kind }, y.signs.map { it.kind })
    }

    @Test fun `a damaged square or list is refused`() {
        assumeTrue(asset.exists()); val b = asset.readBytes(); val i = index(b)
        val live = NetFile.live(i) { q -> b.copyOfRange(q.offset, q.offset + q.packed).also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() } }
        assertThrows(Roads.Companion.Broken::class.java) { live.around(listOf(from), from) }
        assertThrows(Roads.Companion.Broken::class.java) { NetFile.live(i.copyOf(5000)) { ByteArray(0) } }
        assertThrows(Roads.Companion.Broken::class.java) { NetFile.live("<html>not found".toByteArray()) { ByteArray(0) } }
    }
}
