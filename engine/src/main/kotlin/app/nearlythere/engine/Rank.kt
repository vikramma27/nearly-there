package app.nearlythere.engine

import kotlin.math.abs

data class Person(val start: Spot, val mode: Mode, /** Only a rough position is known, so every time is rough too. */ val rough: Boolean = false)

data class Suggestion(val venue: Venue, val a: Eta, val b: Eta) {
    val longest get() = maxOf(a.seconds, b.seconds)
    val gap get() = abs(a.seconds - b.seconds)
}

data class Suggestions(
    val list: List<Suggestion>,
    /** Nothing was found in the usual area, so a wider one was searched, once. */ val widened: Boolean = false,
    /** The two start less than 500 m apart. */ val near: Boolean = false,
    /** The two start more than 60 km apart. */ val far: Boolean = false,
    /** Someone wanted to walk, which makes no sense over this distance. Their times are for public transport. */ val walkChanged: Boolean = false,
)

/**
 * Fair means: the longer of the two trips is short, and the two trips take about the same time.
 * Travel time counts, never the middle of the map, so a river or a railway line between two people is felt.
 */
object Rank {
    const val NEAR = 500.0; const val FAR = 60_000.0; const val MOST = 10
    /** Places that only one old entry speaks for are shown when there are fewer good ones than this. */
    const val ENOUGH = 5
    private const val GAP_WEIGHT = 0.6

    /** A checked place may take this much longer and still come first. */
    private fun bonus(t: Trust) = when (t) { Trust.VERIFIED -> 420; Trust.CHECKED_ONLINE -> 240; Trust.UNVERIFIED -> 0 }

    fun score(s: Suggestion) = s.longest + GAP_WEIGHT * s.gap - bonus(s.venue.trust)

    fun suggest(roads: Roads?, a: Person, b: Person, venues: List<Venue>, wanted: Set<Category>, month: String): Suggestions {
        val apart = metres(a.start, b.start)
        val near = apart < NEAR; val far = apart > FAR
        fun mode(p: Person) = if (far && p.mode == Mode.WALK) Mode.TRANSIT else p.mode
        val changed = far && (a.mode == Mode.WALK || b.mode == Mode.WALK)
        val some = venues.filter { wanted.isEmpty() || it.category in wanted }
        val ra = roads?.from(a.start, mode(a)); val rb = roads?.from(b.start, mode(b))
        fun time(r: Roads.Reach?, p: Person, s: Spot) = (r?.eta(s) ?: Roads.guess(p.start, s, mode(p))).let { if (p.rough) it.copy(rough = true) else it }

        val direct = maxOf(time(ra, a, b.start).seconds, time(rb, b, a.start).seconds)
        val usual = if (near) 15 * 60 else maxOf(20 * 60, (direct * 0.75).toInt() + 10 * 60)
        val timed = some.map { Suggestion(it, time(ra, a, it.spot), time(rb, b, it.spot)) }.sortedWith(compareBy({ score(it) }, { it.venue.id }))
        fun best(limit: Int): List<Suggestion> { val (good, old) = timed.filter { it.longest <= limit }.partition { it.venue.likely(month) }; return good.take(MOST) + old.take(maxOf(0, ENOUGH - good.size)) }
        val first = best(usual)
        if (first.isNotEmpty()) return Suggestions(first, near = near, far = far, walkChanged = changed)
        return Suggestions(best(usual * 2), true, near, far, changed)
    }
}

/** What the likes of two people mean. */
sealed interface Choice {
    data object Open : Choice
    /** Both like this one and only this one: it can be confirmed. */ data class Agreed(val id: String) : Choice
    /** Both like several of the same places: ask which one. */ data class Several(val ids: List<String>) : Choice
    /** Each likes something else: show both and ask. Never pick for them. */ data class Different(val mine: Set<String>, val theirs: Set<String>) : Choice

    companion object {
        fun of(mine: Set<String>, theirs: Set<String>): Choice {
            val both = mine intersect theirs
            return when {
                both.size == 1 -> Agreed(both.first())
                both.size > 1 -> Several(both.sorted())
                mine.isNotEmpty() && theirs.isNotEmpty() -> Different(mine, theirs)
                else -> Open
            }
        }
    }
}
