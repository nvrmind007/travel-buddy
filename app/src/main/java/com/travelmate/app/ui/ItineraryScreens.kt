package com.travelmate.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalTaxi
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.travelmate.app.data.AppDb
import com.travelmate.app.data.ItineraryImporter
import com.travelmate.app.data.ItineraryStore
import com.travelmate.app.data.TripEntry
import com.travelmate.app.logic.Feature
import com.travelmate.app.logic.Itinerary
import com.travelmate.app.logic.ItineraryImportResult
import com.travelmate.app.logic.Tier
import com.travelmate.app.logic.TripCheck
import com.travelmate.app.logic.XpContact
import com.travelmate.app.logic.XpItem
import com.travelmate.app.logic.XpKind
import com.travelmate.app.logic.XpTrip
import com.travelmate.app.ui.theme.AppCard
import com.travelmate.app.ui.theme.Brand
import com.travelmate.app.ui.theme.HintText
import com.travelmate.app.ui.theme.ScreenHeader
import com.travelmate.app.ui.theme.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Checks text that arrived from outside the app (a shared .xptrip file's text, or a message with the code in it).
 * The PARENT must call this from MainActivity when the app is opened with ACTION_VIEW / ACTION_SEND for a .xptrip file or text,
 * then (only if the result is TripCheck.Verified and the user is a Member) call importTripText(...) or ItineraryImporter.import(ctx, db, trip).
 * Never throws.
 */
fun handleIncomingTripText(text: String): ItineraryImportResult = Itinerary.verifyFromText(text)

/** Checks [text] and, for Members only, imports it everywhere. Returns a plain-English message to show. */
suspend fun importTripText(ctx: Context, db: AppDb, text: String, isMember: Boolean): String {
    if (!isMember) return "Trip delivery is for XPLORE Members."
    return when (val r = handleIncomingTripText(text)) {
        is TripCheck.Verified -> try {
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) { ItineraryImporter.import(ctx, db, r.trip) }.sentence()
        } catch (e: Exception) { "Sorry, the trip could not be saved. Please try again." }
        else -> r.message
    }
}

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())
private val fullFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

private fun iconFor(k: XpKind): ImageVector = when (k) {
    XpKind.FLIGHT -> Icons.Filled.Flight
    XpKind.STAY -> Icons.Filled.Hotel
    XpKind.TRANSFER -> Icons.Filled.LocalTaxi
    XpKind.DINING -> Icons.Filled.Restaurant
    XpKind.ACTIVITY -> Icons.Filled.Explore
    XpKind.NOTE -> Icons.Filled.StickyNote2
}

private fun copyText(ctx: Context, label: String, text: String) {
    runCatching {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(ctx, "Copied: $text", Toast.LENGTH_SHORT).show()
    }
}

private fun openIntent(ctx: Context, intent: Intent, fail: String) {
    try { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (e: Exception) { Toast.makeText(ctx, fail, Toast.LENGTH_LONG).show() }
}
private fun dial(ctx: Context, phone: String) = openIntent(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone.trim()))), "No phone app found.")
private fun whatsApp(ctx: Context, phone: String) =
    openIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + Itinerary.whatsAppDigits(phone))), "WhatsApp could not be opened.")
private fun directions(ctx: Context, lat: Double, lon: Double, label: String) =
    openIntent(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(Itinerary.geoUri(lat, lon, label))), "No maps app found.")

private fun readTextFrom(ctx: Context, uri: Uri): String? = try {
    ctx.contentResolver.openInputStream(uri)?.use { s ->
        val bytes = s.readNBytesCapped(Itinerary.MAX_PACKAGE_CHARS * 2)
        String(bytes, Charsets.UTF_8)
    }
} catch (e: Exception) { null }

private fun java.io.InputStream.readNBytesCapped(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() <= max) { val n = read(buf); if (n < 0) break; out.write(buf, 0, n) }
    return out.toByteArray()
}

@Composable
fun ItineraryScreen(
    db: AppDb,
    isMember: Boolean,
    onUpgrade: () -> Unit,
    onContact: () -> Unit,
    onOpenDriverCard: (name: String?, phone: String?) -> Unit = { _, _ -> },
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ItineraryStore(ctx) }
    var refresh by remember { mutableIntStateOf(0) }
    val trips = remember(refresh) { store.list() }
    var pasted by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<TripEntry?>(null) }

    fun doImport(text: String) {
        if (text.isBlank()) { message = "Paste your trip code first, or choose the file."; return }
        busy = true
        scope.launch {
            message = importTripText(ctx, db, text, isMember)
            busy = false
            refresh++
            if (message?.startsWith("Trip ") == true) pasted = ""
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val t = readTextFrom(ctx, uri)
            if (t == null) message = "That file could not be read." else doImport(t)
        }
    }

    val today = LocalDate.now()

    LazyColumn(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("My XPLORE trip", "Prepared for you, ready offline", Icons.Filled.Flight) }

        if (!isMember) {
            item { MemberGate(Feature.ITINERARY_DELIVERY, Tier.EXPLORER, onUpgrade) { } }
            item { OutlinedButton(onClick = onContact, modifier = Modifier.fillMaxWidth()) { Text("Ask XPLORE about a prepared trip") } }
            return@LazyColumn
        }

        if (trips.isEmpty()) {
            item {
                AppCard(title = "No trip yet") {
                    HintText("XPLORE sends your whole trip as one code or one .xptrip file. Import it here and your days, hotel, driver and reminders appear in the app.")
                }
            }
        }

        item {
            AppCard(title = if (trips.isEmpty()) "Import my trip" else "Import another trip") {
                OutlinedTextField(
                    pasted, { pasted = it }, label = { Text("Paste the trip code") }, minLines = 2, maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        runCatching {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            pasted = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                        }
                    }) { Text("Paste") }
                    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Choose file") }
                }
                Button(onClick = { doImport(pasted) }, enabled = !busy, modifier = Modifier.padding(top = 8.dp).fillMaxWidth()) {
                    Text(if (busy) "Importing..." else "Import my trip")
                }
                message?.let { Text(it, modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Brand.Gold) }
            }
        }
        if (trips.isEmpty()) {
            item { OutlinedButton(onClick = onContact, modifier = Modifier.fillMaxWidth()) { Text("Ask XPLORE to prepare my trip") } }
            return@LazyColumn
        }

        for (entry in trips) {
            val trip = entry.trip
            item(key = "head_" + trip.id) { TripHeader(trip, today) }
            val focus = Itinerary.focusDay(trip, today)
            trip.days.forEachIndexed { idx, day ->
                item(key = "day_${trip.id}_$idx") { DayCard(trip, idx, day.date == today, idx == focus, ctx) }
            }
            item(key = "contacts_" + trip.id) { ContactsCard(trip, ctx) }
            if (trip.notes.isNotEmpty()) item(key = "notes_" + trip.id) { AppCard(title = "Notes from XPLORE") { Text(trip.notes) } }
            item(key = "actions_" + trip.id) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val driver = trip.driver()
                    if (driver != null) {
                        FilledTonalButton(onClick = { onOpenDriverCard(driver.name.ifEmpty { null }, driver.phone.ifEmpty { null }) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Show driver name card")
                        }
                    }
                    OutlinedButton(onClick = onContact, modifier = Modifier.fillMaxWidth()) { Text("Message XPLORE about this trip") }
                    TextButton(onClick = { confirmDelete = entry }, modifier = Modifier.fillMaxWidth()) { Text("Delete this trip", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    confirmDelete?.let { e ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this trip?") },
            text = { Text("This removes \"${e.trip.title}\" and the Plan items and hotel place it added. Anything you added yourself stays.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { ItineraryImporter.delete(ctx, db, e.trip.id) } }
                        refresh++
                        message = "Trip deleted."
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep it") } },
        )
    }
}

@Composable
private fun TripHeader(trip: XpTrip, today: LocalDate) {
    val st = Itinerary.status(trip, today)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(Brand.HeroGradient)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.VerifiedUser, null, tint = Brand.Gold)
            Text("From XPLORE · Verified", color = Brand.Gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp)
        }
        Text(trip.title, color = Brand.GoldBright, fontFamily = Brand.Display, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text("${trip.startDay.format(fullFmt)} to ${trip.endDay.format(fullFmt)}", color = Brand.Ivory)
        if (trip.client.isNotEmpty()) Text("Prepared for ${trip.client}", color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall)
        if (trip.travellers.isNotEmpty()) Text(trip.travellers.joinToString(", "), color = Color(0xAAFFFFFF), style = MaterialTheme.typography.bodySmall)
        Text(st.text, color = Brand.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        trip.hotel?.let { h ->
            Text("Hotel: ${h.name}${if (h.address.isNotEmpty()) ", " + h.address else ""}", color = Brand.Ivory, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun DayCard(trip: XpTrip, index: Int, isToday: Boolean, startOpen: Boolean, ctx: Context) {
    var open by remember(trip.id, index) { mutableStateOf(startOpen) }
    val day = trip.days[index]
    AppCard(
        title = null,
        accent = if (isToday) Brand.Gold else null,
        modifier = Modifier.clickable { open = !open },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Day ${index + 1} · ${day.date.format(dayFmt)}${if (isToday) " · Today" else ""}", fontWeight = FontWeight.SemiBold, color = if (isToday) Brand.Gold else MaterialTheme.colorScheme.onSurface)
                if (day.title.isNotEmpty()) Text(day.title, style = MaterialTheme.typography.bodyMedium)
            }
            Text(if (open) "Hide" else "${day.items.size} items", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) {
            if (day.items.isEmpty()) HintText("Nothing planned. A free day.")
            day.items.forEach { ItemRow(trip, it, ctx) }
        }
    }
}

@Composable
private fun ItemRow(trip: XpTrip, item: XpItem, ctx: Context) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(iconFor(item.kind), item.kind.label, tint = Brand.Gold, modifier = Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${item.time?.toString() ?: "Any time"}  ${item.title}", fontWeight = FontWeight.Medium)
            if (item.place.isNotEmpty()) Text(item.place, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (item.confirmation.isNotEmpty()) {
                Text("Confirmation: ${item.confirmation} (tap to copy)", style = MaterialTheme.typography.bodySmall, color = Brand.Gold,
                    modifier = Modifier.clickable { copyText(ctx, "Confirmation", item.confirmation) })
            }
            if (item.notes.isNotEmpty()) Text(item.notes, style = MaterialTheme.typography.bodySmall)
            val c = trip.contactFor(item)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.lat != null && item.lon != null) {
                    OutlinedButton(onClick = { directions(ctx, item.lat, item.lon, item.place.ifEmpty { item.title }) }) {
                        Icon(Icons.Filled.Directions, null); Text("  Directions")
                    }
                }
                if (c != null && c.phone.isNotEmpty()) {
                    OutlinedButton(onClick = { dial(ctx, c.phone) }) { Icon(Icons.Filled.Call, null); Text("  Call ${c.name.ifEmpty { c.role }.substringBefore(' ')}", maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun ContactsCard(trip: XpTrip, ctx: Context) {
    val list = trip.contacts.filter { it.phone.isNotEmpty() || it.name.isNotEmpty() }
    val hotel = trip.hotel
    if (list.isEmpty() && hotel?.phone.isNullOrEmpty()) return
    AppCard(title = "Contacts") {
        hotel?.takeIf { it.phone.isNotEmpty() }?.let { h -> ContactRow(ctx, XpContact("Hotel", h.name, h.phone)) }
        list.forEach { ContactRow(ctx, it) }
    }
}

@Composable
private fun ContactRow(ctx: Context, c: XpContact) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(c.role.ifEmpty { "Contact" }, style = MaterialTheme.typography.labelMedium, color = Brand.Gold)
        Text(c.name.ifEmpty { c.phone }, fontWeight = FontWeight.Medium)
        if (c.phone.isNotEmpty()) {
            Text(c.phone, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                OutlinedButton(onClick = { dial(ctx, c.phone) }) { Icon(Icons.Filled.Call, null); Text("  Call") }
                OutlinedButton(onClick = { whatsApp(ctx, c.phone) }) { Icon(Icons.Filled.Chat, null); Text("  WhatsApp") }
            }
        }
    }
}
