package com.travelmate.app.logic

import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Base64

enum class XpKind(val label: String) {
    FLIGHT("Flight"), STAY("Stay"), TRANSFER("Transfer"), DINING("Dining"), ACTIVITY("Activity"), NOTE("Note");
    companion object { fun of(s: String): XpKind = values().firstOrNull { it.name.equals(s.trim(), ignoreCase = true) } ?: NOTE }
}

data class XpHotel(val name: String, val address: String, val phone: String, val lat: Double?, val lon: Double?, val notes: String)
data class XpContact(val role: String, val name: String, val phone: String)
data class XpItem(
    /** null = no set time (shown first; the Plan gets it at 09:00). */
    val time: LocalTime?, val kind: XpKind, val title: String, val place: String,
    val lat: Double?, val lon: Double?, val notes: String, val confirmation: String, val contactIndex: Int?,
)
data class XpDay(val date: LocalDate, val title: String, val items: List<XpItem>)

/** One trip prepared by XPLORE. [packageText] is the full signed "XPT1-..." text it came from (empty for a trip not yet packed). */
data class XpTrip(
    val id: String, val title: String, val client: String,
    val startDay: LocalDate, val endDay: LocalDate, val tz: String,
    val travellers: List<String>, val hotel: XpHotel?, val contacts: List<XpContact>, val days: List<XpDay>, val notes: String,
    val packageText: String = "",
) {
    val zone: ZoneId get() = runCatching { ZoneId.of(tz) }.getOrDefault(ZoneId.of("Asia/Kolkata"))
    fun contactFor(item: XpItem): XpContact? = item.contactIndex?.let { contacts.getOrNull(it) }
    fun driver(): XpContact? = contacts.firstOrNull { it.role.contains("driver", ignoreCase = true) }
}

/** What happened when a trip package was checked. Plain-English [message] is safe to show. */
sealed class TripCheck(val message: String) {
    data class Verified(val trip: XpTrip) : TripCheck("From XPLORE, verified.")
    object BadSignature : TripCheck("This trip file is not genuine, or it was changed. Please ask XPLORE to send it again.")
    data class Malformed(val why: String = "") : TripCheck(
        "That does not look like an XPLORE trip. Please paste the whole code or choose the .xptrip file." + if (why.isEmpty()) "" else " ($why)")
    object TooOld : TripCheck("This trip has already finished a while ago, so it was not added. Please ask XPLORE if you need it.")
}

typealias ItineraryImportResult = TripCheck

/** Day-count words shown on the trip screen. */
sealed class TripStatus(val text: String) {
    class Upcoming(val days: Long) : TripStatus(if (days == 1L) "Starts tomorrow" else "$days days to go")
    class Running(val day: Int, val of: Int) : TripStatus("Day $day of $of")
    object Done : TripStatus("Trip completed")
}

object Itinerary {
    const val PREFIX = "XPT1-"
    const val MAX_PAYLOAD_BYTES = 200 * 1024
    const val MAX_PACKAGE_CHARS = 300 * 1024
    const val MAX_DAYS = 60
    const val MAX_ITEMS_PER_DAY = 60
    const val MAX_CONTACTS = 20
    /** A trip that ended more than this many days ago is refused. */
    const val OLD_AFTER_DAYS = 30L
    private const val MAX_TEXT = 4000

    private val B64U_DEC get() = Base64.getUrlDecoder()
    private val B64U_ENC get() = Base64.getUrlEncoder().withoutPadding()

    /** Builds the package text from bytes and a signature. The app never signs; this is only for tools and tests. */
    fun pack(payload: ByteArray, signature: ByteArray): String = PREFIX + B64U_ENC.encodeToString(payload) + "." + B64U_ENC.encodeToString(signature)

    /** Checks package text. Never throws. [publicKeyB64] is a parameter so tests can use a throw-away key. */
    fun verify(text: String, today: LocalDate = LocalDate.now(), publicKeyB64: String = Entitlement.PUBLIC_KEY_B64): TripCheck = try {
        check(text, today, publicKeyB64)
    } catch (e: Throwable) {
        TripCheck.Malformed()
    }

    private fun check(raw: String, today: LocalDate, publicKeyB64: String): TripCheck {
        if (raw.length > MAX_PACKAGE_CHARS * 2) return TripCheck.Malformed("too big")
        val code = raw.filterNot { it.isWhitespace() }.removePrefix("﻿")
        if (code.length > MAX_PACKAGE_CHARS) return TripCheck.Malformed("too big")
        if (!code.startsWith(PREFIX)) return TripCheck.Malformed()
        val parts = code.substring(PREFIX.length).split('.')
        if (parts.size != 2 || parts[0].isEmpty() || parts[1].isEmpty()) return TripCheck.Malformed()
        val payload = B64U_DEC.decode(parts[0])
        val sig = B64U_DEC.decode(parts[1])
        if (payload.size > MAX_PAYLOAD_BYTES) return TripCheck.Malformed("too big")

        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64)))
        val ok = try {
            Signature.getInstance("SHA256withECDSA").run { initVerify(pub); update(payload); verify(sig) }
        } catch (e: java.security.SignatureException) { false }
        if (!ok) return TripCheck.BadSignature

        val trip = when (val r = parse(String(payload, Charsets.UTF_8))) {
            is Parsed.Bad -> return TripCheck.Malformed(r.why)
            is Parsed.Ok -> r.trip.copy(packageText = code)
        }
        if (ChronoUnit.DAYS.between(trip.endDay, today) > OLD_AFTER_DAYS) return TripCheck.TooOld
        return TripCheck.Verified(trip)
    }

    /** Pulls the XPT1 code out of a longer message (like a WhatsApp text around the code) and checks it. Never throws. */
    fun verifyFromText(text: String, today: LocalDate = LocalDate.now(), publicKeyB64: String = Entitlement.PUBLIC_KEY_B64): TripCheck = try {
        extract(text, today, publicKeyB64)
    } catch (e: Throwable) { TripCheck.Malformed() }

    private fun extract(text: String, today: LocalDate, key: String): TripCheck {
        val at = text.indexOf(PREFIX)
        if (at < 0) return TripCheck.Malformed()
        val tokens = text.substring(at).split(Regex("\\s+")).filter { it.isNotEmpty() }
        val ok = Regex("[A-Za-z0-9_\\-.]+")
        val run = ArrayList<String>()
        for (t in tokens) { if (ok.matches(t)) run += t else break }
        // Trailing words of the message can look like code, so drop them one by one until the check passes.
        var first: TripCheck? = null
        var n = run.size
        var tries = 0
        while (n >= 1 && tries < 12) {
            val r = verify(run.take(n).joinToString(""), today, key)
            if (r is TripCheck.Verified || r is TripCheck.TooOld) return r
            if (first == null) first = r
            n--; tries++
        }
        return first ?: TripCheck.Malformed()
    }

    // ---- reading the JSON ----

    internal sealed class Parsed { class Ok(val trip: XpTrip) : Parsed(); class Bad(val why: String) : Parsed() }

    private fun str(o: JSONObject, k: String): String {
        val v = o.opt(k)
        return if (v is String) v.trim().take(MAX_TEXT) else if (v is Number || v is Boolean) v.toString() else ""
    }

    private fun num(o: JSONObject, k: String, lo: Double, hi: Double): Double? {
        val v = o.opt(k)
        val d = when (v) { is Number -> v.toDouble(); is String -> v.trim().toDoubleOrNull(); else -> null } ?: return null
        return if (d.isNaN() || d < lo || d > hi) null else d
    }
    private fun lat(o: JSONObject) = num(o, "lat", -90.0, 90.0)
    private fun lon(o: JSONObject) = num(o, "lon", -180.0, 180.0)

    private fun date(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()
    private fun time(s: String): LocalTime? = runCatching { LocalTime.parse(s.trim()) }.getOrNull()

    internal fun parse(json: String): Parsed {
        val o = try { JSONObject(json) } catch (e: Exception) { return Parsed.Bad("not readable") }
        if (o.optInt("v", -1) != 1) return Parsed.Bad("unknown version")
        val id = str(o, "id").take(64)
        if (id.isEmpty()) return Parsed.Bad("no trip id")
        val title = str(o, "title")
        if (title.isEmpty()) return Parsed.Bad("no title")
        val start = date(str(o, "startDay")) ?: return Parsed.Bad("bad start day")
        val end = date(str(o, "endDay")) ?: return Parsed.Bad("bad end day")
        if (end.isBefore(start)) return Parsed.Bad("end day is before start day")
        val tz = str(o, "tz").ifEmpty { "Asia/Kolkata" }
        if (runCatching { ZoneId.of(tz) }.isFailure) return Parsed.Bad("unknown time zone")

        val travellers = (o.optJSONArray("travellers") ?: JSONArray()).let { a ->
            (0 until a.length()).mapNotNull { (a.opt(it) as? String)?.trim()?.take(120)?.ifEmpty { null } }
        }
        val hotel = o.optJSONObject("hotel")?.let { h ->
            val name = str(h, "name")
            if (name.isEmpty()) null else XpHotel(name, str(h, "address"), str(h, "phone"), lat(h), lon(h), str(h, "notes"))
        }
        val ca = o.optJSONArray("contacts") ?: JSONArray()
        if (ca.length() > MAX_CONTACTS) return Parsed.Bad("too many contacts")
        // Keep positions: a bad contact becomes an empty slot so contactIndex numbers still line up.
        val contacts = (0 until ca.length()).map { i ->
            val c = ca.optJSONObject(i)
            if (c == null) XpContact("", "", "") else XpContact(str(c, "role"), str(c, "name"), str(c, "phone"))
        }
        val da = o.optJSONArray("days") ?: return Parsed.Bad("no days")
        if (da.length() > MAX_DAYS) return Parsed.Bad("more than $MAX_DAYS days")
        val days = ArrayList<XpDay>()
        for (i in 0 until da.length()) {
            val d = da.optJSONObject(i) ?: return Parsed.Bad("day ${i + 1} is damaged")
            val dd = date(str(d, "date")) ?: return Parsed.Bad("day ${i + 1} has a bad date")
            val ia = d.optJSONArray("items") ?: JSONArray()
            if (ia.length() > MAX_ITEMS_PER_DAY) return Parsed.Bad("too many items on day ${i + 1}")
            val items = ArrayList<XpItem>()
            for (j in 0 until ia.length()) {
                val it = ia.optJSONObject(j) ?: continue
                val t = str(it, "title")
                if (t.isEmpty()) continue
                val ts = str(it, "time")
                val ci = (it.opt("contactIndex") as? Number)?.toInt()?.takeIf { x -> x in contacts.indices }
                items += XpItem(time(ts), XpKind.of(str(it, "kind")), t, str(it, "place"), lat(it), lon(it), str(it, "notes"), str(it, "confirmation"), ci)
            }
            days += XpDay(dd, str(d, "title"), items.sortedBy { x -> x.time ?: LocalTime.MIN })
        }
        days.sortBy { it.date }
        return Parsed.Ok(XpTrip(id, title, str(o, "client"), start, end, tz, travellers, hotel, contacts, days, str(o, "notes")))
    }

    // ---- day counts ----

    fun status(trip: XpTrip, today: LocalDate): TripStatus = when {
        today.isBefore(trip.startDay) -> TripStatus.Upcoming(ChronoUnit.DAYS.between(today, trip.startDay))
        today.isAfter(trip.endDay) -> TripStatus.Done
        else -> TripStatus.Running((ChronoUnit.DAYS.between(trip.startDay, today) + 1).toInt(), (ChronoUnit.DAYS.between(trip.startDay, trip.endDay) + 1).toInt())
    }

    /** Index of the day to open: today's, else the first one still to come, else null. */
    fun focusDay(trip: XpTrip, today: LocalDate): Int? =
        trip.days.indexOfFirst { it.date == today }.takeIf { it >= 0 } ?: trip.days.indexOfFirst { it.date.isAfter(today) }.takeIf { it >= 0 }

    // ---- Plan events ----

    data class PlanEvent(val title: String, val timeMillis: Long, val notes: String, val placeName: String?, val lat: Double?, val lon: Double?)

    /** The Plan items an import creates: one per dated item. An item with no time goes at 09:00. Times are in the trip's own time zone. */
    fun planEvents(trip: XpTrip): List<PlanEvent> = trip.days.flatMap { day ->
        day.items.map { it ->
            val ms = day.date.atTime(it.time ?: LocalTime.of(9, 0)).atZone(trip.zone).toInstant().toEpochMilli()
            val notes = buildList {
                add("${trip.title}${if (day.title.isNotEmpty()) " · " + day.title else ""}")
                if (it.place.isNotEmpty()) add("Place: ${it.place}")
                if (it.confirmation.isNotEmpty()) add("Confirmation: ${it.confirmation}")
                trip.contactFor(it)?.let { c -> add("Contact: ${c.name} ${c.phone}".trim()) }
                if (it.notes.isNotEmpty()) add(it.notes)
            }.joinToString("\n")
            PlanEvent(it.title, ms, notes, it.place.ifEmpty { null }, if (it.lon != null) it.lat else null, if (it.lat != null) it.lon else null)
        }
    }

    /** "geo:" link for Directions. */
    fun geoUri(lat: Double, lon: Double, label: String): String = "geo:$lat,$lon?q=$lat,$lon(${label.replace("(", " ").replace(")", " ").replace("&", " ").replace("#", " ").replace(" ", "%20")})"

    fun whatsAppDigits(phone: String): String = phone.filter { it.isDigit() }
}
