package com.travelmate.app.logic

/** Plain, honest words about what works with no signal right now. Shown on the Maps screen as one short line, with the details behind an "i". */
object OfflineStatus {
    /** The one short line. */
    fun summary(online: Boolean, readyAreas: Int): String {
        val areas = if (readyAreas > 0) "$readyAreas offline map ${if (readyAreas == 1) "area" else "areas"} saved" else "No offline maps saved yet"
        return if (online) areas else "You are offline. $areas"
    }

    /** The details: what works with no signal and what does not. */
    fun lines(online: Boolean, readyAreas: Int, areasWithPlaces: Int, savedPlaces: Int): List<String> = buildList {
        add(if (readyAreas > 0) "Map: works offline in your $readyAreas saved ${if (readyAreas == 1) "area" else "areas"}. Elsewhere it needs internet."
            else "Map: needs internet. Save an area under Offline maps to use it offline.")
        add(if (areasWithPlaces > 0) "Nearby places: work offline in saved areas."
            else "Nearby places: only the last list you updated works offline.")
        add("Your saved places: always work offline ($savedPlaces saved).")
        add("Directions: a new route needs internet. A route you already saved can be followed with no signal, and so can an offline maps app such as Organic Maps.")
        if (!online) add("You are offline now.")
    }
}
