@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.travelmate.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.travelmate.app.logic.Xplore
import com.travelmate.app.logic.XploreContact
import com.travelmate.app.logic.TripContext
import androidx.compose.foundation.border
import java.time.LocalDate
import java.time.ZonedDateTime

// XPLORE palette (same values as ui.theme.Brand, kept local so this file stands alone).
private val XObsidian = Color(0xFF08080A)
private val XGold = Color(0xFFD8B768)
private val XGoldBright = Color(0xFFFAECC8)
private val XIvory = Color(0xFFF4F2EC)
private val XCard = Color(0xFF121217)
private val XMuted = Color(0xFFC9C3B3)
private val XDarkText = Color(0xFF1A1405)
private val XGoldGradient = listOf(Color(0xFFE8CC88), Color(0xFFD8B768), Color(0xFFB88A2E))
private val XHeroGradient = listOf(Color(0xFF3A2F14), Color(0xFF1B160C), Color(0xFF0B0B0E))
private val XSerif = com.travelmate.app.ui.theme.Brand.Display
private val XError = Color(0xFFFF8A80)

// ---------- small shared pieces ----------

/** Gold gradient button. Other screens copy this rather than call it. */
@Composable
fun EnquireButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(XGoldGradient)).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = XDarkText, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

@Composable
private fun OutlineGoldButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(50))
            .background(Color.Transparent).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp)
            .then(Modifier),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = XGold, fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
}

@Composable
private fun Eyebrow(text: String) {
    Text(text.uppercase(), color = XGold, fontSize = 11.sp, letterSpacing = 2.6.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun XCardBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.material3.Surface(
        modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = XCard,
        border = BorderStroke(1.dp, XGold.copy(alpha = 0.35f)),
    ) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() } }
}

@Composable
private fun Hero(eyebrow: String, title: String, subtitle: String) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(XHeroGradient)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Eyebrow(eyebrow)
        Text(title, color = XGoldBright, fontFamily = XSerif, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 34.sp)
        Text(subtitle, color = XIvory, fontSize = 14.sp)
    }
}

@Composable
private fun Body(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(XObsidian).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
private fun XField(
    value: String, onChange: (String) -> Unit, label: String, error: String? = null,
    keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true,
) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
            isError = error != null, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            minLines = if (singleLine) 1 else 3,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = XIvory, unfocusedTextColor = XIvory,
                focusedBorderColor = XGold, unfocusedBorderColor = XGold.copy(alpha = 0.4f),
                focusedLabelColor = XGold, unfocusedLabelColor = XMuted, cursorColor = XGold,
                errorBorderColor = XError, errorLabelColor = XError, errorTextColor = XIvory,
            ),
        )
        if (error != null) Text(error, color = XError, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
    }
}

@Composable
private fun GoldChips(options: List<String>, selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { o ->
            FilterChip(
                selected = o == selected, onClick = { onPick(if (o == selected) "" else o) }, label = { Text(o) },
                colors = FilterChipDefaults.filterChipColors(
                    labelColor = XIvory, selectedContainerColor = XGold, selectedLabelColor = XDarkText, containerColor = XCard,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true, selected = o == selected, borderColor = XGold.copy(alpha = 0.4f), selectedBorderColor = XGold,
                ),
            )
        }
    }
}

@Composable
private fun MultiChips(options: List<String>, selected: List<String>, onToggle: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { o ->
            val on = selected.any { it.equals(o, ignoreCase = true) }
            FilterChip(
                selected = on, onClick = { onToggle(o) }, label = { Text(o) },
                colors = FilterChipDefaults.filterChipColors(
                    labelColor = XIvory, selectedContainerColor = XGold, selectedLabelColor = XDarkText, containerColor = XCard,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true, selected = on, borderColor = XGold.copy(alpha = 0.4f), selectedBorderColor = XGold,
                ),
            )
        }
    }
}

// ---------- opening apps, always guarded ----------

private fun copyToClipboard(ctx: Context, text: String) {
    try {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("XPLORE", text))
    } catch (_: Exception) {
    }
}

/** Tries to open [uri]. If nothing can handle it, copies [fallbackCopy] and tells the user in plain words. */
private fun openOrCopy(ctx: Context, action: String, uri: String, fallbackCopy: String, what: String) {
    try {
        ctx.startActivity(Intent(action, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        copyToClipboard(ctx, fallbackCopy)
        Toast.makeText(ctx, "Could not open $what on this phone. I copied it so you can paste it yourself.", Toast.LENGTH_LONG).show()
    }
}

private fun openWhatsApp(ctx: Context, number: String, text: String) =
    openOrCopy(ctx, Intent.ACTION_VIEW, Xplore.whatsappUrl(number, text), text, "WhatsApp")

private fun openEmail(ctx: Context, subject: String, body: String) =
    openOrCopy(ctx, Intent.ACTION_SENDTO, Xplore.mailtoUrl(XploreContact.EMAIL, subject, body), "${XploreContact.EMAIL}\n\n$body", "email")

private const val PRIVACY_NOTE =
    "Tapping a button opens WhatsApp or your email app with the message ready. You press Send yourself. " +
        "Nothing is stored on a server and the app does not track you. XPLORE replies by phone or WhatsApp."

// ---------- Concierge ----------

@Composable
fun ConciergeScreen(memberName: String?, isMember: Boolean, trip: TripContext? = null) {
    val ctx = LocalContext.current
    Body {
        Hero(
            "XPLORE Luxury Travel Atelier", "Your XPLORE concierge",
            if (isMember) "Member priority line. Ask the founders anything about your trip." else XploreContact.RESPONSE_PROMISE,
        )
        if (isMember) Text(XploreContact.RESPONSE_PROMISE + ". " + XploreContact.HOURS_TEXT + ".", color = XMuted, fontSize = 13.sp)
        QuickRequests(memberName, trip)
        ConciergeAction("WhatsApp Krishna", "${XploreContact.KRISHNA_ROLE}. Trip design and itineraries.") {
            openWhatsApp(ctx, XploreContact.KRISHNA_WA, Xplore.genericMessage(memberName))
        }
        ConciergeAction("WhatsApp Vaibhav", "${XploreContact.VAIBHAV_ROLE}. Bookings and live support.") {
            openWhatsApp(ctx, XploreContact.VAIBHAV_WA, Xplore.genericMessage(memberName))
        }
        ConciergeAction("Call office", "Opens your dialer with ${XploreContact.OFFICE_PHONE}. It does not call by itself.") {
            openOrCopy(ctx, Intent.ACTION_DIAL, "tel:${XploreContact.OFFICE_TEL}", XploreContact.OFFICE_PHONE, "the phone dialer")
        }
        ConciergeAction("Email", "Writes to ${XploreContact.EMAIL} in your email app.") {
            openEmail(ctx, "Enquiry from the Travel Buddy app", Xplore.genericMessage(memberName))
        }
        ConciergeAction("Instagram", "Opens ${XploreContact.INSTAGRAM_HANDLE}.") {
            openOrCopy(ctx, Intent.ACTION_VIEW, XploreContact.INSTAGRAM_URL, XploreContact.INSTAGRAM_URL, "Instagram")
        }
        ConciergeAction("Open office in Maps", XploreContact.ADDRESS) {
            val q = Uri.encode(XploreContact.ADDRESS)
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                openOrCopy(ctx, Intent.ACTION_VIEW, "https://www.google.com/maps/search/?api=1&query=$q", XploreContact.ADDRESS, "Maps")
            }
        }
        Text("Nothing is sent until you tap. $PRIVACY_NOTE", color = XMuted, fontSize = 12.sp)
    }
}

@Composable
private fun QuickRequests(memberName: String?, trip: TripContext?) {
    val ctx = LocalContext.current
    var helpOpen by rememberSaveable { mutableStateOf(false) }
    Eyebrow("Quick requests")
    Text("One tap opens WhatsApp with the message ready. You press Send.", color = XMuted, fontSize = 13.sp)
    val all = Xplore.QuickRequest.values().toList()
    all.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { q ->
                QuickCard(q, Modifier.weight(1f).fillMaxHeight()) {
                    if (q == Xplore.QuickRequest.HELP) helpOpen = true
                    openWhatsApp(ctx, Xplore.quickRequestWa(q), Xplore.quickRequestMessage(q, trip, memberName))
                }
            }
            if (pair.size == 1) Box(Modifier.weight(1f))
        }
    }
    if (helpOpen) {
        XCardBox {
            Text("Need to speak to someone right now? Call ${XploreContact.VAIBHAV_NAME} directly.", color = XIvory, fontSize = 14.sp)
            EnquireButton("Call ${XploreContact.VAIBHAV_NAME}") {
                openOrCopy(ctx, Intent.ACTION_DIAL, Xplore.telUri(XploreContact.VAIBHAV_PHONE).orEmpty(), XploreContact.VAIBHAV_PHONE, "the phone dialer")
            }
        }
    }
}

@Composable
private fun QuickCard(q: Xplore.QuickRequest, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 84.dp).clip(RoundedCornerShape(20.dp)).background(XCard)
            .border(BorderStroke(1.dp, XGold.copy(alpha = 0.35f)), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(q.title, color = XGoldBright, fontFamily = XSerif, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Text(q.hint, color = XMuted, fontSize = 12.sp)
    }
}

@Composable
private fun ConciergeAction(title: String, line: String, onClick: () -> Unit) {
    XCardBox {
        Text(line, color = XMuted, fontSize = 13.sp)
        EnquireButton(title, onClick)
    }
}

// ---------- Plan a journey ----------

private const val PREFS = "xplore_private"

@Composable
fun PlanJourneyScreen(initialDestination: String? = null, memberName: String? = null, initialDestinations: List<String> = emptyList()) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    var rememberMe by rememberSaveable { mutableStateOf(prefs.getBoolean("remember", false)) }
    // One text box holds all places, separated by commas. Chips add or remove a place.
    var destination by rememberSaveable {
        mutableStateOf(Xplore.joinDestinations(Xplore.parseDestinations(initialDestination) + initialDestinations))
    }
    var budget by rememberSaveable { mutableStateOf("") }
    var occasion by rememberSaveable { mutableStateOf("") }
    var departure by rememberSaveable { mutableStateOf("") }
    var timing by rememberSaveable { mutableStateOf("") }
    var party by rememberSaveable { mutableStateOf(2) }
    var mood by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable {
        mutableStateOf(if (prefs.getBoolean("remember", false)) prefs.getString("name", null) ?: memberName.orEmpty() else memberName.orEmpty())
    }
    var phone by rememberSaveable { mutableStateOf(if (prefs.getBoolean("remember", false)) prefs.getString("phone", "").orEmpty() else "") }
    var wishes by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val timings = remember { Xplore.timingOptions(LocalDate.now()) }

    fun request() = Xplore.JourneyRequest(destination, timing, party, mood, name, phone, wishes, budget, occasion, departure)
    fun valid() = Xplore.isValidName(name) && Xplore.isValidPhone(phone) && Xplore.isValidDestination(destination) && Xplore.isValidPartySize(party)
    fun saveDetails() {
        prefs.edit().putBoolean("remember", rememberMe).apply {
            if (rememberMe) putString("name", name.trim()).putString("phone", phone.trim()) else remove("name").remove("phone")
        }.apply()
    }

    Body {
        Hero("Bespoke journeys", "Plan your bespoke journey", "Tell us a little. Krishna and Vaibhav shape the rest, by hand.")
        XField(destination, { destination = it }, "Where would you like to go? (separate places with commas)", if (tried) Xplore.destinationProblem(destination) else null)
        MultiChips(Xplore.destinationSuggestions.take(10), Xplore.parseDestinations(destination)) { destination = Xplore.toggleDestination(destination, it) }
        XField(departure, { departure = it }, "Departure city (optional)")
        Eyebrow("When")
        GoldChips(timings, timing) { timing = it }
        Eyebrow("Party size")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StepperButton("-") { if (party > 1) party-- }
            Text("$party ${if (party == 1) "guest" else "guests"}", color = XIvory, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            StepperButton("+") { if (party < 50) party++ }
        }
        if (tried) Xplore.partyProblem(party)?.let { Text(it, color = XError, fontSize = 12.sp) }
        Eyebrow("Travel mood")
        GoldChips(Xplore.moods, mood) { mood = it }
        Eyebrow("Occasion (optional)")
        GoldChips(Xplore.occasions, occasion) { occasion = it }
        Eyebrow("Budget level (optional)")
        GoldChips(Xplore.budgetLevels, budget) { budget = it }
        XField(name, { name = it }, "Your name", if (tried) Xplore.nameProblem(name) else null)
        XField(phone, { phone = it }, "Phone / WhatsApp", if (tried) Xplore.phoneProblem(phone) else null, KeyboardType.Phone)
        XField(wishes, { wishes = it }, "Special wishes (optional)", singleLine = false)
        Row(Modifier.fillMaxWidth().clickable { rememberMe = !rememberMe }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(rememberMe, { rememberMe = it }, colors = CheckboxDefaults.colors(checkedColor = XGold, checkmarkColor = XDarkText, uncheckedColor = XGold))
            Text("Remember my name and phone on this phone", color = XIvory, fontSize = 14.sp)
        }
        EnquireButton("Send on WhatsApp") {
            tried = true
            if (valid()) {
                saveDetails()
                openWhatsApp(ctx, XploreContact.KRISHNA_WA, Xplore.journeyMessage(request(), XploreContact.KRISHNA_NAME, memberName, Xplore.WA_MAX_ENCODED))
            }
        }
        OutlineGoldButton("Send by email instead") {
            tried = true
            if (valid()) {
                saveDetails()
                openEmail(ctx, "Journey request: ${destination.trim()}", Xplore.journeyMessage(request(), "XPLORE team", memberName))
            }
        }
        if (tried && !valid()) Text("Please fix the red notes above, then try again.", color = XError, fontSize = 13.sp)
        Text(PRIVACY_NOTE, color = XMuted, fontSize = 12.sp)
    }
}

@Composable
private fun StepperButton(sign: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(XCard).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(sign, color = XGold, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
}

// ---------- Driver name card ----------

private fun Context.findActivity(): android.app.Activity? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}

/** A big card to hold up at the airport. Keeps the screen on and bright while it is open, then puts things back. */
@Composable
fun DriverCardScreen(guestName: String?, driverName: String? = null, driverPhone: String? = null) {
    val ctx = LocalContext.current
    var guest by rememberSaveable { mutableStateOf(guestName.orEmpty()) }
    var editing by rememberSaveable { mutableStateOf(false) }

    androidx.compose.runtime.DisposableEffect(Unit) {
        val window = ctx.findActivity()?.window
        val oldBrightness = window?.attributes?.screenBrightness ?: -1f
        window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window?.attributes = window?.attributes?.also { it.screenBrightness = 1f }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes = window?.attributes?.also { it.screenBrightness = oldBrightness }
        }
    }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(XObsidian).padding(12.dp)) {
        val landscape = maxWidth > maxHeight
        val nameSp = (Xplore.driverCardNameSizeSp(guest) * (if (landscape) 0.6f else 1f)).toInt()
        val card: @Composable (Modifier) -> Unit = { m ->
            Column(
                m.clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(XHeroGradient))
                    .border(BorderStroke(2.dp, Brush.horizontalGradient(XGoldGradient)), RoundedCornerShape(28.dp)).padding(16.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("XPLORE", color = XGold, fontFamily = XSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = 8.sp)
                Text("LUXURY TRAVEL ATELIER", color = XMuted, fontSize = 10.sp, letterSpacing = 3.sp)
                androidx.compose.foundation.layout.Spacer(Modifier.size(if (landscape) 8.dp else 24.dp))
                Text(
                    Xplore.driverCardTitle(guest), color = XGoldBright, fontFamily = XSerif, fontWeight = FontWeight.SemiBold,
                    fontSize = nameSp.sp, lineHeight = (nameSp * 1.1f).sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Xplore.driverLine(driverName)?.let {
                    androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
                    Text(it, color = XIvory, fontSize = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        val controls: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (editing) XField(guest, { guest = it }, "Guest name")
                OutlineGoldButton(if (editing) "Done" else "Edit name") { editing = !editing }
                val tel = Xplore.telUri(driverPhone)
                if (tel != null) EnquireButton("Call your driver") { openOrCopy(ctx, Intent.ACTION_DIAL, tel, driverPhone.orEmpty(), "the phone dialer") }
                Text("Screen stays on and bright while this card is open.", color = XMuted, fontSize = 11.sp)
            }
        }
        if (landscape) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                card(Modifier.weight(1.6f).fillMaxSize())
                controls(Modifier.weight(1f))
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                card(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------- Consultation ----------

@Composable
fun ConsultationScreen(memberName: String?) {
    val ctx = LocalContext.current
    var name by rememberSaveable { mutableStateOf(memberName.orEmpty()) }
    var phone by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf("") }
    var timing by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val timings = remember { Xplore.timingOptions(LocalDate.now()) }
    val open = remember { Xplore.isConsultationOpenNow(ZonedDateTime.now()) }

    Body {
        Hero("Private consultation", "Book a private consultation", "One dedicated hour directly with Krishna and Vaibhav. No call centres, no templates.")
        XCardBox {
            Text("Hours: ${XploreContact.HOURS_TEXT}", color = XIvory, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (open) "The office is open now. Messages are usually answered fast." else "The office is closed now. Send your message and they will reply when they open.",
                color = if (open) XGoldBright else XMuted, fontSize = 13.sp,
            )
        }
        XField(name, { name = it }, "Your name", if (tried) Xplore.nameProblem(name) else null)
        XField(phone, { phone = it }, "Phone / WhatsApp", if (tried) Xplore.phoneProblem(phone) else null, KeyboardType.Phone)
        XField(destination, { destination = it }, "Desired destination (optional)")
        Eyebrow("Travel dates or season")
        GoldChips(timings, timing) { timing = it }
        EnquireButton("Send on WhatsApp") {
            tried = true
            if (Xplore.isValidName(name) && Xplore.isValidPhone(phone)) {
                val msg = Xplore.consultationMessage(Xplore.ConsultationRequest(name, phone, destination, timing), memberName)
                openWhatsApp(ctx, XploreContact.KRISHNA_WA, msg)
            }
        }
        Text(PRIVACY_NOTE, color = XMuted, fontSize = 12.sp)
    }
}

// ---------- Services ----------

@Composable
fun ServicesScreen(onEnquire: (serviceTitle: String) -> Unit) {
    Body {
        Hero("The atelier services", "Seven services, one desk", "Everything for a journey, handled by the founders.")
        Xplore.services.forEach { s -> ServiceCard(s, onEnquire) }
    }
}

@Composable
private fun ServiceCard(s: com.travelmate.app.logic.XploreService, onEnquire: (String) -> Unit) {
    var open by rememberSaveable(s.title) { mutableStateOf(false) }
    XCardBox {
        Column(Modifier.fillMaxWidth().clickable { open = !open }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(s.title, color = XGoldBright, fontFamily = XSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
            Text(s.tagline, color = XMuted, fontSize = 13.sp)
            Text(if (open) "Hide steps" else "Show 3 steps", color = XGold, fontSize = 12.sp, letterSpacing = 1.sp)
        }
        if (open) {
            s.steps.forEachIndexed { i, st ->
                Column(Modifier.padding(top = 4.dp)) {
                    Text("${i + 1}. ${st.title}", color = XIvory, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text(st.detail, color = XMuted, fontSize = 13.sp)
                }
            }
            EnquireButton("Enquire about this") { onEnquire(s.title) }
        }
    }
}

// ---------- About ----------

@Composable
fun AboutXploreScreen() {
    val ctx = LocalContext.current
    Body {
        Hero("Our heritage", "Travel, never off the shelf.", "Zero templates. Direct founder access. Luxury travel built from scratch by Krishna and Vaibhav.")
        XCardBox {
            Eyebrow("The story")
            Text(
                "Founded by Krishna and Vaibhav, XPLORE creates journeys shaped around you, not pre-made packages. From Rajasthan's royal heritage " +
                    "and Kashmir's quiet escapes to the Maldives and Amalfi Coast, every detail is thoughtfully curated, personally planned and " +
                    "tailored to how you want to travel.",
                color = XIvory, fontSize = 14.sp,
            )
            Text("28 Indian States, 100+ Countries.", color = XMuted, fontSize = 13.sp)
        }
        XCardBox {
            Eyebrow("The founders")
            Xplore.founders.forEach { f ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text(f.fullName, color = XGoldBright, fontFamily = XSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                    Text(f.role, color = XMuted, fontSize = 13.sp)
                }
            }
        }
        XCardBox {
            Eyebrow("Founder-led, zero templates")
            Text("Direct founder access. No call centres. Every booking, transfer and live adjustment is handled for you.", color = XIvory, fontSize = 14.sp)
        }
        XCardBox {
            Eyebrow("Links")
            TextButton({ openOrCopy(ctx, Intent.ACTION_VIEW, XploreContact.WEBSITE, XploreContact.WEBSITE, "the website") }) {
                Text("xplorejbl.com", color = XGold)
            }
            TextButton({ openOrCopy(ctx, Intent.ACTION_VIEW, XploreContact.INSTAGRAM_URL, XploreContact.INSTAGRAM_URL, "Instagram") }) {
                Text(XploreContact.INSTAGRAM_HANDLE, color = XGold)
            }
            Text(XploreContact.ADDRESS, color = XMuted, fontSize = 12.sp)
        }
        Text("Made with love from India", color = XGold, fontFamily = XSerif, fontSize = 18.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
