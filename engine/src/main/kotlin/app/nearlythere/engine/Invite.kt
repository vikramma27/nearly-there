package app.nearlythere.engine

import java.util.Random

/** Eight signs that nobody confuses: no 0 and O, no 1, I and L. There are over 850 billion of them, and each lives a few hours. */
object Invite {
    const val SIGNS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val LENGTH = 8

    fun make(random: Random): String = String(CharArray(LENGTH) { SIGNS[random.nextInt(SIGNS.length)] })
    fun show(code: String) = code.chunked(4).joinToString(" ")

    /** Finds the code in a link, in a whole pasted message, or typed with spaces, dashes and small letters. */
    fun find(text: String): String? {
        Regex("/m/([0-9A-Za-z]{$LENGTH})(?![0-9A-Za-z])").findAll(text).map { it.groupValues[1].uppercase() }.firstOrNull(::valid)?.let { return it }
        val typed = text.uppercase().filter { it.isLetterOrDigit() }
        if (typed.length == LENGTH) return typed.takeIf(::valid)
        return Regex("(?<![0-9A-Za-z])[0-9A-Z]{4}[ -]?[0-9A-Z]{4}(?![0-9A-Za-z])").findAll(text).map { it.value.filter(Char::isLetterOrDigit) }
            .firstOrNull { valid(it) && it.any(Char::isDigit) }
    }

    fun valid(code: String) = code.length == LENGTH && code.all { it in SIGNS }
}
