package app.nearlythere.engine

import java.io.File
import java.io.RandomAccessFile
import kotlin.system.exitProcess

/**
 * Not part of the app. Before new roads are published, this drives over them with the very code that the phones use, and compares the ways with those of
 * the published roads. usage: java -jar check.jar new_dir old_dir
 */
object Check {
    private val spots = mapOf(
        "Chennai" to listOf(Spot(13.0825, 80.2750), Spot(12.9820, 80.1640), Spot(13.0690, 80.2050), Spot(13.0085, 80.2125), Spot(12.9250, 80.1180), Spot(13.0418, 80.2341), Spot(13.0585, 80.2565), Spot(12.9010, 80.2279)),
        "Coimbatore" to listOf(Spot(11.0168, 76.9558), Spot(11.0300, 77.0390), Spot(10.9925, 76.9614), Spot(11.0510, 76.9400), Spot(11.0800, 77.0000)),
        "Madurai" to listOf(Spot(9.9195, 78.1105), Spot(9.9252, 78.1198), Spot(9.9450, 78.1560), Spot(9.8890, 78.0800)),
        "Tiruchirappalli" to listOf(Spot(10.8050, 78.6856), Spot(10.8280, 78.6930), Spot(10.7660, 78.7100), Spot(10.8600, 78.6930)),
        "Salem" to listOf(Spot(11.6643, 78.1460), Spot(11.6730, 78.1130), Spot(11.6500, 78.1600), Spot(11.7000, 78.1000)))
    private val far = listOf(Spot(13.0825, 80.2750), Spot(11.0168, 76.9558), Spot(9.9252, 78.1198), Spot(10.8050, 78.6856), Spot(11.6643, 78.1460), Spot(8.7139, 77.7567), Spot(8.0883, 77.5385))

    private class Answer(val typical: Int, val metres: Int, val signs: Int)

    private fun ways(dir: File): Map<String, Answer?> {
        val roads = File(dir, "roads-all.ntr").inputStream().use(Roads::read); val main = File(dir, "roads-main.ntr").inputStream().use(Roads::read)
        val f = RandomAccessFile(File(dir, "guide.ntr"), "r"); val file = NetFile { o, n -> ByteArray(n).also { f.seek(o.toLong()); f.readFully(it) } }; val out = LinkedHashMap<String, Answer?>()
        for ((city, all) in spots) for (b in all) {
            val net = file.around(all, b)
            for (m in listOf(Mode.CAR, Mode.TWO_WHEELER)) {
                val goal = net.goal(b, m); val reach = roads.to(b, m)
                for (a in all) if (a !== b) { val w = goal?.way(a); val e = reach.eta(a); out["$city $m ${all.indexOf(a)}-${all.indexOf(b)}"] = if (w == null || e.rough) null else Answer(e.seconds, w.long.toInt(), w.signs.size) }
            }
        }
        for (r in listOf(roads, main)) for (b in far) { val reach = r.to(b, Mode.CAR, 14 * 3600); for (a in far) if (a !== b) out["${if (r === roads) "all" else "main"} ${far.indexOf(a)}-${far.indexOf(b)}"] = reach.eta(a).takeIf { !it.rough }?.let { Answer(it.seconds, 0, 0) } }
        f.close(); return out
    }

    @JvmStatic fun main(args: Array<String>) {
        val new = ways(File(args[0])); val old = args.getOrNull(1)?.let(::File)?.takeIf { File(it, "guide.ntr").exists() }?.let(::ways)
        val none = new.filter { it.value == null }.keys; val bad = ArrayList<String>(); var moved = 0
        println("${new.size} ways on the new roads, ${none.size} not found: $none")
        if (none.size > new.size / 50) bad += "${none.size} ways are not found"
        if (old != null) for ((k, n) in new) {
            val o = old[k] ?: continue
            if (n == null) { bad += "$k is gone"; continue }
            val time = n.typical.toDouble() / maxOf(1, o.typical); val long = if (o.metres > 0) n.metres.toDouble() / o.metres else 1.0
            if (time !in .93..1.07 || long !in .93..1.07) { moved++; println("changed: $k ${o.typical / 60} -> ${n.typical / 60} min, ${o.metres} -> ${n.metres} m, ${o.signs} -> ${n.signs} signs") }
            if (time !in .5..1.6 || long !in .5..1.8) bad += "$k is quite another way"
        }
        if (moved > new.size / 12) bad += "$moved of ${new.size} ways have changed"
        println(if (bad.isEmpty()) "ok: $moved of ${new.size} ways have changed a little" else "NOT GOOD: $bad")
        if (bad.isNotEmpty()) exitProcess(1)
    }
}
