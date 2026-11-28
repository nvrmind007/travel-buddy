package com.travelmate.app

import com.travelmate.app.logic.Sanctuaries
import com.travelmate.app.logic.Sanctuary
import com.travelmate.app.logic.TripPlanner
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Tests for the Sanctuaries logic, read from the real bundled JSON. Golden examples are saved in docs/ios/sanctuaries-vectors.json. */
class SanctuariesTest {
    private val assets = File("src/main/assets/xplore")
    private val text = File(assets, "destinations.json").readText()
    private val all: List<Sanctuary> = Sanctuaries.parse(text)
    private val file = File("../docs/ios/sanctuaries-vectors.json")

    @Test fun loadsEveryDestination() {
        assertEquals(63, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        all.forEach {
            assertTrue(it.id, it.name.isNotBlank() && it.country.isNotBlank())
            assertTrue(it.id, it.months.isNotEmpty())
            assertTrue(it.id, it.months.all { m -> m in 1..12 } && it.months == it.months.sorted())
            assertTrue(it.id, Regex("[A-Z]{2}").matches(it.countryCode))
            assertTrue(it.id, it.tagline.isNotBlank() && it.description.isNotBlank())
            assertNotEquals("Continent for ${it.countryCode}", "Other", Sanctuaries.continent(it.countryCode))
        }
        assertEquals(5, all.count { it.isIndia })
        assertTrue(all.filter { it.isIndia }.all { it.countryCode == "IN" })
    }

    private fun assertNotEquals(msg: String, a: Any, b: Any) = assertTrue(msg, a != b)

    @Test fun everyPhotoIsBundledAndSmall() {
        var total = 0L
        all.forEach { s ->
            val f = File(assets, "img/${s.id}.jpg")
            assertTrue("photo for ${s.id}", f.exists() && f.length() > 5_000)
            total += f.length()
        }
        assertTrue("photos total $total bytes", total < 9_000_000)
        assertEquals("xplore/img/paris.jpg", Sanctuaries.imageAsset(all.first { it.id == "paris" }))
    }

    @Test fun orderIsStable() {
        assertTrue(all.take(5).all { it.isIndia })
        val intl = all.filter { !it.isIndia }.map { Sanctuaries.fold(it.name) }
        assertEquals(intl.sorted(), intl)
        assertEquals(all.map { it.id }, Sanctuaries.parse(text).map { it.id })
        assertEquals(all.map { it.id }, Sanctuaries.ordered(all.reversed()).map { it.id })
    }

    @Test fun monthNames() {
        assertEquals("January", Sanctuaries.monthName(1)); assertEquals("December", Sanctuaries.monthName(12))
        assertEquals("", Sanctuaries.monthName(0)); assertEquals("", Sanctuaries.monthName(13))
        assertEquals(12, Sanctuaries.monthNumber("December")); assertEquals(1, Sanctuaries.monthNumber(" january "))
        assertEquals(9, Sanctuaries.monthNumber("sep")); assertNull(Sanctuaries.monthNumber("Smarch")); assertNull(Sanctuaries.monthNumber(""))
        val paris = all.first { it.id == "paris" }
        assertEquals(listOf(4, 5, 6, 9, 10, 11), paris.months)
        (1..12).forEach { assertTrue(Sanctuaries.monthNote(it).isNotBlank()) }
        assertEquals("", Sanctuaries.monthNote(0))
    }

    @Test fun bestLabels() {
        fun s(vararg m: Int) = all[0].copy(months = m.toList())
        assertEquals("Dec to Apr", Sanctuaries.bestLabel(s(1, 2, 3, 4, 12)))
        assertEquals("Apr, Jun to Aug", Sanctuaries.bestLabel(s(4, 6, 7, 8)))
        assertEquals("Apr to Jun, Sep to Nov", Sanctuaries.bestLabel(all.first { it.id == "paris" }))
        assertEquals("May", Sanctuaries.bestLabel(s(5)))
        assertEquals("All year", Sanctuaries.bestLabel(s(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)))
        assertEquals("", Sanctuaries.bestLabel(s()))
    }

    @Test fun searchIgnoresAccentsAndCase() {
        assertEquals(all, Sanctuaries.search(all, "  "))
        val paris = Sanctuaries.search(all, "PARIS"); assertTrue(paris.any { it.id == "paris" })
        assertTrue(Sanctuaries.search(all, "ile de france").any { it.id == "paris" })      // region has an accent
        assertTrue(Sanctuaries.search(all, "Île").any { it.id == "paris" })
        assertTrue(Sanctuaries.search(all, "switzerland").any { it.id == "swiss-alps" })   // country
        assertTrue(Sanctuaries.search(all, "positano").any { it.id == "amalfi-coast" })    // city
        assertTrue(Sanctuaries.search(all, "yacht seine").any { it.id == "paris" })    // tagline words, any order
        assertTrue(Sanctuaries.search(all, "zzzqqq").isEmpty())
        assertTrue(Sanctuaries.search(all, "paris zzzqqq").isEmpty())
    }

    @Test fun filtersAndSeasons() {
        assertEquals(all.size, Sanctuaries.filter(all, Sanctuaries.Filter.ALL, 1).size)
        val india = Sanctuaries.filter(all, Sanctuaries.Filter.INDIA, 1)
        val intl = Sanctuaries.filter(all, Sanctuaries.Filter.INTERNATIONAL, 1)
        assertEquals(5, india.size); assertEquals(all.size, india.size + intl.size)
        for (m in 1..12) {
            val b = Sanctuaries.bestIn(all, m)
            assertEquals(b, Sanctuaries.filter(all, Sanctuaries.Filter.THIS_MONTH, m))
            assertTrue(b.all { m in it.months })
        }
        assertTrue((1..12).all { Sanctuaries.bestIn(all, it).isNotEmpty() })
        assertTrue(Sanctuaries.bestIn(all, 0).isEmpty())
        assertTrue(Sanctuaries.bestIn(all, 4).any { it.id == "paris" }); assertFalse(Sanctuaries.bestIn(all, 1).any { it.id == "paris" })
    }

    @Test fun continents() {
        assertEquals("Europe", Sanctuaries.continent("fr")); assertEquals("Asia", Sanctuaries.continent("IN"))
        assertEquals("Oceania", Sanctuaries.continent("NZ")); assertEquals("Middle East", Sanctuaries.continent("AE"))
        assertEquals("Africa", Sanctuaries.continent("ZA")); assertEquals("Americas", Sanctuaries.continent("BR"))
        assertEquals("Other", Sanctuaries.continent("ZZ"))
        assertEquals(all.size, Sanctuaries.CONTINENTS.sumOf { Sanctuaries.inContinent(all, it).size })
    }

    @Test fun plannerIsoOnlyWhenAPlanExists() {
        assertEquals("fr", Sanctuaries.plannerIso(all.first { it.id == "paris" }))
        assertEquals("ch", Sanctuaries.plannerIso(all.first { it.id == "swiss-alps" }))
        assertEquals("at", Sanctuaries.plannerIso(all.first { it.id == "hallstatt" }))
        assertEquals("in", Sanctuaries.plannerIso(all.first { it.isIndia }))
        assertNull(Sanctuaries.plannerIso(all.first { it.countryCode == "BT" }))
        all.forEach { s -> Sanctuaries.plannerIso(s)?.let { assertNotNull(TripPlanner.forCountry(it, 3)) } }
        listOf("ch", "lk", "mv", "au", "nz", "at", "cz", "gr").forEach { assertTrue(it, TripPlanner.has(it)) }
        assertTrue("many places have a plan", all.count { Sanctuaries.plannerIso(it) != null } >= 35)
    }

    @Test fun loaderSurvivesGarbage() {
        assertTrue(Sanctuaries.parse("not json").isEmpty()); assertTrue(Sanctuaries.parse("").isEmpty()); assertTrue(Sanctuaries.parse("{}").isEmpty())
        val l = Sanctuaries.parse("""[{"id":"a"},{"id":"b","name":"B","country":"Fr","countryCode":"fr","months":["March","bogus","December"]},5]""")
        assertEquals(1, l.size); assertEquals(listOf(3, 12), l[0].months); assertEquals("FR", l[0].countryCode)
    }

    @Test fun shareTextIsPlain() {
        val t = Sanctuaries.shareText(all.first { it.id == "paris" })
        assertTrue(t.startsWith("Paris, France") && t.contains("Best time to go: Apr to Jun, Sep to Nov") && t.contains("xplorejbl.com"))
    }

    // ---------------------------------------------------------------- golden examples for the iPhone app
    private fun ids(l: List<Sanctuary>) = JSONArray().also { a -> l.forEach { a.put(it.id) } }

    private fun generate(): JSONObject {
        val o = JSONObject().put("about", "Golden examples for Sanctuaries. Generated by SanctuariesTest from assets/xplore/destinations.json; do not edit by hand.")
        o.put("order", ids(all))
        o.put("search", JSONArray().also { a -> listOf("paris", "ile de france", "SWITZERLAND", "positano", "yacht seine", "beach", "alps", "zzzqqq", "  ").forEach { q ->
            a.put(JSONObject().put("query", q).put("ids", ids(Sanctuaries.search(all, q)))) } })
        o.put("bestIn", JSONArray().also { a -> (0..13).forEach { m -> a.put(JSONObject().put("month", m).put("name", Sanctuaries.monthName(m)).put("ids", ids(Sanctuaries.bestIn(all, m)))) } })
        o.put("months", JSONArray().also { a -> listOf("December", "january", "Sep", "Smarch", "").forEach { n ->
            a.put(JSONObject().put("text", n).put("month", Sanctuaries.monthNumber(n) ?: JSONObject.NULL)) } })
        o.put("labels", JSONArray().also { a -> all.forEach { s -> a.put(JSONObject().put("id", s.id).put("months", JSONArray(s.months)).put("label", Sanctuaries.bestLabel(s))
            .put("continent", Sanctuaries.continent(s.countryCode)).put("plannerIso", Sanctuaries.plannerIso(s) ?: JSONObject.NULL)) } })
        o.put("india", ids(all.filter { it.isIndia }))
        return o
    }

    @Test fun goldenExamplesStayTrue() {
        if (!file.exists()) { file.parentFile.mkdirs(); file.writeText(generate().toString(2)) }
        val saved = JSONObject(file.readText()); val fresh = generate()
        for (k in fresh.keys()) assertTrue("$k changed", fresh.get(k).let { f -> val s = saved.get(k); if (f is JSONObject) f.similar(s) else if (f is JSONArray) f.similar(s) else f == s })
    }
}
