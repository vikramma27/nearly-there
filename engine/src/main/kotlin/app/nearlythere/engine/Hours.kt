package app.nearlythere.engine

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/** Reads the common ways OpenStreetMap writes opening hours. Anything it does not fully understand is UNKNOWN, never a guess. */
object Hours {
    enum class State { OPEN, CLOSED, UNKNOWN }

    private val DAYS = listOf("mo", "tu", "we", "th", "fr", "sa", "su")
    private val INDIA: ZoneId = ZoneId.of("Asia/Kolkata")
    private val TIMES = Regex("(\\d{1,2}):(\\d{2})-(\\d{1,2}):(\\d{2})")

    fun at(hours: String?, millis: Long): State = Instant.ofEpochMilli(millis).atZone(INDIA).let { at(hours, it.dayOfWeek, it.hour * 60 + it.minute) }

    fun at(hours: String?, day: DayOfWeek, minute: Int): State {
        val week = week(hours) ?: return State.UNKNOWN
        val d = day.value - 1
        val today = week[d]; val before = week[(d + 6) % 7]
        return when {
            today?.any { minute in it } == true || before?.any { minute + 1440 in it } == true -> State.OPEN
            today == null -> State.UNKNOWN
            // Yesterday may have run past midnight, and nothing is said about yesterday.
            before == null && minute < 6 * 60 -> State.UNKNOWN
            else -> State.CLOSED
        }
    }

    /** For each day the open minutes, null for a day nothing is said about. Null altogether when the text is not understood. */
    fun week(hours: String?): List<List<IntRange>?>? {
        val text = hours?.trim()?.lowercase()?.replace(Regex("[–—]"), "-")?.replace(Regex("\\s*([-,])\\s*"), "$1") ?: return null
        if (text.isEmpty()) return null
        if (text == "24/7") return List(7) { listOf(0 until 1440) }
        val out = arrayOfNulls<List<IntRange>>(7)
        for (rule in text.split(";").map { it.trim() }.filter { it.isNotEmpty() }) {
            val parts = rule.split(Regex("\\s+"))
            if (parts.size > 2) return null
            if (parts.first() == "ph") continue // public holidays: we do not know which day is one
            val named = days(parts.first())
            if (named == null && parts.size == 2) return null
            val times = if (named == null) parts[0] else parts.getOrNull(1) ?: return null
            val open = if (times == "off" || times == "closed") emptyList() else if (times == "24/7") listOf(0 until 1440) else times.split(",").map { span(it) ?: return null }
            for (d in named ?: (0..6).toList()) out[d] = open
        }
        return out.toList().takeIf { w -> w.any { it != null } }
    }

    private fun days(s: String): List<Int>? {
        val out = mutableListOf<Int>()
        for (p in s.split(",")) {
            if (p == "ph") continue
            val ends = p.split("-").map { DAYS.indexOf(it) }
            if (ends.any { it < 0 } || ends.size > 2) return null
            var d = ends.first(); out += d
            while (d != ends.last()) { d = (d + 1) % 7; out += d }
        }
        return out
    }

    private fun span(s: String): IntRange? {
        val (h1, m1, h2, m2) = TIMES.matchEntire(s)?.destructured ?: return null
        val a = h1.toInt() * 60 + m1.toInt(); var b = h2.toInt() * 60 + m2.toInt()
        if (h1.toInt() > 24 || h2.toInt() > 48 || m1.toInt() > 59 || m2.toInt() > 59) return null
        if (b <= a) b += 1440
        return a until b
    }
}
