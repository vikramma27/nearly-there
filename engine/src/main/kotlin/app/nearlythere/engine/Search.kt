package app.nearlythere.engine

/**
 * Finds a place typed in English, in Tamil, or in Tamil written with English letters.
 * Tamil has one letter for k and g, one for t and d, one for p and b; people spell long vowels and zh as they like.
 * So both sides are brought down to the same simple sounds before they are compared.
 */
object Search {
    private val LETTERS = mapOf(
        'க' to "k", 'ங' to "n", 'ச' to "s", 'ஞ' to "n", 'ட' to "t", 'ண' to "n", 'த' to "t", 'ந' to "n", 'ப' to "p", 'ம' to "m",
        'ய' to "y", 'ர' to "r", 'ல' to "l", 'வ' to "v", 'ழ' to "l", 'ள' to "l", 'ற' to "r", 'ன' to "n", 'ஜ' to "s", 'ஷ' to "s", 'ஸ' to "s", 'ஹ' to "",
        'அ' to "a", 'ஆ' to "a", 'இ' to "i", 'ஈ' to "i", 'உ' to "u", 'ஊ' to "u", 'எ' to "e", 'ஏ' to "e", 'ஐ' to "ai", 'ஒ' to "o", 'ஓ' to "o", 'ஔ' to "au",
    )
    private val SIGNS = mapOf('ா' to "a", 'ி' to "i", 'ீ' to "i", 'ு' to "u", 'ூ' to "u", 'ெ' to "e", 'ே' to "e", 'ை' to "ai", 'ொ' to "o", 'ோ' to "o", 'ௌ' to "au")
    private const val PULLI = '்'
    private val SPELLINGS = listOf(
        "zh" to "l", "sch" to "s", "tch" to "s", "ch" to "s", "sh" to "s", "th" to "t", "dh" to "t", "ph" to "p", "bh" to "p", "gh" to "k", "kh" to "k", "ck" to "k",
        "ee" to "i", "oo" to "u", "x" to "ks", "q" to "k", "c" to "k", "g" to "k", "d" to "t", "b" to "p", "f" to "p", "j" to "s", "z" to "s", "w" to "v", "h" to "",
    )

    private fun latin(text: String) = buildString {
        for ((i, ch) in text.withIndex()) {
            val sign = SIGNS[ch]
            if (sign != null) { append(sign); continue }
            val letter = LETTERS[ch]
            if (letter == null) { if (ch != PULLI && ch != 'ஃ') append(ch); continue }
            append(letter)
            val next = text.getOrNull(i + 1)
            // A Tamil consonant carries an "a" unless something else follows it.
            if (ch !in 'அ'..'ஔ' && next != PULLI && next !in SIGNS) append('a')
        }
    }

    fun words(text: String): List<String> = latin(java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC).lowercase())
        .split(Regex("[^\\p{L}\\p{N}]+")).map(::sound).filter { it.isNotEmpty() }

    private fun sound(word: String): String {
        var w = word
        for ((from, to) in SPELLINGS) w = w.replace(from, to)
        return buildString { for (ch in w) if (isEmpty() || last() != ch) append(ch) }.let { SAME[it] ?: it }
    }

    /** Spellings of one word that differ by more than sound. The Tamil letters give the form on the right. */
    private val SAME = mapOf("kovil" to "koyil", "koil" to "koyil", "kolil" to "koyil")

    private fun bones(w: String) = w.filterIndexed { i, ch -> i == 0 || ch !in "aeiouy" }

    /** 0 is no match. Higher is better. */
    fun score(query: String, v: Venue): Int {
        val q = words(query)
        if (q.isEmpty()) return 0
        val names = listOfNotNull(v.name, v.tamil).map(::words); val all = names + listOfNotNull(v.address).map(::words)
        val joined = q.joinToString("")
        return maxOf(
            names.maxOf { n -> n.joinToString("").let { if (it == joined) 100 else if (it.startsWith(joined)) 80 else 0 } },
            all.withIndex().maxOf { (i, n) -> match(q, n) / if (i < names.size) 1 else 2 },
        )
    }

    private fun match(q: List<String>, words: List<String>): Int {
        var worst = 70
        for (one in q) {
            val b = bones(one)
            val s = words.maxOfOrNull { w ->
                when {
                    w == one -> 70
                    w.startsWith(one) -> 60
                    one.length >= 4 && w.contains(one) -> 45
                    b.length >= 3 && bones(w) == b -> 40
                    b.length >= 4 && bones(w).startsWith(b) -> 30
                    else -> 0
                }
            } ?: 0
            if (s == 0) return 0
            worst = minOf(worst, s)
        }
        return worst
    }

    fun find(query: String, venues: List<Venue>, near: Spot? = null, most: Int = 20): List<Venue> =
        venues.mapNotNull { v -> score(query, v).takeIf { it > 0 }?.let { v to it } }
            .sortedWith(compareByDescending<Pair<Venue, Int>> { it.second }.thenByDescending { it.first.trust }.thenBy { p -> near?.let { metres(it, p.first.spot) } ?: 0.0 }.thenBy { it.first.id })
            .take(most).map { it.first }
}
