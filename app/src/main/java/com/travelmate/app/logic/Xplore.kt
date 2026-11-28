package com.travelmate.app.logic

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Everything about XPLORE (the luxury travel atelier in Mumbai) in one place: contact details, the seven services, the founders,
 * and the exact texts for WhatsApp and email. Wording is copied from xplorejbl.com. Pure Kotlin so it is unit-tested.
 *
 * Privacy: messages are only built here. The app opens WhatsApp or email and the member taps Send. Nothing goes to a server.
 */
object XploreContact {
    const val KRISHNA_NAME = "Krishna"
    const val KRISHNA_ROLE = "Co-founder, Head of Travel Design"
    const val KRISHNA_PHONE = "+91 91521 11077"
    const val KRISHNA_WA = "919152111077"

    const val VAIBHAV_NAME = "Vaibhav"
    const val VAIBHAV_ROLE = "Co-founder, Head of Concierge Operations"
    const val VAIBHAV_PHONE = "+91 99302 07836"
    const val VAIBHAV_WA = "919930207836"

    const val OFFICE_PHONE = "+91 96193 07411"
    const val OFFICE_TEL = "+919619307411"

    const val EMAIL = "xplore.jbl@gmail.com"
    const val INSTAGRAM_URL = "https://www.instagram.com/xplore.jbl/"
    const val INSTAGRAM_HANDLE = "@xplore.jbl"
    const val WEBSITE = "https://xplorejbl.com"
    const val ADDRESS = "Bandra Kurla Complex, Mumbai, Maharashtra 400051, India"

    const val HOURS_TEXT = "Mon-Sat, 10 AM - 6 PM IST"
    const val RESPONSE_PROMISE = "Direct founder response under 4 hours"
    const val ATTRIBUTION = "Sent from the Travel Buddy app"
}

data class XploreFounder(val name: String, val fullName: String, val role: String, val phone: String, val whatsapp: String)

data class XploreStep(val title: String, val detail: String)

data class XploreService(val title: String, val shortTitle: String, val tagline: String, val steps: List<XploreStep>)

object Xplore {

    val founders = listOf(
        XploreFounder("Krishna", "Krishna Timbadia", "Co-founder, Head of Travel Design", XploreContact.KRISHNA_PHONE, XploreContact.KRISHNA_WA),
        XploreFounder("Vaibhav", "Vaibhav Doshi", "Co-founder, Head of Concierge Operations", XploreContact.VAIBHAV_PHONE, XploreContact.VAIBHAV_WA),
    )

    val moods = listOf("The Escape", "The Indulgence", "The Explorer", "The Romance", "The Cultural Journey", "The Wild", "The Family Edit")

    /** A short list of ideas for the destination box. Free text is always allowed. */
    val destinationSuggestions = listOf(
        "Rajasthan", "Kashmir", "Kerala", "Goa", "Ladakh", "Maldives", "Bali", "Dubai", "Switzerland",
        "Amalfi Coast", "Japan", "Thailand", "Singapore", "Kenya safari", "Ranthambore", "Andaman",
    )

    val services: List<XploreService> = listOf(
        XploreService(
            "Domestic & International Air Ticketing", "Air Ticketing",
            "First, Business & Private Charter routing across India and 100+ countries.",
            listOf(
                XploreStep("Route Strategy", "Optimal transit windows, cabin layouts, and fare privileges."),
                XploreStep("Precision Issuance", "Preferred seats, dining, baggage, and miles locked pre-flight."),
                XploreStep("Live Flight Watch", "24/7 connection protection and instant re-accommodation."),
            ),
        ),
        XploreService(
            "Global Visa & Passport Assistance", "Visa & Passport",
            "Precision consular dossiers, priority VFS slots & Indian frontier permits.",
            listOf(
                XploreStep("Eligibility Audit", "Passport validity, timelines, and multi-entry rules verified."),
                XploreStep("Dossier Curation", "Forms, cover letters, and financials checked for accuracy."),
                XploreStep("Biometrics & Track", "Appointment scheduling and live passport dispatch tracking."),
            ),
        ),
        XploreService(
            "Executive Corporate Travel & MICE", "Corporate Travel",
            "C-suite mobility, board retreats & global summits with founder oversight.",
            listOf(
                XploreStep("Profile Setup", "Seating, hotel loyalty tiers, and billing policies mapped."),
                XploreStep("Turnkey Execution", "Flights, suites, boardrooms, and fleets locked under one desk."),
                XploreStep("24/7 Command", "Live travel support backed by audit-ready GST statements."),
            ),
        ),
        XploreService(
            "Private Wildlife & Safari Expeditions", "Wildlife Safaris",
            "Core-zone Indian tiger reserves & private African Big Five conservancies.",
            listOf(
                XploreStep("Zone Strategy", "Dates matched with wildlife movement and core permit windows."),
                XploreStep("Lodge Pairing", "Intimate conservation lodges reserved with senior naturalists."),
                XploreStep("Bush Logistics", "Charter aircraft and private 4x4 transfers choreographed."),
            ),
        ),
        XploreService(
            "Curated Luxury Staycations & Escapes", "Staycations",
            "Restorative weekend sanctuaries, heritage forts & short-haul island retreats.",
            listOf(
                XploreStep("Mood Brief", "Choose a 2-hour coastal drive, hill spa, or short flight."),
                XploreStep("Suite Selection", "Signature view suites and pool pavilions over base rooms."),
                XploreStep("Seamless Arrival", "Transfers, spa slots, and dining tables ready before arrival."),
            ),
        ),
        XploreService(
            "Private Luxury Villas & Estate Buyouts", "Luxury Villas",
            "Architectural private homes, cliffside infinity pools & alpine chalets.",
            listOf(
                XploreStep("Estate Matching", "Bedroom parity, pool privacy, and staff matched to your group."),
                XploreStep("Culinary Brief", "Custom menus and pantries aligned with your villa chef."),
                XploreStep("Villa Concierge", "Yachts, chauffeurs, and tables managed throughout your stay."),
            ),
        ),
        XploreService(
            "Bespoke Journey Planning & Curation", "Bespoke Planning",
            "Blank-canvas luxury itineraries across all 28 Indian States & 100+ countries.",
            listOf(
                XploreStep("Private Consult", "An unhurried conversation around your pace, dates, and dreams."),
                XploreStep("Custom Blueprint", "Bespoke curation of sanctuaries, flights, and private access."),
                XploreStep("Founder Oversight", "Every booking, transfer, and live adjustment handled for you."),
            ),
        ),
    )

    /** Timing choices: "Immediate / Flexible" and the next six months counted from [today]. */
    fun timingOptions(today: LocalDate): List<String> {
        val out = mutableListOf("Immediate / Flexible")
        for (i in 0 until 6) {
            val d = today.withDayOfMonth(1).plusMonths(i.toLong())
            val name = d.month.name.lowercase().replaceFirstChar { it.uppercase() }
            out += if (d.year != today.year) "$name ${d.year}" else name
        }
        return out
    }

    // ---- validation (mirrors the site) ----

    fun isValidName(name: String): Boolean = name.count { it.isLetter() } >= 2

    /** 7 to 15 digits; only digits, +, spaces, dashes, dots and brackets are allowed. */
    fun isValidPhone(phone: String): Boolean {
        val p = phone.trim()
        if (p.isEmpty() || p.any { !(it.isDigit() || it in "+ -().") }) return false
        return p.count { it.isDigit() } in 7..15
    }

    fun isValidPartySize(n: Int): Boolean = n in 1..50

    fun isValidDestination(d: String): Boolean = d.isNotBlank()

    /** Plain message for the first problem, or null when all is fine. */
    fun nameProblem(name: String): String? = if (isValidName(name)) null else "Please type your name (at least 2 letters)."
    fun phoneProblem(phone: String): String? = if (isValidPhone(phone)) null else "Please type a phone number with 7 to 15 digits."
    fun partyProblem(n: Int): String? = if (isValidPartySize(n)) null else "Party size must be between 1 and 50 guests."
    fun destinationProblem(d: String): String? = if (isValidDestination(d)) null else "Please tell us where you would like to go."

    /** Keeps digits only, as wa.me wants. "+91 91521-11077" becomes "919152111077". */
    fun waDigits(number: String): String = number.filter { it.isDigit() }

    /** Percent-encodes UTF-8 text. Spaces become %20 (not +) so it is safe in wa.me and mailto links. */
    fun urlEncode(text: String): String {
        val sb = StringBuilder()
        for (b in text.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (c < 128 && (ch.isLetterOrDigit() || ch in "-_.~")) sb.append(ch)
            else sb.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
        }
        return sb.toString()
    }

    fun whatsappUrl(number: String, text: String): String = "https://wa.me/${waDigits(number)}?text=${urlEncode(text)}"

    fun mailtoUrl(to: String, subject: String, body: String): String = "mailto:$to?subject=${urlEncode(subject)}&body=${urlEncode(body)}"

    // ---- messages ----

    private fun attribution(memberName: String?): String {
        val m = memberName?.trim().orEmpty()
        return if (m.isEmpty()) XploreContact.ATTRIBUTION else "${XploreContact.ATTRIBUTION} (member: $m)"
    }

    private fun guests(n: Int) = "$n ${if (n == 1) "guest" else "guests"}"

    data class JourneyRequest(
        val destination: String, val timing: String, val partySize: Int, val mood: String,
        val name: String, val phone: String, val wishes: String,
    )

    fun journeyMessage(req: JourneyRequest, recipient: String = XploreContact.KRISHNA_NAME, memberName: String? = null): String {
        val lines = listOf(
            req.name.trim().takeIf { it.isNotEmpty() }?.let { "Name: $it" },
            req.phone.trim().takeIf { it.isNotEmpty() }?.let { "Phone: $it" },
            req.destination.trim().takeIf { it.isNotEmpty() }?.let { "Destination: $it" },
            req.timing.trim().takeIf { it.isNotEmpty() }?.let { "Travel Season: $it" },
            if (req.partySize > 0) "Party: ${guests(req.partySize)}" else null,
            req.mood.trim().takeIf { it.isNotEmpty() }?.let { "Experience Mood: $it" },
            req.wishes.trim().takeIf { it.isNotEmpty() }?.let { "Special Preferences: $it" },
        ).filterNotNull()
        return buildString {
            append("Hello $recipient,\n\nI would like to plan a bespoke journey with XPLORE.\n\n")
            append(lines.joinToString("\n"))
            append("\n\nPlease share tailored itinerary options and next steps.\n\n")
            append(attribution(memberName))
        }
    }

    data class ConsultationRequest(val name: String, val phone: String, val destination: String, val timing: String)

    fun consultationMessage(req: ConsultationRequest, memberName: String? = null): String {
        val lines = listOf(
            req.name.trim().takeIf { it.isNotEmpty() }?.let { "Name: $it" },
            req.phone.trim().takeIf { it.isNotEmpty() }?.let { "Phone: $it" },
            req.destination.trim().takeIf { it.isNotEmpty() }?.let { "Desired Destination: $it" },
            req.timing.trim().takeIf { it.isNotEmpty() }?.let { "Travel Dates or Season: $it" },
        ).filterNotNull()
        return buildString {
            append("Hello XPLORE, I would like to book a complimentary travel consultation.")
            if (lines.isNotEmpty()) append("\n\n").append(lines.joinToString("\n"))
            append("\n\nPlease suggest a time between Mon-Sat, 10 AM - 6 PM IST.\n\n")
            append(attribution(memberName))
        }
    }

    fun genericMessage(memberName: String? = null): String =
        "Hello XPLORE, I would like to plan a personalized journey. Please help me explore the right options.\n\n${attribution(memberName)}"

    fun serviceEnquiryMessage(serviceTitle: String, memberName: String? = null): String =
        "Hello XPLORE, I would like to know more about \"$serviceTitle\". Please share the details.\n\n${attribution(memberName)}"

    // ---- consultation hours (always India time, whatever the phone's zone) ----

    val IST: ZoneId = ZoneId.of("Asia/Kolkata")

    /** Open Monday to Saturday from 10:00 up to (not including) 18:00 India time. */
    fun isConsultationOpenNow(now: ZonedDateTime): Boolean {
        val t = now.withZoneSameInstant(IST)
        if (t.dayOfWeek == DayOfWeek.SUNDAY) return false
        val minutes = t.hour * 60 + t.minute
        return minutes in (10 * 60) until (18 * 60)
    }
}
