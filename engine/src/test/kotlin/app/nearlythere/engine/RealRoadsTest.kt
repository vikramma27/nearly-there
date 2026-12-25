package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

/** The real road file that goes into the app. Rough public positions of railway stations and the like; the ranges are wide on purpose. */
class RealRoadsTest {
    companion object {
        lateinit var all: Roads; lateinit var main: Roads
        @BeforeClass @JvmStatic fun load() {
            fun read(n: String): Roads { val t = System.nanoTime(); return Roads.read(File("../app/src/main/assets/roads-$n.ntr").inputStream()).also { println("NOTE $n: ${it.points} points, read in ${(System.nanoTime() - t) / 1_000_000} ms") } }
            all = read("all"); main = read("main")
        }
    }

    private val central = Spot(13.0825, 80.2750); private val airport = Spot(12.9820, 80.1640); private val tambaram = Spot(12.9250, 80.1180)
    private val coimbatore = Spot(10.9970, 76.9670); private val madurai = Spot(9.9195, 78.1105); private val trichy = Spot(10.7945, 78.6855); private val salem = Spot(11.6710, 78.1130)

    @Test fun `times inside and between cities are believable`() {
        for ((name, from, to, range) in listOf(
            Row("Central to airport", central, airport, 25..75), Row("Central to Tambaram", central, tambaram, 35..95),
            Row("Coimbatore to Salem", coimbatore, salem, 130..260), Row("Madurai to Trichy", madurai, trichy, 100..210), Row("Chennai to Madurai", central, madurai, 330..620))) {
            for ((label, r) in listOf("all" to all, "main" to main)) for (m in listOf(Mode.CAR, Mode.TWO_WHEELER)) {
                val e = r.from(from, m, 12 * 3600).eta(to); println("NOTE $name, $label roads, $m: ${e.minutes} min")
                assertFalse("$name $label $m", e.rough); assertTrue("$name $label $m took ${e.minutes}", e.minutes in range)
            }
        }
    }
    private data class Row(val name: String, val from: Spot, val to: Spot, val range: IntRange)

    @Test fun `A2 ranking the whole state is quick`() {
        val r = java.util.Random(1); val venues = List(7500) { venue("v$it", 8.2 + r.nextDouble() * 5.2, 76.9 + r.nextDouble() * 3.4) } + List(300) { venue("c$it", 12.95 + r.nextDouble() * .15, 80.15 + r.nextDouble() * .12) }
        repeat(3) {
            val t = System.nanoTime(); val s = Rank.suggest(all, Person(central, Mode.TWO_WHEELER), Person(tambaram, Mode.CAR), venues, emptySet(), "2026-12"); val ms = (System.nanoTime() - t) / 1_000_000
            println("NOTE ranking: $ms ms"); assertEquals(10, s.list.size); assertTrue("$ms ms", ms < 5000)
        }
    }
}
