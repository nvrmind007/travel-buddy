package com.travelmate.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.travelmate.app.data.AppDb
import com.travelmate.app.logic.Geo
import com.travelmate.app.logic.LatLon
import com.travelmate.app.logic.Nav
import com.travelmate.app.nearby.Nearby
import com.travelmate.app.nearby.NearbyException
import com.travelmate.app.ui.theme.AppCard
import kotlinx.coroutines.launch

/** Lets the Assistant open Nearby on the right category ("find a pharmacy"). */
object NearbyBus { var category by androidx.compose.runtime.mutableStateOf<String?>(null) }

/** Useful places near you or near your hotel. The list is saved on the phone, so it still works with no internet. */
@Composable
fun NearbyScreen(db: AppDb, onOpen: (String, String) -> Unit = { _, _ -> }) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val places by db.places().all().collectAsState(initial = emptyList())
    val pins by db.pins().all().collectAsState(initial = emptyList())
    val loc = rememberFix(active = true)
    val fix by loc.fix
    val online by rememberOnline()
    var category by remember { mutableStateOf(NearbyBus.category?.takeIf { it in Nearby.labels } ?: Nearby.FOOD) }
    androidx.compose.runtime.LaunchedEffect(Unit) { NearbyBus.category = null }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf(1000) }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val meta = remember { NearbyMeta(ctx) }
    var savedAt by remember { mutableStateOf(meta.at) }

    val hotel = pins.firstOrNull { it.home }
    // measure from where you are; if the phone has no position, from the hotel
    val ref: LatLon? = fix?.point ?: hotel?.let { LatLon(it.lat, it.lon) }
    val refName = if (fix != null) "you" else hotel?.name ?: ""
    val shown = places.filter { it.category == category }
        .map { it to (ref?.let { r -> Nav.distanceM(r, LatLon(it.lat, it.lon)) } ?: 0.0) }
        .sortedBy { it.second }.take(30)

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            com.travelmate.app.ui.theme.ScreenHeader("Nearby", "Food, hospitals, ATMs, transport and police", com.travelmate.app.ui.theme.PageIcons.Nearby)
            com.travelmate.app.ui.theme.HintText("From OpenStreetMap. Only your coordinates are sent when you press update; the list is then saved for offline use.")
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(500 to "500 m", 1000 to "1 km", 2000 to "2 km")) { (m, l) -> FilterChip(selected = radius == m, onClick = { radius = m }, label = { Text(l) }) }
            }
            fun update(force: Boolean) {
                val r = ref ?: return
                if (!force && Nearby.isFresh(meta.lat, meta.lon, meta.at, meta.radius, r.lat, r.lon, radius)) {
                    message = "Your saved list already covers this spot and is under 6 hours old, so nothing was downloaded."; return
                }
                busy = true; message = ""
                job = scope.launch {
                    message = try {
                        val quick = minOf(500, radius)
                        var used = quick
                        var wideError: String? = null
                        // 1) a small, fast search first, so something useful shows quickly
                        var found = Nearby.fetch(r.lat, r.lon, quick)
                        if (found.isNotEmpty()) {
                            db.places().deleteAll(); db.places().putAll(found)
                            meta.save(r.lat, r.lon, used); savedAt = meta.at
                            message = "Saved ${found.size} places within $quick m. Looking wider…"
                        }
                        // 2) then the distance you chose, or a wider one if nothing was close
                        val wide = if (radius > quick) radius else if (found.isEmpty() && quick < 2000) 2000 else 0
                        if (wide > 0) {
                            Nearby.resetThrottle()
                            try {
                                val more = Nearby.fetch(r.lat, r.lon, wide)
                                if (more.isNotEmpty()) {
                                    db.places().deleteAll(); db.places().putAll(more)        // replaced only after a good answer, never wiped by an empty one
                                    found = more; used = wide
                                    meta.save(r.lat, r.lon, used); savedAt = meta.at
                                }
                            } catch (e: NearbyException) { if (found.isEmpty()) throw e else wideError = e.message }
                        }
                        val dist = if (used >= 1000) "${used / 1000} km" else "$used m"
                        when {
                            found.isEmpty() -> "No places were found here. Your saved list was kept."
                            wideError != null -> "Saved ${found.size} places within $dist of $refName. The wider search did not finish: $wideError"
                            else -> "Saved ${found.size} places within $dist of $refName."
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { "Cancelled. Your saved list was kept."
                    } catch (e: NearbyException) { (e.message ?: "Could not update.") + if (places.isNotEmpty()) " Your saved list is still here." else "" }
                    busy = false; job = null
                }
            }
            Button(enabled = ref != null && online, onClick = { if (busy) job?.cancel() else update(false) }) { Text(if (busy) "Updating… tap to cancel" else "Update places around $refName") }
            if (savedAt > 0) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Saved list: ${places.size} places, ${((System.currentTimeMillis() - savedAt) / 3_600_000L).let { if (it < 1) "under an hour" else if (it < 48) "$it h" else "${it / 24} days" }} old", style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.TextButton(enabled = !busy && ref != null && online, onClick = { update(true) }) { Text("Refresh anyway") }
            }
            if (ref == null) {
                if (!loc.granted.value) Button(onClick = loc.request) { Text("Allow location") }
                Text("Waiting for your position, or pin your hotel on the map.", style = MaterialTheme.typography.bodySmall)
            } else if (!online) Text("You are offline. The saved list below is still available.", style = MaterialTheme.typography.bodySmall)
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
        }
        item {
            var wiki by remember { mutableStateOf(com.travelmate.app.nearby.Wiki.decode(meta.wiki)) }
            var wikiBusy by remember { mutableStateOf(false) }
            var wikiMsg by remember { mutableStateOf("") }
            var wikiOpen by remember { mutableStateOf(false) }
            val sorted = remember(wiki, ref) { ref?.let { r -> com.travelmate.app.nearby.Wiki.sortByDistance(wiki, r.lat, r.lon) } ?: wiki.map { it to 0.0 } }
            AppCard(title = "Worth knowing nearby") {
                Text("Short Wikipedia notes about sights and landmarks close to you. Saved on the phone once loaded.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Button(enabled = ref != null && online && !wikiBusy, onClick = {
                        val r = ref ?: return@Button
                        wikiBusy = true; wikiMsg = ""
                        scope.launch {
                            wikiMsg = try {
                                val found = com.travelmate.app.nearby.Wiki.fetch(r.lat, r.lon)
                                if (found.isEmpty()) "Nothing on Wikipedia within 1.5 km of here." else { wiki = found; meta.wiki = com.travelmate.app.nearby.Wiki.encode(found); wikiOpen = true; "Saved ${found.size} notes." }
                            } catch (e: NearbyException) { e.message ?: "Could not load." }
                            wikiBusy = false
                        }
                    }) { Text(if (wikiBusy) "Loading…" else "Learn about this area") }
                    if (wiki.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { wikiOpen = !wikiOpen }) { Text(if (wikiOpen) "Hide" else "Show ${wiki.size}") }
                }
                if (wikiMsg.isNotEmpty()) Text(wikiMsg, style = MaterialTheme.typography.bodySmall)
                if (wikiOpen) sorted.take(12).forEach { (w, d) ->
                    Column(Modifier.fillMaxWidth().clickable { com.travelmate.app.ui.Launch.start(ctx, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(com.travelmate.app.nearby.Wiki.pageUrl(w))), "No browser is installed.") }.padding(vertical = 4.dp)) {
                        Text(w.title + if (ref != null) "  ·  ${if (d < 1000) "${d.toInt()} m" else Geo.format(d / 1000)}" else "", style = MaterialTheme.typography.titleSmall)
                        Text(w.summary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (wiki.isNotEmpty()) Text("Source: Wikipedia (CC BY-SA). Tap a note to read the full article.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Nearby.labels.entries.toList()) { (k, v) -> FilterChip(selected = category == k, onClick = { category = k }, label = { Text(v) }) }
            }
        }
        if (shown.isEmpty()) item {
            AppCard(title = "Nothing saved") { Text("Press update while online to save places in this category.", style = MaterialTheme.typography.bodyMedium) }
        }
        items(shown, key = { it.first.id }) { (p, d) ->
            AppCard(title = p.name) {
                Row(Modifier.fillMaxWidth().clickable { RouteBus.request = RouteRequest(p.name, p.lat, p.lon); onOpen("Trip", "Maps") }.padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(listOfNotNull(p.extra.takeIf { it.isNotBlank() }, if (ref != null) "${if (d < 1000) "${d.toInt()} m" else Geo.format(d / 1000)} from $refName" else null).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Directions", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                androidx.compose.material3.TextButton(onClick = {
                    message = Launch.start(ctx, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(com.travelmate.app.nearby.Wiki.transitUrl(p.lat, p.lon))), "No app can open public transport directions.") ?: ""
                }) { Text("Public transport there") }
            }
        }
    }
}


/** Where and when the saved list was downloaded, so the app can skip a pointless re-download. */
private class NearbyMeta(ctx: android.content.Context) {
    private val p = ctx.applicationContext.getSharedPreferences("tm_nearby", android.content.Context.MODE_PRIVATE)
    val lat get() = p.getFloat("lat", 0f).toDouble()
    val lon get() = p.getFloat("lon", 0f).toDouble()
    val at get() = p.getLong("at", 0L)
    val radius get() = p.getInt("radius", 0)
    var wiki: String
        get() = p.getString("wiki", "") ?: ""
        set(v) { p.edit().putString("wiki", v).putLong("wiki_at", System.currentTimeMillis()).apply() }
    val wikiAt get() = p.getLong("wiki_at", 0L)
    fun save(lat: Double, lon: Double, radius: Int) { p.edit().putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).putLong("at", System.currentTimeMillis()).putInt("radius", radius).apply() }
}
