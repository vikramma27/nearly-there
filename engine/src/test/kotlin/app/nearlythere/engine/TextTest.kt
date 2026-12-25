package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek.*

class TextTest {
    @Test fun `invite codes are clear, different and found again`() {
        val r = java.util.Random(7); val some = List(5000) { Invite.make(r) }
        assertEquals(5000, some.toSet().size)
        for (c in some.take(300)) {
            assertTrue(Invite.valid(c)); assertTrue(c.none { it in "01ILO" })
            for (t in listOf(c, c.lowercase(), Invite.show(c), " ${c.take(4)}-${c.drop(4)} ", "https://x.web.app/m/$c", "Join me! https://x.web.app/m/$c?a=1 see you", "nearlythere://join/m/$c")) assertEquals(t, c, Invite.find(t))
        }
    }

    @Test fun `E12 things that are no code`() {
        for (t in listOf("", "    ", "ABCD", "ABCD2345X", "ABCDEFG0", "https://x.web.app/m/", "https://x.web.app/m/ABCD2345XX", "nothing here at all", "வணக்கம்", "12345678901234567890")) assertNull(t, Invite.find(t))
    }

    private val places = listOf(
        venue("marina", 13.05, 80.28, Category.BEACH, name = "Marina Beach", tamil = "மெரினா கடற்கரை"),
        venue("vadapalani", 13.05, 80.21, Category.THEATRE, name = "Vadapalani Theatre", tamil = "வடபழனி திரையரங்கு"),
        venue("gandhi", 9.93, 78.12, Category.PARK, name = "Gandhi Park", tamil = "காந்தி பூங்கா"),
        venue("sangeetha", 13.04, 80.23, Category.RESTAURANT, name = "Sangeetha Veg Restaurant"),
        venue("kovil", 10.8, 78.7, Category.PARK, name = "கோயில் பூங்கா"),
    )
    private fun first(q: String) = Search.find(q, places).firstOrNull()?.id

    @Test fun `R11 English, Tamil and Tanglish find the same place`() {
        for (q in listOf("marina", "Marina Beach", "mareena", "merina", "மெரினா", "marina bea", "MARINA  beach")) assertEquals(q, "marina", first(q))
        for (q in listOf("vadapalani", "vadapazhani", "vada palani", "வடபழனி", "vatapalani")) assertEquals(q, "vadapalani", first(q))
        for (q in listOf("gandhi", "ghandhi park", "kanthi", "காந்தி")) assertEquals(q, "gandhi", first(q))
        for (q in listOf("sangeetha", "sangeeta", "sangitha veg")) assertEquals(q, "sangeetha", first(q))
        for (q in listOf("koyil", "kovil poonga", "கோயில்")) assertEquals(q, "kovil", first(q))
    }

    @Test fun `search gives nothing rather than nonsense`() { for (q in listOf("", "  ", "!!", "xyzzy", "marina hospital")) assertNull(q, first(q)) }

    @Test fun `E21 opening hours`() {
        fun open(h: String?, d: java.time.DayOfWeek, hh: Int, mm: Int = 0) = Hours.at(h, d, hh * 60 + mm)
        val o = Hours.State.OPEN; val c = Hours.State.CLOSED; val u = Hours.State.UNKNOWN
        assertEquals(o, open("24/7", SUNDAY, 3)); assertEquals(o, open("Mo-Su 09:00-22:00", MONDAY, 9)); assertEquals(c, open("Mo-Su 09:00-22:00", MONDAY, 22)); assertEquals(c, open("09:00-21:00", MONDAY, 8, 59))
        val week = "Mo-Fr 09:00-13:00, 14:00-18:00; Sa 10:00-14:00; Su off"
        assertEquals(c, open(week, TUESDAY, 13, 30)); assertEquals(o, open(week, TUESDAY, 14)); assertEquals(o, open(week, SATURDAY, 13)); assertEquals(c, open(week, SUNDAY, 11))
        assertEquals("past midnight", o, open("Fr-Sa 18:00-02:00", SUNDAY, 1)); assertEquals("not said about Monday", u, open("Tu-Su 09:00-17:00", MONDAY, 12))
        assertEquals(o, open("Sa-Mo 09:00-17:00; Tu-Fr 10:00-12:00", SUNDAY, 9)); assertEquals(o, open("Mo-Su,PH 11:00-23:00", FRIDAY, 12))
        for (h in listOf(null, "", "sunrise-sunset", "Mo-Su 09:00+", "by appointment", "Jan-Mar 09:00-17:00", "9 to 5", "Mo-Su 25:00-26:00", "Mo-Su")) assertEquals("$h", u, open(h, MONDAY, 12))
    }

    @Test fun `hours are read in Indian time whatever the phone says`() {
        val noonInIndia = 1_766_644_200_000L // 25 December 2025, 12:00 there
        assertEquals(Hours.State.OPEN, Hours.at("Th 11:30-12:30", noonInIndia)); assertEquals(Hours.State.CLOSED, Hours.at("Th 06:00-11:00; Mo-We,Fr-Su off", noonInIndia))
    }
}
