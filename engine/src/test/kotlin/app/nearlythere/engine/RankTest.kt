package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test

class RankTest {
    private val roads = Town.net(40).build()
    private fun at(i: Int, j: Int) = Spot(13.0 + i * .005, 80.0 + j * .005)
    private fun v(id: String, i: Int, j: Int, c: Category = Category.CAFE, t: Trust = Trust.UNVERIFIED) = at(i, j).let { venue(id, it.lat, it.lon, c, t) }
    private val a = Person(at(20, 5), Mode.TWO_WHEELER); private val b = Person(at(20, 35), Mode.TWO_WHEELER)

    @Test fun `places that only an old entry speaks for come last, and not at all when there are enough good ones`() {
        fun old(id: String, i: Int, j: Int) = v(id, i, j).copy(second = false, seen = "2017-03")
        val few = Rank.suggest(roads, a, b, listOf(old("old1", 20, 20), old("old2", 20, 21), v("good", 24, 20)), emptySet(), "2026-12").list.map { it.venue.id }
        assertEquals(listOf("good", "old1", "old2"), listOf(few[0]) + few.drop(1).sorted())
        val many = Rank.suggest(roads, a, b, (0 until 6).map { v("good$it", 22, 17 + it) } + old("old", 20, 20), emptySet(), "2026-12").list
        assertEquals(6, many.size); assertTrue(many.none { it.venue.id == "old" })
    }

    @Test fun `what makes a place likely to be there still`() {
        val p = v("x", 20, 20).copy(second = false); assertFalse("nothing is known", p.likely("2026-12"))
        assertTrue(p.copy(second = true).likely("2026-12")); assertTrue(p.copy(trust = Trust.CHECKED_ONLINE).likely("2026-12")); assertTrue(p.copy(category = Category.BEACH).likely("2026-12"))
        assertTrue(p.copy(seen = "2024-12").likely("2026-12")); assertFalse(p.copy(seen = "2024-11").likely("2026-12"))
    }

    @Test fun `R4 the fair place wins over one next to somebody`() {
        val s = Rank.suggest(roads, a, b, listOf(v("nextToA", 20, 6), v("fair", 20, 20), v("nextToB", 20, 34)), emptySet(), "2026-12")
        assertEquals("fair", s.list.first().venue.id); assertFalse(s.widened); assertFalse(s.near); assertFalse(s.far)
    }

    @Test fun `R4 travel time counts, not the middle of the map`() {
        val slow = Person(b.start, Mode.WALK)
        val s = Rank.suggest(roads, a, slow, listOf(v("middle", 20, 20), v("nearWalker", 20, 32)), emptySet(), "2026-12")
        assertEquals("nearWalker", s.list.first().venue.id)
    }

    @Test fun `checked places come first when they are about as good`() {
        val s = Rank.suggest(roads, a, b, listOf(v("open", 20, 20), v("checked", 21, 20, t = Trust.CHECKED_ONLINE), v("visited", 22, 20, t = Trust.VERIFIED)), emptySet(), "2026-12")
        assertEquals(listOf("visited", "checked", "open"), s.list.map { it.venue.id })
    }

    @Test fun `R3 only the wanted categories`() {
        val all = Category.entries.mapIndexed { i, c -> v(c.name, 18 + i % 4, 18 + i / 4, c) }
        assertEquals(setOf("BEACH", "PARK"), Rank.suggest(roads, a, b, all, setOf(Category.BEACH, Category.PARK), "2026-12").list.map { it.venue.id }.toSet())
        assertEquals(8, Rank.suggest(roads, a, b, all, emptySet(), "2026-12").list.size)
    }

    @Test fun `never more than ten`() = assertEquals(10, Rank.suggest(roads, a, b, (0 until 30).map { v("v$it", 15 + it % 6, 18 + it / 6) }, emptySet(), "2026-12").list.size)

    @Test fun `E16 under 500 m apart shows nearby places`() {
        val c = Person(Spot(a.start.lat + .003, a.start.lon), Mode.TWO_WHEELER)
        val s = Rank.suggest(roads, a, c, listOf(v("here", 21, 6), v("farAway", 39, 39)), emptySet(), "2026-12")
        assertTrue(s.near); assertEquals(listOf("here"), s.list.map { it.venue.id })
    }

    @Test fun `E17 over 60 km apart warns and does not make anybody walk`() {
        val x = Person(Spot(13.0, 80.0), Mode.WALK); val y = Person(Spot(13.6, 80.0), Mode.CAR)
        val s = Rank.suggest(null, x, y, listOf(venue("mid", 13.3, 80.0)), emptySet(), "2026-12")
        assertTrue(s.far); assertTrue(s.walkChanged); assertEquals("mid", s.list.single().venue.id); assertTrue(s.list.single().a.seconds < 4 * 3600)
        assertFalse(Rank.suggest(null, x, Person(Spot(13.53, 80.0), Mode.CAR), emptyList(), emptySet(), "2026-12").far)
    }

    @Test fun `E18 widens once, then gives nothing`() {
        val near = Person(at(20, 5), Mode.TWO_WHEELER); val other = Person(at(20, 9), Mode.TWO_WHEELER)
        val s = Rank.suggest(roads, near, other, listOf(v("further", 20, 36)), emptySet(), "2026-12")
        assertTrue(s.widened); assertEquals(1, s.list.size)
        val none = Rank.suggest(roads, near, other, listOf(venue("otherEnd", 9.0, 78.0)), emptySet(), "2026-12")
        assertTrue(none.widened); assertTrue(none.list.isEmpty())
        assertTrue(Rank.suggest(roads, near, other, emptyList(), emptySet(), "2026-12").list.isEmpty())
    }

    @Test fun `E23 without the road file there are still times, all marked rough`() {
        val s = Rank.suggest(null, a, b, listOf(v("fair", 20, 20)), emptySet(), "2026-12").list.single()
        assertTrue(s.a.rough && s.b.rough); assertTrue(s.a.seconds > 0)
    }

    @Test fun `E2 a rough start makes only that person's time rough`() {
        val s = Rank.suggest(roads, a.copy(rough = true), b, listOf(v("fair", 20, 20)), emptySet(), "2026-12").list.single()
        assertTrue(s.a.rough); assertFalse(s.b.rough)
    }

    @Test fun `both phones get the same order`() {
        val some = (0 until 25).map { v("v$it", 17 + it % 5, 17 + it / 5) }
        val one = Rank.suggest(roads, a, b, some, emptySet(), "2026-12").list.map { it.venue.id }
        assertEquals(one, Rank.suggest(roads, b, a, some.shuffled(java.util.Random(4)), emptySet(), "2026-12").list.map { it.venue.id })
    }

    @Test fun `E19 what two people's likes mean`() {
        assertEquals(Choice.Open, Choice.of(emptySet(), emptySet())); assertEquals(Choice.Open, Choice.of(setOf("x"), emptySet()))
        assertEquals(Choice.Agreed("x"), Choice.of(setOf("x", "y"), setOf("x", "z")))
        assertEquals(Choice.Several(listOf("x", "y")), Choice.of(setOf("y", "x"), setOf("x", "y", "z")))
        assertEquals(Choice.Different(setOf("x"), setOf("y")), Choice.of(setOf("x"), setOf("y")))
    }
}
