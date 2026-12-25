package app.nearlythere.engine

object Names {
    const val LONGEST = 40

    /**
     * One line, without invisible signs. Those could turn the text around on the friend's phone or make a name that nobody can see.
     * Two of them stay, because Tamil and joined emoji need them, but only beside something visible.
     */
    fun tidy(s: String): String {
        val seen = s.filterNot { it.isISOControl() && !it.isWhitespace() || it.category == CharCategory.FORMAT && it != '\u200C' && it != '\u200D' || it == '\u2028' || it == '\u2029' || it == '\u3164' || it == '\uFFA0' || it == '\u115F' || it == '\u1160' }
            .replace(Regex("\\s+"), " ").trim { it.isWhitespace() || it == '\u200C' || it == '\u200D' || it in '\uFE00'..'\uFE0F' }
        var end = minOf(seen.length, LONGEST)
        if (end < seen.length && end > 0 && seen[end - 1].isHighSurrogate()) end--
        return seen.take(end).trim()
    }
}
