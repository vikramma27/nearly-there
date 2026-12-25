package app.nearlythere.engine

enum class Category { THEATRE, MALL, SHOPPING, RESTAURANT, CAFE, HOTEL, BEACH, PARK }

/** How sure we are of a place. Only a person who stood at the entrance makes it VERIFIED. */
enum class Trust { UNVERIFIED, CHECKED_ONLINE, VERIFIED }

/** Everything that is not known stays null and is shown as "unverified". Nothing is ever filled in by guessing. */
data class Venue(
    val id: String, val category: Category, val name: String, val spot: Spot,
    val tamil: String? = null, val address: String? = null, val hours: String? = null, val price: Int? = null,
    val trust: Trust = Trust.UNVERIFIED, /** The day it was checked, as 2026-12-25. */ val checked: String? = null,
)
