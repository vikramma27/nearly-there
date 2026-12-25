package app.nearlythere.engine

enum class Category { THEATRE, MALL, SHOPPING, RESTAURANT, CAFE, HOTEL, BEACH, PARK }

/** How sure we are of a place. Only a person who stood at the entrance makes it VERIFIED. */
enum class Trust { UNVERIFIED, CHECKED_ONLINE, VERIFIED }

/** Everything that is not known stays null and is shown as "unverified". Nothing is ever filled in by guessing. */
data class Venue(
    val id: String, val category: Category, val name: String, val spot: Spot,
    val tamil: String? = null, val address: String? = null, val hours: String? = null, val price: Int? = null,
    val trust: Trust = Trust.UNVERIFIED, /** The day it was checked, as 2026-12-25. */ val checked: String? = null,
    /** A second, independent list knows it as well. */ val second: Boolean = false,
    /** The month in which someone last touched its entry in the map, as 2026-12. */ val seen: String? = null,
) {
    /**
     * Is there a good reason to believe that this place is still there? Someone checked it, or two independent lists know it, or someone looked after its entry
     * in the last two years. Beaches and parks do not close down. [month] is the present one, as 2026-12.
     */
    fun likely(month: String): Boolean = trust != Trust.UNVERIFIED || second || category == Category.BEACH || category == Category.PARK || seen != null && months(month) - months(seen) <= 24

    private fun months(s: String) = s.substring(0, 4).toInt() * 12 + s.substring(5, 7).toInt()
}
