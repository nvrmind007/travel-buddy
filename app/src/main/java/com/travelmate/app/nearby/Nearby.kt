package com.travelmate.app.nearby

import com.travelmate.app.ai.Http
import com.travelmate.app.data.Place
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

class NearbyException(message: String) : Exception(message)

/**
 * Finds restaurants, hospitals, pharmacies, ATMs, transport and police near a point, using OpenStreetMap data from the
 * free Overpass service. Only the coordinates are sent. The results are saved on the phone, so the list works offline.
 */
object Nearby {
    const val FOOD = "FOOD"; const val VEG = "VEG"; const val HOSPITAL = "HOSPITAL"; const val PHARMACY = "PHARMACY"
    const val ATM = "ATM"; const val TRANSPORT = "TRANSPORT"; const val POLICE = "POLICE"

    val labels = linkedMapOf(FOOD to "Food", VEG to "Vegetarian", HOSPITAL to "Hospitals", PHARMACY to "Pharmacies", ATM to "ATMs and banks", TRANSPORT to "Transport", POLICE to "Police")

    /** Public Overpass servers, tried in order. Any one of them can be busy or down. Tests point this at a local fake. */
    internal var servers = listOf(
        "https://overpass.openstreetmap.fr/api/interpreter", "https://overpass.private.coffee/api/interpreter",
        "https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter",
    )
    private var lastFetchAt = 0L
    internal var readTimeoutMs = 15_000
    internal fun resetThrottle() { lastFetchAt = 0L }

    /** True when the saved list already covers this spot: same area (within 150 m), the radius is big enough and it is under 6 hours old. */
    fun isFresh(savedLat: Double, savedLon: Double, savedAtMillis: Long, savedRadiusM: Int, lat: Double, lon: Double, radiusM: Int, now: Long = System.currentTimeMillis()): Boolean =
        savedAtMillis > 0 && now - savedAtMillis < 6 * 3_600_000L && savedRadiusM >= radiusM &&
            com.travelmate.app.logic.Geo.distanceKm(savedLat, savedLon, lat, lon) * 1000.0 < 150.0

    /** The Overpass question for everything useful within [radiusM] metres. Kept small on purpose. */
    fun query(lat: Double, lon: Double, radiusM: Int = 1000): String {
        val a = "(around:$radiusM,${"%.5f".format(java.util.Locale.US, lat)},${"%.5f".format(java.util.Locale.US, lon)})"
        return "[out:json][timeout:25];(" +
            "node$a[amenity~\"^(restaurant|cafe|fast_food|hospital|clinic|pharmacy|atm|bank|police|taxi)$\"];" +
            "node$a[highway=bus_stop];node$a[railway~\"^(station|subway_entrance|tram_stop)$\"];" +
            ");out body 250;"
    }

    /** The category and any extra facts for one OpenStreetMap place, or null if it is not one we show. */
    internal fun classify(tags: JSONObject): Pair<String, String>? {
        val amenity = tags.optString("amenity")
        val diet = tags.optString("diet:vegetarian") in setOf("yes", "only") || tags.optString("diet:vegan") in setOf("yes", "only")
        return when {
            amenity in setOf("restaurant", "cafe", "fast_food") -> FOOD to (if (diet) "veg" else "")
            amenity in setOf("hospital", "clinic") -> HOSPITAL to (if (tags.optString("emergency") == "yes") "emergency" else "")
            amenity == "pharmacy" -> PHARMACY to ""
            amenity == "atm" -> ATM to "atm"
            amenity == "bank" -> ATM to "bank"
            amenity == "police" -> POLICE to ""
            amenity == "taxi" -> TRANSPORT to "taxi"
            tags.optString("highway") == "bus_stop" -> TRANSPORT to "bus"
            tags.optString("railway") in setOf("station", "subway_entrance", "tram_stop") -> TRANSPORT to "rail"
            else -> null
        }
    }

    private fun fallbackName(category: String, extra: String) = when {
        category == TRANSPORT && extra == "bus" -> "Bus stop"
        category == TRANSPORT && extra == "rail" -> "Station"
        category == TRANSPORT -> "Taxi stand"
        category == ATM && extra == "bank" -> "Bank"
        category == ATM -> "ATM"
        else -> labels[category]?.removeSuffix("s") ?: "Place"
    }

    /** Reads the Overpass reply. Skips anything incomplete. */
    fun parse(json: String, now: Long = System.currentTimeMillis()): List<Place> {
        val root = try { JSONObject(json) } catch (e: JSONException) { throw NearbyException("The places service sent a reply the app could not read.") }
        val arr = root.optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<Place>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val tags = e.optJSONObject("tags") ?: continue
            if (!e.has("lat") || !e.has("lon") || !e.has("id")) continue
            val (cat, extra) = classify(tags) ?: continue
            val name = tags.optString("name:en").ifBlank { tags.optString("name") }.ifBlank { fallbackName(cat, extra) }
            out += Place(e.getLong("id"), name.take(80), cat, e.getDouble("lat"), e.getDouble("lon"), extra, now)
        }
        return out
    }

    /** Downloads places near a point. At most one request a minute, to be fair to the free service. */
    suspend fun fetch(lat: Double, lon: Double, radiusM: Int = 1000): List<Place> = withContext(Dispatchers.IO) {
        val wait = 60_000L - (System.currentTimeMillis() - lastFetchAt)
        if (wait > 0) throw NearbyException("Please wait ${wait / 1000 + 1} seconds before updating again.")
        val body = "data=" + URLEncoder.encode(query(lat, lon, radiusM), "UTF-8")
        var last: NearbyException? = null
        for (server in servers) {
            try {
                val r = Http.call("POST", server, mapOf("Content-Type" to "application/x-www-form-urlencoded", "User-Agent" to "TravelMate/0.1 (Android; nearby places)"), body, readTimeoutMs)
                if (r.status in 200..299) {
                    val places = try { parse(r.body) } catch (e: NearbyException) { last = e; continue }      // a damaged reply: try the next server
                    lastFetchAt = System.currentTimeMillis(); return@withContext places
                }
                last = NearbyException(if (r.status == 429 || r.status == 504 || r.status == 503 || r.status == 502) "The places service is busy. Try again in a minute." else "The places service answered ${r.status}.")
            } catch (e: com.travelmate.app.ai.AiException) { last = NearbyException("The places service did not answer: there is no internet, or the free service is busy. Try again in a minute.") }
        }
        throw last ?: NearbyException("The places service is not available.")
    }
}
