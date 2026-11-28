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

    // ---------------------------------------------------------------- moods and browsing
    private val moods = Sanctuaries.parseMoods(File(assets, "moods.json").readText())

    @Test fun moodListMatchesTheSite() {
        assertEquals(listOf("explorer", "escape", "indulgence", "romance", "family", "culture", "wild"), moods.map { it.id })
        assertTrue(moods.all { it.label.isNotBlank() && it.description.isNotBlank() })
        assertEquals("The Cultural Journey", moods.first { it.id == "culture" }.label)
        assertEquals("The Family Edit", moods.first { it.id == "family" }.label)
    }

    @Test fun everyPlaceHasKnownMoods() {
        val known = moods.map { it.id }.toSet()
        all.forEach { assertTrue(it.id, it.moods.isNotEmpty() && it.moods.all { m -> m in known } && it.moods.size == it.moods.toSet().size) }
        known.forEach { m -> assertTrue(m, Sanctuaries.byMood(all, m).isNotEmpty()) }
        assertEquals(listOf("romance", "indulgence", "culture"), all.first { it.id == "paris" }.moods.let { listOf("romance", "indulgence", "culture").filter { m -> m in it } })
        assertTrue("wild" in all.first { it.id == "borneo" }.moods && "family" in all.first { it.id == "costa-rica" }.moods)
        // the site's featured places for each mood are all included
        assertTrue(all.first { it.id == "swiss-alps" }.moods.containsAll(listOf("explorer", "family")))
        assertTrue("family" in all.first { it.id == "algarve" }.moods)
    }

    @Test fun moodParsingSurvivesGarbage() {
        assertTrue(Sanctuaries.parseMoods("nope").isEmpty()); assertTrue(Sanctuaries.parseMoods("{}").isEmpty())
        val l = Sanctuaries.parseMoods("""[{"id":"a","label":"A"},{"id":"a","label":"Dup"},{"label":"x"},{"id":"b"},3,{"id":"c","label":"C","description":"d"}]""")
        assertEquals(listOf("a", "c"), l.map { it.id }); assertEquals("d", l[1].description)
        val p = Sanctuaries.parse("""[{"id":"a","name":"A","country":"X","moods":["romance"," ","romance","wild"]},{"id":"b","name":"B","country":"X"}]""")
        assertEquals(listOf("romance", "wild"), p.first { it.id == "a" }.moods); assertTrue(p.first { it.id == "b" }.moods.isEmpty())
    }

    @Test fun filtersCombine() {
        val f = object { val ALL = Sanctuaries.Filter.ALL; val INDIA = Sanctuaries.Filter.INDIA; val THIS_MONTH = Sanctuaries.Filter.THIS_MONTH }
        assertEquals(all, Sanctuaries.browse(all, f.ALL, 1))
        val romance = Sanctuaries.browse(all, f.ALL, 1, mood = "romance")
        assertTrue(romance.isNotEmpty() && romance.all { "romance" in it.moods } && romance.size < all.size)
        val indiaCulture = Sanctuaries.browse(all, f.INDIA, 1, mood = "culture")
        assertTrue(indiaCulture.isNotEmpty() && indiaCulture.all { it.isIndia && "culture" in it.moods })
        val dec = Sanctuaries.browse(all, f.INDIA, 12, mood = "culture")
        assertTrue(dec.all { it.isIndia && "culture" in it.moods })
        val julyIndia = Sanctuaries.browse(all, f.THIS_MONTH, 12, area = "Asia", mood = "culture")
        assertTrue(julyIndia.all { 12 in it.months && Sanctuaries.continent(it.countryCode) == "Asia" && "culture" in it.moods })
        val wish = listOf("paris", "udaipur", "borneo", "nope")
        assertEquals(listOf("udaipur"), Sanctuaries.browse(all, f.INDIA, 1, onlyIds = wish).map { it.id })
        assertEquals(setOf("paris", "udaipur"), Sanctuaries.browse(all, f.ALL, 1, mood = "culture", onlyIds = wish).map { it.id }.toSet())
        assertEquals(listOf("paris"), Sanctuaries.browse(all, f.ALL, 1, mood = "romance", query = "seine", onlyIds = wish).map { it.id })
        assertTrue(Sanctuaries.browse(all, f.ALL, 1, onlyIds = emptyList()).isEmpty())
        assertTrue(Sanctuaries.browse(all, f.THIS_MONTH, 1, mood = "romance", onlyIds = wish).none { it.id == "paris" })
        assertTrue(Sanctuaries.browse(all, f.ALL, 1, mood = "nosuchmood").isEmpty())
    }

    @Test fun wishlistShareText() {
        assertEquals("", Sanctuaries.wishlistShareText(emptyList()))
        assertEquals("My XPLORE wishlist:\n- Paris\n- Udaipur\nFrom XPLORE: xplorejbl.com", Sanctuaries.wishlistShareText(listOf("Paris", "Udaipur")).replace("\r\n", "\n"))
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
        o.put("moodList", JSONArray().also { a -> moods.forEach { m -> a.put(JSONObject().put("id", m.id).put("label", m.label).put("description", m.description)) } })
        o.put("moods", JSONArray().also { a -> moods.forEach { m -> a.put(JSONObject().put("mood", m.id).put("ids", ids(Sanctuaries.byMood(all, m.id)))) } })
        o.put("combined", JSONArray().also { a -> a.put(JSONObject().put("note", "India + culture + best in December").put("ids", ids(Sanctuaries.browse(all, Sanctuaries.Filter.INDIA, 12, mood = "culture")))) })
        return o
    }

    @Test fun goldenExamplesStayTrue() {
        if (!file.exists()) { file.parentFile.mkdirs(); file.writeText(generate().toString(2)) }
        val saved = JSONObject(file.readText()); val fresh = generate()
        for (k in fresh.keys()) assertTrue("$k changed", fresh.get(k).let { f -> val s = saved.get(k); if (f is JSONObject) f.similar(s) else if (f is JSONArray) f.similar(s) else f == s })
    }
}
