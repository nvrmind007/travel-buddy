package com.travelmate.app

import com.travelmate.app.data.Event
import com.travelmate.app.data.EventDao
import com.travelmate.app.data.ItineraryImporter
import com.travelmate.app.data.ItineraryStore
import com.travelmate.app.data.Pin
import com.travelmate.app.data.PinDao
import com.travelmate.app.logic.Itinerary
import com.travelmate.app.logic.TripCheck
import com.travelmate.app.logic.TripStatus
import com.travelmate.app.logic.XpKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate
import java.util.Base64

class ItineraryTest {
    private val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
    private val today = LocalDate.of(2027, 2, 1)

    private fun sign(payload: ByteArray, key: java.security.PrivateKey = kp.private): String {
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(key); update(payload); sign() }
        return Itinerary.pack(payload, sig)
    }
    private fun sign(json: String) = sign(json.toByteArray(Charsets.UTF_8))
    private fun verify(text: String, t: LocalDate = today) = Itinerary.verify(text, t, pubB64)

    private fun json(
        id: String = "T1", days: String = """[{"date":"2027-02-12","title":"One","items":[{"time":"10:00","kind":"FLIGHT","title":"Fly","place":"Airport","lat":47.4,"lon":8.5,"confirmation":"ABC123"}]}]""",
        extra: String = "", start: String = "2027-02-12", end: String = "2027-02-14",
    ) = """{"v":1,"id":"$id","title":"Test trip","startDay":"$start","endDay":"$end","days":$days$extra}"""

    private fun trip(j: String = json()) = (verify(sign(j)) as TripCheck.Verified).trip

    // ---- format ----

    @Test fun roundTrip() {
        val r = verify(sign(json()))
        assertTrue(r is TripCheck.Verified)
        val t = (r as TripCheck.Verified).trip
        assertEquals("T1", t.id); assertEquals("Asia/Kolkata", t.tz)
        assertEquals(1, t.days.size)
        val it = t.days[0].items[0]
        assertEquals(XpKind.FLIGHT, it.kind); assertEquals("ABC123", it.confirmation); assertEquals(47.4, it.lat!!, 0.0)
        assertTrue(t.packageText.startsWith("XPT1-"))
    }

    @Test fun whitespaceInPackageIsIgnored() {
        val s = sign(json())
        val wrapped = s.chunked(60).joinToString("\r\n  ")
        assertTrue(verify(wrapped) is TripCheck.Verified)
    }

    @Test fun tamperedPayloadFails() {
        val s = sign(json())
        val body = s.removePrefix("XPT1-").split('.')
        val p = Base64.getUrlDecoder().decode(body[0]).also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        val bad = "XPT1-" + Base64.getUrlEncoder().withoutPadding().encodeToString(p) + "." + body[1]
        val r = verify(bad)
        assertTrue(r is TripCheck.BadSignature || r is TripCheck.Malformed)
        assertFalse(r is TripCheck.Verified)
        // A plain edit of the text that keeps the encoding valid must be a bad signature.
        val edited = json(id = "T2").toByteArray()
        val orig = sign(json())
        val sig = orig.substringAfter('.')
        assertEquals(TripCheck.BadSignature, verify("XPT1-" + Base64.getUrlEncoder().withoutPadding().encodeToString(edited) + "." + sig))
    }

    @Test fun tamperedSignatureFails() {
        val s = sign(json())
        val dot = s.lastIndexOf('.'); val i = dot + 6; val c = s[i]            // a letter in the middle of the signature (the very last letter can be unused padding bits)
        val bad = s.substring(0, i) + (if (c == 'A') 'B' else 'A') + s.substring(i + 1)
        assertFalse(verify(bad) is TripCheck.Verified)
    }

    @Test fun wrongKeyFails() {
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertEquals(TripCheck.BadSignature, verify(sign(json().toByteArray(), other.private)))
    }

    @Test fun malformedInputsNeverThrow() {
        listOf("", "   ", "hello", "XPT1-", "XPT1-.", "XPT1-abc", "XPT1-abc.def", "XPT1-!!!.???", "XB1-abc.def", "XPT1-a.b.c", "\u0000\u0001", "XPT1-" + "A".repeat(10)).forEach {
            val r = verify(it)
            assertTrue("input '$it' gave $r", r is TripCheck.Malformed || r is TripCheck.BadSignature)
            assertTrue(r.message.isNotEmpty())
        }
    }

    @Test fun signedButNotATripIsMalformed() {
        listOf("not json", "[]", "{}", """{"v":2,"id":"x"}""", """{"v":1}""", json(days = "[]", start = "bad"), json(start = "2027-02-14", end = "2027-02-12"),
            json(extra = ""","tz":"Mars/Base""""), json(id = ""), json(days = """[{"date":"nope","items":[]}]""")).forEach {
            val r = verify(sign(it))
            assertTrue("'$it' gave $r", r is TripCheck.Malformed)
        }
    }

    @Test fun tooManyDaysAndTooBig() {
        val many = (1..61).joinToString(",", "[", "]") { """{"date":"2027-02-12","items":[]}""" }
        assertTrue(verify(sign(json(days = many))) is TripCheck.Malformed)
        val ok = (1..60).joinToString(",", "[", "]") { """{"date":"2027-02-12","items":[]}""" }
        assertTrue(verify(sign(json(days = ok))) is TripCheck.Verified)
        val big = json(extra = ""","notes":"${"x".repeat(210 * 1024)}"""")
        assertTrue(verify(sign(big)) is TripCheck.Malformed)
        assertTrue(verify("XPT1-" + "A".repeat(Itinerary.MAX_PACKAGE_CHARS + 10)) is TripCheck.Malformed)
    }

    @Test fun oldTripRefused() {
        val s = sign(json())
        assertTrue(verify(s, LocalDate.of(2027, 3, 16)) is TripCheck.Verified)
        assertEquals(TripCheck.TooOld, verify(s, LocalDate.of(2027, 3, 17)))
        assertTrue(TripCheck.TooOld.message.isNotEmpty())
    }

    @Test fun optionalFieldsAndOddValues() {
        val t = trip(json(days = """[{"date":"2027-02-12","items":[
            {"title":"No time at all"},
            {"time":"25:99","kind":"banana","title":"Odd","lat":"46.5","lon":"7.25","contactIndex":9},
            {"time":"07:05","kind":"dining","title":"Café crème ☕ 東京","lat":"abc","lon":500,"contactIndex":0},
            {"time":"09:00"},
            "junk"
        ]}]""", extra = ""","contacts":[{"role":"Driver","name":"Marco","phone":"+41 79"}],"travellers":["A",3,"  "],"hotel":{"name":"H"}"""))
        val items = t.days[0].items
        assertEquals(3, items.size)                                       // item without a title is dropped
        assertNull(items[0].time); assertEquals(XpKind.NOTE, items[0].kind)
        assertEquals(XpKind.NOTE, items.first { it.title == "Odd" }.kind)
        val odd = items.first { it.title == "Odd" }
        assertNull(odd.time); assertEquals(46.5, odd.lat!!, 0.0); assertEquals(7.25, odd.lon!!, 0.0); assertNull(odd.contactIndex)
        val cafe = items.first { it.title.startsWith("Caf") }
        assertEquals("Café crème ☕ 東京", cafe.title); assertNull(cafe.lat); assertNull(cafe.lon); assertEquals(0, cafe.contactIndex)
        assertEquals(listOf("A"), t.travellers)
        assertEquals("Marco", t.driver()!!.name)
        assertNull(t.hotel!!.lat)
        assertEquals("Marco", t.contactFor(cafe)!!.name)
    }

    @Test fun unicodeSurvivesSigning() {
        val t = trip(json(extra = ",\"client\":\"Zoë Müller 田中\",\"notes\":\"line1\\nline2 \\\"quoted\\\"\""))
        assertEquals("Zoë Müller 田中", t.client)
        assertEquals("line1\nline2 \"quoted\"", t.notes)
    }

    @Test fun dayCounts() {
        val t = trip()
        assertEquals("12 days to go", Itinerary.status(t, LocalDate.of(2027, 1, 31)).text)
        assertEquals("Starts tomorrow", Itinerary.status(t, LocalDate.of(2027, 2, 11)).text)
        assertEquals("Day 1 of 3", Itinerary.status(t, LocalDate.of(2027, 2, 12)).text)
        assertEquals("Day 3 of 3", Itinerary.status(t, LocalDate.of(2027, 2, 14)).text)
        assertEquals("Trip completed", Itinerary.status(t, LocalDate.of(2027, 2, 15)).text)
        assertTrue(Itinerary.status(t, LocalDate.of(2027, 2, 15)) is TripStatus.Done)
        assertEquals(0, Itinerary.focusDay(t, LocalDate.of(2027, 2, 12)))
        assertEquals(0, Itinerary.focusDay(t, LocalDate.of(2027, 2, 1)))
        assertNull(Itinerary.focusDay(t, LocalDate.of(2027, 3, 1)))
    }

    @Test fun planEventsUseTripZoneAndDefaultTime() {
        val t = trip(json(extra = ""","tz":"Europe/Zurich"""", days = """[{"date":"2027-02-12","items":[{"time":"10:00","title":"A","place":"P","confirmation":"C1"},{"title":"B"}]}]"""))
        val ev = Itinerary.planEvents(t)
        assertEquals(2, ev.size)
        val a = ev.first { it.title == "A" }; val b = ev.first { it.title == "B" }
        assertEquals(java.time.ZonedDateTime.of(2027, 2, 12, 10, 0, 0, 0, java.time.ZoneId.of("Europe/Zurich")).toInstant().toEpochMilli(), a.timeMillis)
        assertEquals(java.time.ZonedDateTime.of(2027, 2, 12, 9, 0, 0, 0, java.time.ZoneId.of("Europe/Zurich")).toInstant().toEpochMilli(), b.timeMillis)
        assertTrue(a.notes.contains("Confirmation: C1"))
    }

    @Test fun codeInsideAMessage() {
        val s = sign(json())
        val msg = "Hello Asha, here is your trip:\n${s.chunked(70).joinToString("\n")}\nEnjoy the mountains! Krishna"
        assertTrue(Itinerary.verifyFromText(msg, today, pubB64) is TripCheck.Verified)
        assertTrue(Itinerary.verifyFromText("no code here", today, pubB64) is TripCheck.Malformed)
        assertTrue(Itinerary.verifyFromText("", today, pubB64) is TripCheck.Malformed)
    }

    // ---- store and importer ----

    private class FakeEvents : EventDao {
        val list = MutableStateFlow<List<Event>>(emptyList())
        var next = 1L
        override fun all(): Flow<List<Event>> = list
        override suspend fun insert(e: Event): Long { val id = next++; list.value = list.value + e.copy(id = id); return id }
        override suspend fun update(e: Event) { list.value = list.value.map { if (it.id == e.id) e else it } }
        override suspend fun delete(e: Event) { list.value = list.value.filter { it.id != e.id } }
        override suspend fun byId(id: Long) = list.value.firstOrNull { it.id == id }
        override suspend fun deleteOlderThan(before: Long) { list.value = list.value.filter { it.timeMillis >= before } }
        override suspend fun deleteAll() { list.value = emptyList() }
    }
    private class FakePins : PinDao {
        val list = MutableStateFlow<List<Pin>>(emptyList())
        var next = 1L
        override fun all(): Flow<List<Pin>> = list
        override suspend fun insert(p: Pin) { list.value = list.value + p.copy(id = next++) }
        override suspend fun delete(p: Pin) { list.value = list.value.filter { it.id != p.id } }
        override suspend fun setKind(id: Long, kind: String) { list.value = list.value.map { if (it.id == id) it.copy(kind = kind) else it } }
        override suspend fun clearHome() { list.value = list.value.map { it.copy(home = false) } }
        override suspend fun markHome(id: Long) { list.value = list.value.map { if (it.id == id) it.copy(home = true) else it } }
        override suspend fun deleteAll() { list.value = emptyList() }
    }

    private class Rig(val store: ItineraryStore, val ev: FakeEvents = FakeEvents(), val pins: FakePins = FakePins()) {
        val reminders = HashMap<Long, Long>()
        val importer = ItineraryImporter(ev, pins, store, { id, ms -> reminders[id] = ms }, { id -> reminders.remove(id) }, { 42L })
    }
    private fun rig(): Rig {
        val dir = Files.createTempDirectory("itin").toFile().also { it.deleteOnExit() }
        return Rig(ItineraryStore(File(dir, "trips"), pubB64))
    }

    private val twoItems = """[{"date":"2027-02-12","items":[{"time":"10:00","title":"A"},{"time":"12:00","title":"B"}]},{"date":"2027-02-13","items":[{"time":"08:00","title":"C"}]}]"""
    private val withHotel = ""","hotel":{"name":"Chalet","lat":46.0,"lon":7.7,"phone":"+41 1"},"contacts":[{"role":"Driver","name":"M","phone":"1"},{"role":"Guide","name":"G","phone":"2"}]"""

    @Test fun importCreatesEventsPinAndStores() = runBlocking {
        val r = rig()
        val t = trip(json(days = twoItems, extra = withHotel))
        val c = r.importer.import(t)
        assertEquals(3, c.events); assertTrue(c.hotelSaved); assertEquals(2, c.contacts); assertFalse(c.replaced)
        assertEquals(3, r.ev.list.value.size); assertEquals(3, r.reminders.size)
        assertEquals(listOf("A", "B", "C"), r.ev.list.value.map { it.title })
        val pin = r.pins.list.value.single()
        assertEquals("hotel", pin.kind); assertTrue(pin.home); assertEquals("Chalet", pin.name)
        val e = r.store.get("T1")!!
        assertEquals(3, e.eventIds.size); assertEquals(pin.id, e.pinId); assertEquals(42L, e.importedAt)
        assertEquals(1, r.store.list().size)
        assertTrue(c.sentence().startsWith("Trip added."))
    }

    @Test fun reimportReplacesNotDuplicates() = runBlocking {
        val r = rig()
        r.importer.import(trip(json(days = twoItems, extra = withHotel)))
        r.ev.insert(Event(title = "My own", timeMillis = 1))             // the client's own item must stay
        val c = r.importer.import(trip(json(days = """[{"date":"2027-02-12","items":[{"time":"10:00","title":"A2"}]}]""", extra = withHotel)))
        assertTrue(c.replaced)
        assertEquals(setOf("My own", "A2"), r.ev.list.value.map { it.title }.toSet())
        assertEquals(2, r.ev.list.value.size)
        assertEquals(1, r.pins.list.value.size)
        assertEquals(1, r.store.list().size)
        assertEquals(1, r.reminders.size)
    }

    @Test fun deleteRemovesExactlyItsOwn() = runBlocking {
        val r = rig()
        r.pins.insert(Pin(name = "Old pin", lat = 1.0, lon = 1.0))
        r.importer.import(trip(json(days = twoItems, extra = withHotel)))
        val mine = r.ev.insert(Event(title = "My own", timeMillis = 1))
        r.importer.import(trip(json(id = "T2", days = """[{"date":"2027-02-20","items":[{"time":"10:00","title":"Other trip"}]}]""")))
        r.importer.delete("T1")
        assertEquals(setOf("My own", "Other trip"), r.ev.list.value.map { it.title }.toSet())
        assertNotNull(r.ev.byId(mine))
        assertEquals(listOf("Old pin"), r.pins.list.value.map { it.name })
        assertNull(r.store.get("T1")); assertNotNull(r.store.get("T2"))
        assertEquals(1, r.reminders.size)
        r.importer.delete("nope")                                          // unknown id is harmless
    }

    @Test fun hotelWithoutPositionSavesNoPin() = runBlocking {
        val r = rig()
        val c = r.importer.import(trip(json(extra = ""","hotel":{"name":"No coords"}""")))
        assertFalse(c.hotelSaved); assertTrue(r.pins.list.value.isEmpty())
    }

    @Test fun storeIgnoresChangedFilesAndReverifies() {
        val dir = Files.createTempDirectory("itin2").toFile()
        val store = ItineraryStore(dir, pubB64)
        store.put(com.travelmate.app.data.TripEntry(trip(), listOf(1, 2), null, 5))
        assertEquals(1, store.list().size)
        assertEquals(listOf(1L, 2L), store.get("T1")!!.eventIds)
        // The same files read with a different public key show nothing.
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertTrue(ItineraryStore(dir, Base64.getEncoder().encodeToString(other.public.encoded)).list().isEmpty())
        // A damaged file is skipped, not a crash.
        File(dir, "trip_zzzz.json").writeText("{ not json")
        assertEquals(1, store.list().size)
        assertNotNull(store.remove("T1")); assertNull(store.remove("T1")); assertTrue(store.list().isEmpty())
    }

    // ---- the real example with the production key ----

    private fun docsDir(): File {
        var d: File? = File("").absoluteFile
        while (d != null && !File(d, "docs").isDirectory) d = d.parentFile
        return File(d!!, "docs")
    }

    @Test fun realExampleVerifiesWithProductionKey() {
        val code = File(docsDir(), "itinerary-example.xptrip").readText()
        val r = Itinerary.verify(code, LocalDate.of(2027, 2, 1))
        assertTrue("got $r", r is TripCheck.Verified)
        val t = (r as TripCheck.Verified).trip
        assertEquals("Swiss Alps in Winter", t.title)
        assertEquals(3, t.days.size); assertEquals("Europe/Zurich", t.tz)
        assertEquals("Marco Keller", t.driver()!!.name)
        assertEquals(46.0207, t.hotel!!.lat!!, 0.0)
        assertTrue(t.days.flatMap { it.items }.any { it.kind == XpKind.DINING && it.confirmation == "ALP-9930" })
        // Not signed by the production key if a test key is used instead.
        assertEquals(TripCheck.BadSignature, Itinerary.verify(code, LocalDate.of(2027, 2, 1), pubB64))
        // The signed text is exactly the json file in docs.
        val payload = Base64.getUrlDecoder().decode(code.trim().removePrefix("XPT1-").substringBefore('.'))
        fun lf(s: String) = s.replace("\r\n", "\n")        // Windows may store the json file with CRLF line ends; the signed bytes are what matter
        assertEquals(lf(File(docsDir(), "itinerary-example.json").readText()), lf(String(payload, Charsets.UTF_8)))
    }

    @Test fun iosVectors() {
        val code = File(docsDir(), "itinerary-example.xptrip").readText().trim()
        val t = (Itinerary.verify(code, LocalDate.of(2027, 2, 1)) as TripCheck.Verified).trip
        val events = JSONArray()
        Itinerary.planEvents(t).forEach { events.put(JSONObject().put("title", it.title).put("timeMillis", it.timeMillis).put("notes", it.notes).put("lat", it.lat ?: JSONObject.NULL).put("lon", it.lon ?: JSONObject.NULL)) }
        val status = JSONArray()
        listOf("2027-01-31", "2027-02-11", "2027-02-12", "2027-02-14", "2027-02-15").forEach {
            status.put(JSONObject().put("today", it).put("text", Itinerary.status(t, LocalDate.parse(it)).text))
        }
        val verdicts = JSONArray()
        listOf(code, "XPT1-abc.def", "", "hello").forEach { verdicts.put(JSONObject().put("input", it).put("result", Itinerary.verify(it, LocalDate.of(2027, 2, 1)).javaClass.simpleName)) }
        val root = JSONObject().put("package", code).put("today", "2027-02-01").put("title", t.title).put("days", t.days.size)
            .put("events", events).put("status", status).put("verdicts", verdicts)
            .put("geo", Itinerary.geoUri(46.0207, 7.7491, "Chalet Edelweiss, Zermatt"))
        val f = File(File(docsDir(), "ios").apply { mkdirs() }, "itinerary-vectors.json")
        if (!f.exists()) f.writeText(root.toString(2))
        else assertEquals(JSONObject(f.readText()).toString(), JSONObject(root.toString()).toString())
    }
}
