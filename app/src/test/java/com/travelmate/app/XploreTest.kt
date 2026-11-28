package com.travelmate.app

import com.travelmate.app.logic.TripContext
import com.travelmate.app.logic.Xplore
import com.travelmate.app.logic.XploreContact
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class XploreTest {
    private val journey = Xplore.JourneyRequest("Maldives", "December", 2, "The Romance", "Asha Rao", "+91 98200 11223", "Water villa")

    @Test fun journeyMessageExact() {
        val expected = "Hello Krishna,\n\nI would like to plan a bespoke journey with XPLORE.\n\n" +
            "Name: Asha Rao\nPhone: +91 98200 11223\nDestination: Maldives\nTravel Season: December\nParty: 2 guests\n" +
            "Experience Mood: The Romance\nSpecial Preferences: Water villa\n\n" +
            "Please share tailored itinerary options and next steps.\n\nSent from the Travel Buddy app"
        assertEquals(expected, Xplore.journeyMessage(journey))
    }

    @Test fun memberNameOnlyWhenGiven() {
        assertTrue(Xplore.journeyMessage(journey, memberName = "Asha").endsWith("Sent from the Travel Buddy app (member: Asha)"))
        assertTrue(Xplore.journeyMessage(journey, memberName = "  ").endsWith("Sent from the Travel Buddy app"))
        assertTrue(Xplore.genericMessage(null).endsWith("Sent from the Travel Buddy app"))
    }

    @Test fun journeySkipsEmptyFieldsAndSingularGuest() {
        val m = Xplore.journeyMessage(journey.copy(wishes = " ", mood = "", partySize = 1))
        assertFalse(m.contains("Special Preferences"))
        assertFalse(m.contains("Experience Mood"))
        assertTrue(m.contains("Party: 1 guest\n"))
    }

    private val fullTrip = TripContext("Italy", "Amalfi", "Hotel Caruso", "Boat tour", "Tomorrow 10:00")

    @Test fun journeyNewFieldsOnlyWhenChosen() {
        val m = Xplore.journeyMessage(journey.copy(budget = "Premium", occasion = "Honeymoon", departureCity = "Mumbai"))
        assertEquals(
            "Hello Krishna,\n\nI would like to plan a bespoke journey with XPLORE.\n\n" +
                "Name: Asha Rao\nPhone: +91 98200 11223\nDestination: Maldives\nDeparture City: Mumbai\nTravel Season: December\nParty: 2 guests\n" +
                "Occasion: Honeymoon\nBudget Level: Premium\nExperience Mood: The Romance\nSpecial Preferences: Water villa\n\n" +
                "Please share tailored itinerary options and next steps.\n\nSent from the Travel Buddy app",
            m,
        )
        val plain = Xplore.journeyMessage(journey.copy(departureCity = "  "))
        assertFalse(plain.contains("Departure City") || plain.contains("Occasion") || plain.contains("Budget"))
        assertEquals(4, Xplore.budgetLevels.size)
        assertEquals(7, Xplore.occasions.size)
    }

    @Test fun destinationsParseJoinToggle() {
        assertEquals(listOf("Bali", "Japan"), Xplore.parseDestinations(" Bali ,, Japan, BALI"))
        assertEquals(emptyList<String>(), Xplore.parseDestinations(null))
        assertEquals("Bali, Japan", Xplore.joinDestinations(listOf("Bali", "Japan", "bali")))
        assertEquals("Bali, Goa", Xplore.toggleDestination("Bali", "Goa"))
        assertEquals("Goa", Xplore.toggleDestination("Bali, Goa", "bali"))
        assertEquals("", Xplore.toggleDestination("Goa", "Goa"))
        assertTrue(Xplore.journeyMessage(journey.copy(destination = "Bali, Japan")).contains("Destination: Bali, Japan\n"))
    }

    @Test fun whatsappLengthIsCapped() {
        val long = "Water villa with a private pool and a very quiet beach. ".repeat(200)
        val m = Xplore.journeyMessage(journey.copy(wishes = long), memberName = "Asha", maxEncoded = Xplore.WA_MAX_ENCODED)
        assertTrue(Xplore.urlEncode(m).length <= Xplore.WA_MAX_ENCODED)
        assertTrue(m.contains("Special Preferences: Water villa"))
        assertTrue(m.contains("...\n\nPlease share tailored"))
        assertTrue(m.endsWith("Sent from the Travel Buddy app (member: Asha)"))
        // many non-ASCII letters take 9 encoded characters each
        val hindi = Xplore.journeyMessage(journey.copy(wishes = "यात्रा ".repeat(300)), maxEncoded = Xplore.WA_MAX_ENCODED)
        assertTrue(Xplore.urlEncode(hindi).length <= Xplore.WA_MAX_ENCODED)
        // short messages are not touched, and no cap means no cut
        assertEquals(Xplore.journeyMessage(journey), Xplore.journeyMessage(journey, maxEncoded = Xplore.WA_MAX_ENCODED))
        assertTrue(Xplore.journeyMessage(journey.copy(wishes = long)).contains(long.trim()))
    }

    @Test fun tripContextLines() {
        assertEquals(listOf("Country: Italy", "Place: Amalfi", "Hotel: Hotel Caruso", "Next plan: Boat tour (Tomorrow 10:00)"), Xplore.tripContextLines(fullTrip))
        assertEquals(listOf("Country: Italy", "Next plan: Boat tour"), Xplore.tripContextLines(TripContext("Italy", " ", null, "Boat tour", null)))
        assertEquals(emptyList<String>(), Xplore.tripContextLines(TripContext(null, "", "  ", null, "Tomorrow")))
        assertEquals(emptyList<String>(), Xplore.tripContextLines(null))
    }

    @Test fun quickRequestsExact() {
        assertEquals(6, Xplore.QuickRequest.values().size)
        assertEquals(
            "Hello Vaibhav,\n\nI need a car and driver. Please arrange it for me.\n\nCountry: Italy\nPlace: Amalfi\nHotel: Hotel Caruso\n" +
                "Next plan: Boat tour (Tomorrow 10:00)\n\nSent from the Travel Buddy app (member: Asha)",
            Xplore.quickRequestMessage(Xplore.QuickRequest.CAR, fullTrip, "Asha"),
        )
        assertEquals(
            "Hello Krishna,\n\nI would like to plan a surprise. Please help me design something special.\n\nSent from the Travel Buddy app",
            Xplore.quickRequestMessage(Xplore.QuickRequest.SURPRISE),
        )
        assertEquals(XploreContact.KRISHNA_WA, Xplore.quickRequestWa(Xplore.QuickRequest.SURPRISE))
        Xplore.QuickRequest.values().filter { it != Xplore.QuickRequest.SURPRISE }.forEach {
            assertEquals(XploreContact.VAIBHAV_WA, Xplore.quickRequestWa(it))
            assertTrue(Xplore.quickRequestMessage(it, fullTrip).startsWith("Hello Vaibhav,"))
        }
        Xplore.QuickRequest.values().forEach {
            val url = Xplore.whatsappUrl(Xplore.quickRequestWa(it), Xplore.quickRequestMessage(it, fullTrip, "Asha"))
            assertTrue(url.length < 1800)
        }
    }

    @Test fun driverCardHelpers() {
        assertEquals("Welcome Asha Rao", Xplore.driverCardTitle(" Asha Rao "))
        assertEquals("Welcome", Xplore.driverCardTitle(null))
        assertEquals("Welcome", Xplore.driverCardTitle("  "))
        assertEquals(64, Xplore.driverCardNameSizeSp("Asha"))
        assertTrue(Xplore.driverCardNameSizeSp("Mr and Mrs Alexander Rao-Menon") < Xplore.driverCardNameSizeSp("Asha Rao Menon"))
        assertEquals(28, Xplore.driverCardNameSizeSp("x".repeat(80)))
        assertEquals("Your driver: Paolo", Xplore.driverLine(" Paolo "))
        assertEquals(null, Xplore.driverLine(" "))
        assertEquals("tel:+393331234567", Xplore.telUri("+39 333 123-4567"))
        assertEquals("tel:9930207836", Xplore.telUri("99302 07836"))
        assertEquals(null, Xplore.telUri("abc"))
        assertEquals("tel:+919930207836", Xplore.telUri(XploreContact.VAIBHAV_PHONE))
    }

    @Test fun consultationMessageExact() {
        val m = Xplore.consultationMessage(Xplore.ConsultationRequest("Asha Rao", "9820011223", "Bali", "Flexible"))
        assertEquals(
            "Hello XPLORE, I would like to book a complimentary travel consultation.\n\nName: Asha Rao\nPhone: 9820011223\n" +
                "Desired Destination: Bali\nTravel Dates or Season: Flexible\n\nPlease suggest a time between Mon-Sat, 10 AM - 6 PM IST.\n\nSent from the Travel Buddy app",
            m,
        )
    }

    @Test fun urlEncoding() {
        assertEquals("a%20b%26c%0Ad", Xplore.urlEncode("a b&c\nd"))
        assertEquals("%C3%A9", Xplore.urlEncode("é"))
        assertEquals("Az09-_.~", Xplore.urlEncode("Az09-_.~"))
        assertEquals("100%25%20%3D%20%3F%23", Xplore.urlEncode("100% = ?#"))
        assertEquals("https://wa.me/919152111077?text=Hello%20X%0AHi", Xplore.whatsappUrl("+91 91521-11077", "Hello X\nHi"))
        assertEquals("mailto:a@b.com?subject=Hi%20there&body=x%26y", Xplore.mailtoUrl("a@b.com", "Hi there", "x&y"))
    }

    @Test fun waDigits() {
        assertEquals("919152111077", Xplore.waDigits("+91 91521-11077"))
        assertEquals("919930207836", Xplore.waDigits(XploreContact.VAIBHAV_PHONE))
        assertEquals("", Xplore.waDigits("abc"))
    }

    @Test fun validation() {
        assertTrue(Xplore.isValidName("Al")); assertFalse(Xplore.isValidName("A")); assertFalse(Xplore.isValidName("1 2 -")); assertFalse(Xplore.isValidName(""))
        assertTrue(Xplore.isValidPhone("1234567")); assertFalse(Xplore.isValidPhone("123456")); assertTrue(Xplore.isValidPhone("+91 98200-11223"))
        assertTrue(Xplore.isValidPhone("123456789012345")); assertFalse(Xplore.isValidPhone("1234567890123456"))
        assertFalse(Xplore.isValidPhone("98200abc11223")); assertFalse(Xplore.isValidPhone(""))
        assertTrue(Xplore.isValidPartySize(1)); assertTrue(Xplore.isValidPartySize(50)); assertFalse(Xplore.isValidPartySize(0)); assertFalse(Xplore.isValidPartySize(51))
        assertTrue(Xplore.isValidDestination("Goa")); assertFalse(Xplore.isValidDestination("   "))
        assertEquals(null, Xplore.nameProblem("Asha")); assertTrue(Xplore.phoneProblem("1")!!.contains("7 to 15"))
    }

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, zone: String) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, ZoneId.of(zone))

    @Test fun consultationHoursBoundaries() {
        // 2026-11-23 is a Monday, 2026-11-28 a Saturday, 2026-11-29 a Sunday.
        assertFalse(Xplore.isConsultationOpenNow(at(2026, 11, 23, 9, 59, "Asia/Kolkata")))
        assertTrue(Xplore.isConsultationOpenNow(at(2026, 11, 23, 10, 0, "Asia/Kolkata")))
        assertTrue(Xplore.isConsultationOpenNow(at(2026, 11, 28, 17, 59, "Asia/Kolkata")))
        assertFalse(Xplore.isConsultationOpenNow(at(2026, 11, 28, 18, 0, "Asia/Kolkata")))
        assertFalse(Xplore.isConsultationOpenNow(at(2026, 11, 29, 12, 0, "Asia/Kolkata")))
    }

    @Test fun consultationHoursIgnoreDeviceZone() {
        // 10:00 IST Monday = 04:30 UTC Monday = 20:30 Sunday in Los Angeles the day before? No: 04:30 UTC is 20:30 Sunday (PST).
        assertTrue(Xplore.isConsultationOpenNow(at(2026, 11, 22, 20, 30, "America/Los_Angeles")))
        assertTrue(Xplore.isConsultationOpenNow(at(2026, 11, 23, 4, 30, "UTC")))
        assertFalse(Xplore.isConsultationOpenNow(at(2026, 11, 23, 4, 29, "UTC")))
        // Sunday noon in Tokyo is Sunday 08:30 IST: closed. Saturday 22:00 in Sydney is 16:30 IST Saturday: open.
        assertFalse(Xplore.isConsultationOpenNow(at(2026, 11, 29, 12, 0, "Asia/Tokyo")))
        assertTrue(Xplore.isConsultationOpenNow(at(2026, 11, 28, 22, 0, "Australia/Sydney")))
        // Saturday 17:00 in New York is Saturday 03:30 IST next day (Sunday): closed.
        assertFalse(Xplore.isConsultationOpenNow(at(2026, 11, 28, 17, 0, "America/New_York")))
    }

    @Test fun servicesSanity() {
        assertEquals(7, Xplore.services.size)
        Xplore.services.forEach { s ->
            assertEquals(s.title, 3, s.steps.size)
            assertTrue(s.tagline.isNotBlank() && s.shortTitle.isNotBlank())
            s.steps.forEach { assertTrue(it.title.isNotBlank() && it.detail.isNotBlank()) }
        }
        assertEquals(7, Xplore.services.map { it.title }.toSet().size)
        assertEquals(2, Xplore.founders.size)
        assertEquals(7, Xplore.moods.size)
    }

    @Test fun timingOptionsFromToday() {
        val t = Xplore.timingOptions(LocalDate.of(2026, 11, 28))
        assertEquals(listOf("Immediate / Flexible", "November", "December", "January 2027", "February 2027", "March 2027", "April 2027"), t)
    }

    /** Writes golden vectors the iPhone app checks later. */
    @Test fun writeVectors() {
        val msgs = JSONArray()
        msgs.put(JSONObject().put("kind", "journey").put("expected", Xplore.journeyMessage(journey, memberName = "Asha")))
        msgs.put(JSONObject().put("kind", "journeyNoMember").put("expected", Xplore.journeyMessage(journey)))
        msgs.put(JSONObject().put("kind", "consultation").put("expected",
            Xplore.consultationMessage(Xplore.ConsultationRequest("Asha Rao", "9820011223", "Bali", "Flexible"))))
        msgs.put(JSONObject().put("kind", "journeyExtras").put("expected",
            Xplore.journeyMessage(journey.copy(budget = "Premium", occasion = "Honeymoon", departureCity = "Mumbai"), memberName = "Asha")))
        val trip = TripContext("Italy", "Amalfi", "Hotel Caruso", "Boat tour", "Tomorrow 10:00")
        msgs.put(JSONObject().put("kind", "quickCar").put("expected", Xplore.quickRequestMessage(Xplore.QuickRequest.CAR, trip, "Asha")))
        msgs.put(JSONObject().put("kind", "quickSurpriseNoTrip").put("expected", Xplore.quickRequestMessage(Xplore.QuickRequest.SURPRISE)))
        msgs.put(JSONObject().put("kind", "generic").put("expected", Xplore.genericMessage(null)))
        val urls = JSONArray()
        listOf("Hello X\nHi & bye", "100% = ?#", "café 100").forEach {
            urls.put(JSONObject().put("number", "+91 91521-11077").put("text", it).put("url", Xplore.whatsappUrl("+91 91521-11077", it)))
        }
        val hours = JSONArray()
        listOf(
            Triple("2026-11-23T09:59:00+05:30", "", false), Triple("2026-11-23T10:00:00+05:30", "", true),
            Triple("2026-11-28T17:59:00+05:30", "", true), Triple("2026-11-28T18:00:00+05:30", "", false),
            Triple("2026-11-29T12:00:00+05:30", "", false), Triple("2026-11-23T04:30:00Z", "", true),
        ).forEach { (iso, _, open) -> hours.put(JSONObject().put("time", iso).put("open", open)) }
        val root = JSONObject().put("messages", msgs).put("urls", urls).put("hours", hours)
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "docs").isDirectory) dir = dir.parentFile
        if (dir != null) File(dir, "docs/ios").apply { mkdirs() }.let { File(it, "xplore-vectors.json").writeText(root.toString(2)) }
        assertTrue(dir != null)
    }
}
