package app.nearlythere.engine

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** What the screen, the voice and the watch need to know at one moment. */
data class Now(
    /** Metres since the start of the way, and metres a second. */
    val at: Float, val speed: Float,
    val sign: Sign?, /** Metres to the sign. */ val gap: Float, val then: Sign?,
    /** What is left of the whole way. */
    val metres: Float, val seconds: Float,
    /** The flyover or underpass the person is on, but only when the phone is sure of it. */
    val on: Stretch?,
    /** Just past a fork between two levels, and the phone cannot tell yet which of the two roads it is on. */
    val unsure: Boolean,
    /** Off the way, and no new one has been found. */
    val lost: Boolean,
)

/**
 * Feels the difference between the road on the flyover and the one below it by the pressure of the air: six metres up are about 0.7 hPa less.
 * Weather changes far more slowly, and the slope of the land is small on a few hundred metres. Phones without the sensor never call [take].
 */
class Air {
    private val at = LongArray(256); private val value = FloatArray(256); private var n = 0
    private var smooth = 0f; private var before = 0L

    @Synchronized fun take(hectopascal: Float, time: Long) {
        if (!hectopascal.isFinite() || hectopascal !in 300f..1100f || time <= before) return
        smooth = if (n == 0 || time - before > 5_000) hectopascal else smooth + (hectopascal - smooth) * ((time - before) / 1_500f).coerceAtMost(1f)
        before = time
        // Four values a second are plenty: a minute fits in here.
        if (n > 0 && time - at[(n - 1) % at.size] < 250) return
        at[n % at.size] = time; value[n % at.size] = smooth; n++
    }

    /** Metres climbed since then. Null when nothing was measured at that time. */
    @Synchronized fun climbed(since: Long, now: Long): Float? {
        if (n == 0 || now - before > 3_000) return null
        var best = -1; var off = 2_000L
        for (i in maxOf(0, n - at.size) until n) { val d = abs(at[i % at.size] - since); if (d < off) { off = d; best = i % at.size } }
        return if (best < 0) null else (value[best] - smooth) * METRES_PER_HPA
    }
    private companion object { const val METRES_PER_HPA = 8.6f }
}

/** Follows one person along the way, notices a wrong road and finds a new way from there. */
class Drive(private val goal: Net.Goal, start: Way) {
    enum class News { NONE, NEW_WAY, ARRIVED }

    var way = start; private set
    /** The fork at which the last new way became necessary, when the phone is sure that the other of its two roads was taken. */
    var mistake: Sign? = null; private set
    val air = Air()
    private var at = 0f; private var speed = 0f; private var going: Float? = null
    /** How often in a row the direction that the phone reports did not fit to where it really went. */
    private var odd = 0
    private var last: Fix? = null; private var anchor: Fix? = null
    private var missed = 0; private var renewed = 0L; private var lost = false
    /** The last fork with an easily mistaken road: when it was passed, and the line of that other road. */
    private var fork: Sign? = null; private var forkAt = 0L; private var other: Track? = null; private var felt = 0; private var sure = false

    fun take(f: Fix): News {
        val l = last
        if (l != null && f.at <= l.at) return News.NONE
        val x = way.net.plane.x(f.spot); val y = way.net.plane.y(f.spot)
        val dt = if (l == null) 1f else (f.at - l.at) / 1000f
        speed = f.speed ?: l?.let { (metres(it.spot, f.spot) / dt).toFloat() } ?: 0f
        // The phone's own direction is only good while it moves. Otherwise the last twelve metres tell it.
        // Some phones report one that is stuck. Whoever moves shows where they are going, so a direction that does not fit twice in a row is left out.
        if (f.heading != null && l != null && metres(l.spot, f.spot) > maxOf(6f, f.accuracy * .6f)) odd = if (abs(turn(f.heading, bearing(x - way.net.plane.x(l.spot), y - way.net.plane.y(l.spot)))) > 60) minOf(odd + 1, 5) else maxOf(odd - 1, 0)
        val a = anchor
        if (f.heading != null && speed > 2.5f && odd < 2) { going = f.heading; anchor = f }
        else if (a == null) anchor = f
        else if (metres(a.spot, f.spot) > maxOf(12f, f.accuracy)) { going = bearing(x - way.net.plane.x(a.spot), y - way.net.plane.y(a.spot)); anchor = f }
        last = f

        val was = at
        val own = beside(way.track, x, y, at - 40, at + maxOf(90f, speed * dt * 1.8f + 60))
        // Someone who drives in another direction than the way has left it. Someone beside it in the same direction may only have a bad position,
        // so that has to be clearer. Positions in a city are easily off by fifteen metres for half a minute.
        val aside = going?.takeIf { speed > 2.5f }?.let { abs(turn(it, own.heading)) } ?: 0f
        val limit = if (aside in 40f..130f) (f.accuracy * 1.3f).coerceIn(20f, 45f) else (f.accuracy * 2.4f).coerceIn(26f, 60f)
        val wrong = other?.let { t -> Beside.of(FloatArray(2 * t.x.size) { if (it and 1 == 0) t.x[it / 2] else t.y[it / 2] }, x, y) }
        val s = fork
        val onOther = wrong != null && s != null && wrong.along > 20 && own.off > maxOf(14f, f.accuracy * 1.7f) && own.off - wrong.off > maxOf(7f, f.accuracy * .8f)
        if (own.off > limit || onOther || aside > 130) missed++ else { missed = 0; lost = false; at = if (own.along > at || at - own.along > 25) own.along else at }
        if (own.off > 90) missed++

        for (g in way.signs) if (g.wrong.isNotEmpty() && was <= g.at && at > g.at) { fork = g; forkAt = f.at; other = way.net.track(g.wrong).let { it.cut(0f, minOf(it.long, 450f)) }; felt = 0; sure = false }
        val feeling = feel(f.at)
        if (s != null && at - s.at > 460) { fork = null; other = null }
        if (wrong != null && missed == 0 && wrong.off > own.off + maxOf(12f, f.accuracy * 1.4f)) sure = true

        if (missed >= 3 || feeling) {
            if (f.at - renewed < 4_000 && !feeling) return News.NONE
            // Between two roads one above the other, the nearest line is not enough: the driver is on the one that was not meant.
            val on = if ((onOther || feeling) && s != null && wrong != null) under(s.wrong, wrong.along) else null
            val new = goal.way(f.spot, going, on)
            renewed = f.at; missed = 0
            // The best way from here still begins on the road of the old one: then nothing was left.
            val same = new != null && on == null && way.index(at).let { i -> new.halves[0] in way.halves.subList(maxOf(0, i - 1), minOf(way.halves.size, i + 3)) }
            if (new == null || same) { lost = new == null; if (same) at = maxOf(at, own.along); return News.NONE }
            mistake = s.takeIf { on != null }
            way = new; at = 0f; fork = null; other = null; felt = 0; sure = on != null; lost = false
            return News.NEW_WAY
        }
        return if (way.long - at < 25 && speed < 4 || hypot(x - way.net.plane.x(way.place), y - way.net.plane.y(way.place)) < 25) News.ARRIVED else News.NONE
    }

    private fun under(halves: List<Int>, along: Float): Int { var m = 0f; for (h in halves) { m += way.net.length(h); if (m >= along) return h }; return halves.last() }

    /** True when the air says for four readings in a row that the person is on the other level than the way. */
    private fun feel(now: Long): Boolean {
        val s = fork ?: return false
        if (!s.kind.levels) return false
        val t = other ?: return false
        // Both roads are compared with the height of the fork itself, which may already lie on top of a flyover.
        val from = way.track.at(s.at).z; val mine = way.track.at(at).z - from; val not = t.at(at - s.at).z - from; val apart = mine - not
        if (abs(apart) < 5) { felt = 0; return false }
        val climbed = air.climbed(forkAt, now) ?: return false
        // 1 is the height of the way, 0 that of the other road. The reading comes a little late, so whoever has to climb or go down gets more time for it.
        val k = (climbed - not) / apart; val moves = abs(mine) > abs(not)
        if (k > if (moves) .58f else .7f) { sure = true; felt = 0 } else if (k < if (moves) .3f else .42f) felt++
        return felt >= 4
    }

    fun now(): Now {
        val next = way.signs.indexOfFirst { it.at > at + 3 }
        val sign = way.signs.getOrNull(next); val s = fork
        val on = way.stretches.firstOrNull { at in it.from + 25..it.to - 10 }
        val open = s != null && s.kind.levels && !sure && at - s.at in 0f..460f
        return Now(at, speed, sign, sign?.let { it.at - at } ?: 0f, if (next >= 0) way.signs.getOrNull(next + 1) else null, way.long - at, way.left(at), on.takeIf { !open }, open, lost)
    }

    private fun beside(t: Track, x: Float, y: Float, from: Float, to: Float): Beside {
        var best = Float.MAX_VALUE; var out = Beside(at, Float.MAX_VALUE, 0f)
        for (i in 1 until t.d.size) {
            if (t.d[i] < from) continue
            if (t.d[i - 1] > to) break
            val dx = t.x[i] - t.x[i - 1]; val dy = t.y[i] - t.y[i - 1]; val n = dx * dx + dy * dy
            val k = if (n > 0) (((x - t.x[i - 1]) * dx + (y - t.y[i - 1]) * dy) / n).coerceIn(0f, 1f) else 0f
            val off = hypot(x - t.x[i - 1] - dx * k, y - t.y[i - 1] - dy * k); val heading = bearing(dx, dy)
            // Where a way crosses itself, the piece that leads in the direction of travel is the right one.
            val cost = off + (going?.let { if (abs(turn(it, heading)) > 70) 25f else 0f } ?: 0f)
            if (cost < best) { best = cost; out = Beside(t.d[i - 1] + (t.d[i] - t.d[i - 1]) * k, off, heading) }
        }
        return out
    }
}

/** One sentence to say. */
data class Call(val sign: Sign, val stage: Stage, /** Rounded, as a person would say it. */ val metres: Int, val then: Sign? = null) { enum class Stage { FAR, NEAR, NOW } }

/** Decides when to speak: early enough to change over, once more shortly before, and at the place itself. Never twice, and nothing in between. */
class Caller {
    private var way: Way? = null; private val said = HashSet<Pair<Sign, Call.Stage>>()

    fun take(w: Way, n: Now): Call? {
        if (w !== way) { way = w; said.clear() }
        val s = n.sign ?: return null
        val walking = w.mode == Mode.WALK; val v = maxOf(n.speed, if (walking) 1.2f else 5f)
        val now = if (walking) 10f else maxOf(20f, v * 3.5f); val near = if (walking) 45f else (v * 16).coerceIn(90f, 350f)
        val stage = when { n.gap <= now -> Call.Stage.NOW; n.gap <= near -> Call.Stage.NEAR; !walking && n.gap in 550f..850f && (s.kind.levels || n.then?.let { it.kind.levels && it.at - s.at < 60 } == true || v > 11) -> Call.Stage.FAR; else -> return null }
        if (s to stage in said) return null
        // Someone who has just heard "in 90 metres" does not need "now" two seconds later.
        said += s to Call.Stage.FAR; if (stage != Call.Stage.FAR) said += s to Call.Stage.NEAR; said += s to stage
        // From far away only a flyover right behind the first sign is worth a second sentence.
        return Call(s, stage, round(n.gap), n.then?.takeIf { if (stage == Call.Stage.FAR) it.kind.levels && it.at - s.at < 60 else it.at - s.at < maxOf(60f, v * 6) })
    }

    companion object { fun round(m: Float): Int = when { m >= 1000 -> (m / 100).roundToInt() * 100; m >= 250 -> (m / 50).roundToInt() * 50; m >= 30 -> (m / 10).roundToInt() * 10; else -> maxOf(10, (m / 5).roundToInt() * 5) } }
}
