package app.nearlythere.engine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What the watch shows, sent by the phone about once a second. There is no position in it: only names, minutes, and the shape of the next few hundred
 * metres seen from the person, from which nobody can tell where on earth it is.
 */
data class Glance(
    val phase: Phase, /** Language of the words in here. */ val tag: String = "en", val friend: String = "", val place: String = "",
    val sharing: Boolean = false, val mine: Eta? = null, val theirs: Eta? = null, val how: How = How.NOT_YET,
    /** How the friend is doing, in one sentence of the phone. */ val line: String = "",
    val turn: Turn? = null, val voice: Boolean = true,
) {
    enum class Phase { NONE, WAITING, PLACES, SETTLED, TRIP, HERE, BOTH }
    /** How the friend is doing. */
    enum class How { NOT_YET, MOVING, OLD, OFFLINE, STOPPED, ARRIVED }

    /**
     * The next sign. [words] and [detail] are written by the phone. [speed] in metres a second, so that the picture can move on between two messages.
     * [other] is the road that is easily taken by mistake.
     */
    data class Turn(val kind: Sign.Kind, val side: Side, val exit: Int, val metres: Int, val words: String, val detail: String, val left: Int, val speed: Float, val ahead: Ahead, val other: Ahead = Ahead.NONE, val lost: Boolean = false, /** Metres that the person is above the street, or below it when negative. */ val above: Float = 0f)

    /** Metres to the right, metres ahead and metres up, seen from the person, who stands at zero. [back] is how much of the line is already behind. */
    class Ahead(val x: FloatArray, val y: FloatArray, val z: FloatArray, val back: Float = 0f) {
        val size get() = x.size
        override fun equals(other: Any?) = other is Ahead && x.contentEquals(other.x) && y.contentEquals(other.y) && z.contentEquals(other.z) && back == other.back
        override fun hashCode() = x.contentHashCode() * 31 + y.contentHashCode()

        private fun at(v: FloatArray, m: Float): Float { val i = (m / STEP).toInt().coerceIn(0, v.size - 2); return v[i] + (v[i + 1] - v[i]) * (m / STEP - i).coerceIn(0f, 1f) }
        /** The same line, after the person has gone on along it for so many metres. */
        fun after(metres: Float, along: Ahead = this): Ahead {
            if (along.size < 3 || size < 2) return this
            val m = (along.back + metres).coerceIn(0f, (along.size - 2) * STEP); val px = along.at(along.x, m); val py = along.at(along.y, m); val pz = along.at(along.z, m)
            val h = Math.toRadians(bearing(along.at(along.x, m + STEP) - px, along.at(along.y, m + STEP) - py).toDouble()); val c = cos(h).toFloat(); val s = sin(h).toFloat()
            return Ahead(FloatArray(size) { (x[it] - px) * c - (y[it] - py) * s }, FloatArray(size) { (x[it] - px) * s + (y[it] - py) * c }, FloatArray(size) { z[it] - pz }, back + metres)
        }

        companion object {
            const val STEP = 6.5f; const val BEHIND = 32.5f; const val FAR = 240f
            val NONE = Ahead(FloatArray(0), FloatArray(0), FloatArray(0))
            /** A piece of a line, seen by someone who is at [at] on the way. */
            private fun seen(t: Track, from: Float, to: Float, way: Track, at: Float): Ahead {
                val n = ((minOf(to, t.long) - from) / STEP).toInt(); if (n < 1) return NONE
                val p = way.at(at); val q = way.at(minOf(way.long, at + STEP)); val h = Math.toRadians((if (way.long - at > 1) bearing(q.x - p.x, q.y - p.y) else p.heading).toDouble())
                val x = FloatArray(n + 1); val y = FloatArray(n + 1); val z = FloatArray(n + 1)
                for (i in 0..n) { val o = t.at(from + i * STEP); val dx = o.x - p.x; val dy = o.y - p.y; x[i] = (dx * cos(h) - dy * sin(h)).toFloat(); y[i] = (dx * sin(h) + dy * cos(h)).toFloat(); z[i] = o.z - p.z }
                return Ahead(x, y, z, at - from)
            }
            fun of(way: Track, at: Float): Ahead = seen(way, maxOf(0f, at - BEHIND), at + FAR, way, at)
            /** The wrong road begins at the fork, which is [fork] metres along the way. */
            fun other(wrong: Track, fork: Float, way: Track, at: Float): Ahead = if (fork - at > FAR - 40) NONE else seen(wrong, 0f, FAR - (fork - at), way, at)
        }
    }

    fun bytes(): ByteArray {
        val b = ByteArrayOutputStream(); val o = DataOutputStream(b)
        fun text(s: String) = o.writeUTF(s.take(120))
        fun eta(e: Eta?) { o.writeInt(e?.seconds ?: -1); o.writeBoolean(e?.rough == true) }
        o.writeByte(VERSION); o.writeByte(phase.ordinal); text(tag); text(friend); text(place); o.writeBoolean(sharing); eta(mine); eta(theirs); o.writeByte(how.ordinal); text(line); o.writeBoolean(voice); o.writeBoolean(turn != null)
        turn?.let { t ->
            o.writeByte(t.kind.ordinal); o.writeByte(t.side.ordinal); o.writeByte(t.exit); o.writeInt(t.metres); text(t.words); text(t.detail); o.writeInt(t.left); o.writeFloat(t.speed); o.writeBoolean(t.lost); o.writeFloat(t.above)
            line(o, t.ahead); line(o, t.other)
        }
        return b.toByteArray()
    }
    private fun line(o: DataOutputStream, a: Ahead) {
        val n = minOf(a.size, 100); o.writeByte(n); if (n > 0) o.writeFloat(a.back)
        for (i in 0 until n) { o.writeShort(small(a.x[i])); o.writeShort(small(a.y[i])); o.writeByte((a.z[i] * 8).roundToInt().coerceIn(-128, 127)) }
    }
    private fun small(m: Float) = (m * 10).roundToInt().coerceIn(-32_768, 32_767)

    companion object {
        private const val VERSION = 1
        /** Null for anything that this version does not understand, for example when only one of the two apps has been updated. */
        fun read(b: ByteArray): Glance? = try {
            val i = DataInputStream(ByteArrayInputStream(b)); fun eta(): Eta? { val s = i.readInt(); val r = i.readBoolean(); return if (s < 0) null else Eta(s, r) }
            if (i.readByte().toInt() != VERSION) null else {
                val phase = Phase.entries[i.readByte().toInt()]; val tag = i.readUTF(); val friend = i.readUTF(); val place = i.readUTF(); val sharing = i.readBoolean(); val mine = eta(); val theirs = eta(); val how = How.entries[i.readByte().toInt()]; val line = i.readUTF(); val voice = i.readBoolean()
                val turn = if (!i.readBoolean()) null else {
                    val kind = Sign.Kind.entries[i.readByte().toInt()]; val side = Side.entries[i.readByte().toInt()]; val exit = i.readByte().toInt(); val metres = i.readInt(); val words = i.readUTF(); val detail = i.readUTF(); val left = i.readInt(); val speed = i.readFloat(); val lost = i.readBoolean(); val above = i.readFloat()
                    fun line(): Ahead { val n = i.readByte().toInt(); if (n == 0) return Ahead.NONE; val back = i.readFloat(); val x = FloatArray(n); val y = FloatArray(n); val z = FloatArray(n); for (k in 0 until n) { x[k] = i.readShort() / 10f; y[k] = i.readShort() / 10f; z[k] = i.readByte() / 8f }; return Ahead(x, y, z, back) }
                    Turn(kind, side, exit, metres, words, detail, left, speed, line(), line(), lost, above)
                }
                Glance(phase, tag, friend, place, sharing, mine, theirs, how, line, turn, voice)
            }
        } catch (e: IOException) { null } catch (e: IndexOutOfBoundsException) { null } catch (e: NegativeArraySizeException) { null }
    }
}

/** Felt on the wrist, so that nobody has to look: every kind of sign has a pattern of its own. Milliseconds of rest and buzz in turn, with strengths. */
enum class Buzz(val times: LongArray, val strengths: IntArray) {
    /** One long pulse, two for the right: left has one end, right has two. */
    LEFT(longArrayOf(0, 420), intArrayOf(0, 200)),
    RIGHT(longArrayOf(0, 160, 120, 160), intArrayOf(0, 200, 0, 200)),
    /** Rises like the slope. */
    UP(longArrayOf(0, 120, 60, 160, 60, 320), intArrayOf(0, 60, 0, 140, 0, 255)),
    /** Falls and goes out. */
    BELOW(longArrayOf(0, 320, 60, 160, 60, 120), intArrayOf(0, 255, 0, 120, 0, 50)),
    TURN_BACK(longArrayOf(0, 90, 70, 90, 70, 90, 70, 90), intArrayOf(0, 220, 0, 220, 0, 220, 0, 220)),
    ARRIVED(longArrayOf(0, 120, 90, 120, 90, 600), intArrayOf(0, 160, 0, 160, 0, 220));

    companion object {
        fun of(s: Sign): Buzz? = when (s.kind) {
            Sign.Kind.LEFT, Sign.Kind.SLIGHT_LEFT, Sign.Kind.SHARP_LEFT, Sign.Kind.KEEP_LEFT -> LEFT
            Sign.Kind.RIGHT, Sign.Kind.SLIGHT_RIGHT, Sign.Kind.SHARP_RIGHT, Sign.Kind.KEEP_RIGHT -> RIGHT
            Sign.Kind.UP, Sign.Kind.OVER -> UP
            Sign.Kind.BELOW, Sign.Kind.DOWN -> BELOW
            Sign.Kind.U_TURN -> TURN_BACK
            Sign.Kind.ROUNDABOUT -> if (s.exit <= 1) LEFT else RIGHT
            Sign.Kind.ARRIVE -> null
        }
    }
}

/** What goes over the air between phone and watch. */
object Air2Wrist {
    /** Phone to watch: a [Glance]. Only while the watch says that someone is looking. */
    const val GLANCE = "/nearly/glance"
    /** Phone to watch: a trip begins, one byte, or a [Buzz], one byte. These also reach a watch whose app is closed. */
    const val BEGIN = "/nearly/wake/begin"; const val BUZZ = "/nearly/wake/buzz"; const val END = "/nearly/wake/end"
    /** This link opens the app on the watch when directions start on the phone, and does nothing else. */
    const val LINK = "nearlythere-watch://open"
    /** For the tests only: over the cable the link itself cannot travel. */
    const val OPEN = "/nearly/wake/open"
    /** Watch to phone: someone is looking, and what they tapped. The watch can never start to share a position. */
    const val HELLO = "/nearly/hello"; const val BYE = "/nearly/bye"; const val HERE = "/nearly/here"; const val STOP = "/nearly/stop"; const val VOICE = "/nearly/voice"; const val END_GUIDE = "/nearly/end-guide"
    /** The names under which the two apps find each other. */
    const val WATCH = "nearly_there_watch"; const val PHONE = "nearly_there_phone"
    /** For the tests only. */
    const val PORT = 5601
}

/**
 * Stands in for the Bluetooth line when a phone and a watch are tested together on GitHub, where the two cannot be paired. Only the test version of the
 * apps uses it, and it only listens inside the phone itself.
 */
class Cable(port: Int, serve: Boolean, private val heard: (String, ByteArray) -> Unit) {
    @Volatile private var out: DataOutputStream? = null; @Volatile private var sure = false
    init {
        thread(isDaemon = true, name = "cable") {
            val me = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)); var server: ServerSocket? = null
            while (true) {
                try {
                    if (serve && server == null) server = ServerSocket(port, 1, me)
                    (server?.accept() ?: Socket(me, port)).use { s ->
                        // Through two emulators a line can look open although nobody is on the other end. So both sides knock, and who hears nothing begins anew.
                        s.tcpNoDelay = true; s.soTimeout = 7_000; val i = DataInputStream(s.getInputStream().buffered()); val o = DataOutputStream(s.getOutputStream().buffered()); out = o
                        thread(isDaemon = true, name = "knock") { while (out === o && send("", ByteArray(0))) Thread.sleep(2_000) }
                        while (true) { val path = i.readUTF(); val b = ByteArray(i.readInt().coerceIn(0, 100_000)); i.readFully(b); sure = true; if (path.isNotEmpty()) heard(path, b) }
                    }
                } catch (e: IOException) { }
                out = null; sure = false; Thread.sleep(500)
            }
        }
    }
    /** Someone is on the other end. */
    val on get() = sure
    /** Never on the main thread. */
    fun send(path: String, data: ByteArray): Boolean { val o = out ?: return false; return try { synchronized(this) { o.writeUTF(path); o.writeInt(data.size); o.write(data); o.flush() }; true } catch (e: IOException) { false } }
}
