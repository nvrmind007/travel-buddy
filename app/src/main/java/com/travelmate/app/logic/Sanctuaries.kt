package com.travelmate.app.logic

import org.json.JSONArray
import java.text.Normalizer

/** One curated XPLORE destination (a "sanctuary"), read from the bundled assets/xplore/destinations.json. */
data class Sanctuary(
    val id: String,
    val name: String,
    val city: String,
    val region: String,
    val country: String,
    val countryCode: String,
    val isIndia: Boolean,
    val tagline: String,
    val description: String,
    val longDescription: String,
    val bestSeason: String,
    /** Best months as numbers 1 to 12, in calendar order. */
    val months: List<Int>,
    /** Original photo address on the XPLORE site. The app uses the bundled copy, see [Sanctuaries.imageAsset]. */
    val image: String,
    /** Travel mood ids from the XPLORE site ("travelStyles" there), in the site's mood order. See [Sanctuaries.MOODS_ASSET]. */
    val moods: List<String> = emptyList(),
)

/** One XPLORE "travel mood" such as The Romance. [description] is one plain line for the caption. */
data class SanctuaryMood(val id: String, val label: String, val description: String)

/** Browsing and inspiration data for the Sanctuaries screen and the seasonal guide. Pure logic, no Android. */
object Sanctuaries {
    const val ASSET = "xplore/destinations.json"
    fun imageAsset(s: Sanctuary) = "xplore/img/${s.id}.jpg"

    enum class Filter(val label: String) { ALL("All"), INDIA("India"), INTERNATIONAL("International"), THIS_MONTH("Best this month") }

    private val MONTH_NAMES = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

    /** 1 to 12 gives the English name. Anything else gives an empty text. */
    fun monthName(month: Int): String = MONTH_NAMES.getOrElse(month - 1) { "" }
    fun shortMonth(month: Int): String = monthName(month).take(3)

    /** "December" gives 12, "dec" gives 12, unknown gives null. */
    fun monthNumber(name: String): Int? {
        val n = name.trim().lowercase()
        if (n.length < 3) return null
        val i = MONTH_NAMES.indexOfFirst { it.lowercase() == n || (n.length == 3 && it.lowercase().startsWith(n)) }
        return if (i >= 0) i + 1 else null
    }

    // ------------------------------------------------------------------ loading
    /** Reads the bundled JSON text. Entries without a name or country are skipped. Never throws. */
    fun parse(json: String): List<Sanctuary> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Sanctuary>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name").trim(); val country = o.optString("country").trim()
            val id = o.optString("id").trim()
            if (name.isEmpty() || country.isEmpty() || id.isEmpty()) continue
            val ms = o.optJSONArray("months")
            val months = (0 until (ms?.length() ?: 0)).mapNotNull { monthNumber(ms!!.optString(it)) }.distinct().sorted()
            out += Sanctuary(
                id = id, name = name, city = o.optString("city").trim(), region = o.optString("region").trim(), country = country,
                countryCode = o.optString("countryCode").trim().uppercase(), isIndia = o.optBoolean("isIndia", false),
                tagline = o.optString("tagline").trim(), description = o.optString("description").trim(),
                longDescription = o.optString("longDescription").trim(), bestSeason = o.optString("bestSeason").trim(),
                months = months, image = o.optString("image").trim(),
                moods = o.optJSONArray("moods")?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() }.distinct() } ?: emptyList(),
            )
        }
        return ordered(out)
    }

    /** Stable order: India first, then by name (accents ignored), then by id. */
    fun ordered(list: List<Sanctuary>): List<Sanctuary> =
        list.sortedWith(compareBy<Sanctuary>({ !it.isIndia }, { fold(it.name) }, { it.id }))

    // ------------------------------------------------------------------ search
    /** Lower case, with accents removed: "Île" and "ile" match. */
    fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().trim()

    /** Every word you type must appear in the name, city, region, country or tagline. An empty search gives everything. */
    fun search(list: List<Sanctuary>, query: String): List<Sanctuary> {
        val words = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return list
        return list.filter { s ->
            val hay = fold("${s.name} ${s.city} ${s.region} ${s.country} ${s.tagline}")
            words.all { hay.contains(it) }
        }
    }

    // ------------------------------------------------------------------ continents
    private val CONTINENT: Map<String, String> = buildMap {
        "AT BE CH CZ DK ES FR GB GR IS IT MC NL NO PL PT SE".split(" ").forEach { put(it, "Europe") }
        "BT CN IN ID JP KR LK MV MY NP PH SG TH TW VN".split(" ").forEach { put(it, "Asia") }
        "AE JO OM TR".split(" ").forEach { put(it, "Middle East") }
        "EG MA MU NA SC ZA".split(" ").forEach { put(it, "Africa") }
        "AR BR CA CL CR US".split(" ").forEach { put(it, "Americas") }
        "AU NZ PF".split(" ").forEach { put(it, "Oceania") }
    }
    val CONTINENTS = listOf("Europe", "Asia", "Middle East", "Africa", "Americas", "Oceania")

    /** The area of the world for a country code. "Other" for a code that is not in the small table. */
    fun continent(countryCode: String): String = CONTINENT[countryCode.uppercase()] ?: "Other"

    fun inContinent(list: List<Sanctuary>, continent: String) = list.filter { continent(it.countryCode) == continent }

    // ------------------------------------------------------------------ filters and seasons
    fun bestIn(list: List<Sanctuary>, month: Int): List<Sanctuary> = list.filter { month in it.months }

    fun filter(list: List<Sanctuary>, f: Filter, month: Int): List<Sanctuary> = when (f) {
        Filter.ALL -> list
        Filter.INDIA -> list.filter { it.isIndia }
        Filter.INTERNATIONAL -> list.filter { !it.isIndia }
        Filter.THIS_MONTH -> bestIn(list, month)
    }

    // ------------------------------------------------------------------ moods and wishlist
    /**
     * The seven moods come from the XPLORE site (its "experience moods" list), and each place's moods are the site's own
     * per-place "travelStyles", joined with the site's featured list for each mood. Nothing here is guessed.
     */
    const val MOODS_ASSET = "xplore/moods.json"

    /** Reads moods.json. Entries without an id or label are skipped. Never throws. */
    fun parseMoods(json: String): List<SanctuaryMood> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<SanctuaryMood>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim(); val label = o.optString("label").trim()
            if (id.isEmpty() || label.isEmpty() || out.any { it.id == id }) continue
            out += SanctuaryMood(id, label, o.optString("description").trim())
        }
        return out
    }

    fun byMood(list: List<Sanctuary>, moodId: String): List<Sanctuary> = list.filter { moodId in it.moods }

    /**
     * Every browsing filter in one go: the quick filter, the area, the mood (empty means any), the words typed,
     * and "only these ids" for the wishlist (null means not limited). Order of [list] is kept.
     */
    fun browse(
        list: List<Sanctuary>, filter: Filter, month: Int, area: String = "", mood: String = "", query: String = "", onlyIds: Collection<String>? = null,
    ): List<Sanctuary> {
        var l = filter(list, filter, month)
        if (area.isNotEmpty()) l = inContinent(l, area)
        if (mood.isNotEmpty()) l = byMood(l, mood)
        if (onlyIds != null) { val keep = onlyIds.toSet(); l = l.filter { it.id in keep } }
        return search(l, query)
    }

    /** Plain text for sharing the wishlist. Empty list gives an empty text. */
    fun wishlistShareText(names: List<String>): String =
        if (names.isEmpty()) "" else buildString {
            appendLine("My XPLORE wishlist:")
            names.forEach { appendLine("- $it") }
            append("From XPLORE: xplorejbl.com")
        }

    /** Short text such as "Dec to Apr" or "Apr, Jun to Aug". "All year" when every month is listed. */
    fun bestLabel(s: Sanctuary): String {
        val m = s.months
        if (m.isEmpty()) return ""
        if (m.size == 12) return "All year"
        // split the months into runs of following months, joining a run that wraps over December to January
        val runs = mutableListOf<MutableList<Int>>()
        for (x in m) { if (runs.isNotEmpty() && runs.last().last() == x - 1) runs.last().add(x) else runs.add(mutableListOf(x)) }
        if (runs.size > 1 && runs.first().first() == 1 && runs.last().last() == 12) {
            val first = runs.removeAt(0); runs.last().addAll(first)
        }
        return runs.joinToString(", ") { r -> if (r.size == 1) shortMonth(r[0]) else "${shortMonth(r.first())} to ${shortMonth(r.last())}" }
    }

    /** One quiet line for the seasonal guide. It is about planning, not about the weather. */
    fun monthNote(month: Int): String = when (month) {
        1 -> "A new year. A good time to start dreaming about the trips ahead."
        2 -> "A short month, and a good one to book spring and summer trips."
        3 -> "Spring is coming. Many people plan their summer holidays now."
        4 -> "A busy time for travel plans. Book early for the places you love."
        5 -> "The start of the summer holiday season for many families."
        6 -> "School holidays begin for many. Popular places fill up, so ask early."
        7 -> "Mid-year. Good time to plan autumn and winter trips."
        8 -> "Late summer. Start thinking about the festive season trips."
        9 -> "A calm month to plan. Many autumn journeys begin about now."
        10 -> "Festive travel is close. The best rooms and guides go early."
        11 -> "Year-end trips are being booked now. Plan before the rush."
        12 -> "The holiday season. Good to book early, and to keep some days free."
        else -> ""
    }

    /** The Trip planner country code for this place, only when a bundled plan exists. */
    fun plannerIso(s: Sanctuary): String? = s.countryCode.lowercase().takeIf { it.length == 2 && TripPlanner.has(it) }

    fun byId(list: List<Sanctuary>, id: String): Sanctuary? = list.firstOrNull { it.id == id }

    /** Plain text for the Share button. */
    fun shareText(s: Sanctuary): String = buildString {
        appendLine("${s.name}, ${s.country}")
        if (s.tagline.isNotBlank()) appendLine(s.tagline)
        if (s.months.isNotEmpty()) appendLine("Best time to go: ${bestLabel(s)}")
        append("From XPLORE: xplorejbl.com")
    }
}
