package com.travelmate.app.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.travelmate.app.data.EntitlementStore
import com.travelmate.app.logic.Entitlement
import com.travelmate.app.logic.Feature
import com.travelmate.app.logic.Membership
import com.travelmate.app.logic.Tier
import com.travelmate.app.ui.theme.AppCard
import com.travelmate.app.ui.theme.HintText
import com.travelmate.app.ui.theme.SectionTitle

// Same values as com.travelmate.app.ui.theme.Brand (kept local so this file stands alone; swap to Brand.* if you like).
private val Gold = Color(0xFFD8B768)
private val GoldBright = Color(0xFFFAECC8)
private val Obsidian = Color(0xFF08080A)
private val Ink = Color(0xFF1A1405)
private val GoldGradient = listOf(Color(0xFFE8CC88), Color(0xFFD8B768), Color(0xFFB88A2E))
private val HeroGradient = listOf(Color(0xFF3A2F14), Color(0xFF1B160C), Color(0xFF0B0B0E))

/** Small chip for Home or More: gold MEMBER or grey EXPLORER. */
@Composable
fun TierBadge(tier: Tier, modifier: Modifier = Modifier) {
    val member = tier == Tier.MEMBER
    Box(
        modifier.clip(RoundedCornerShape(50))
            .then(if (member) Modifier.background(Brush.horizontalGradient(GoldGradient)) else Modifier.background(Color(0xFF2A2A30)))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            if (member) "MEMBER" else "EXPLORER",
            color = if (member) Ink else Color(0xFFB9B9C0),
            fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        )
    }
}

/** Shows [content] when [tier] may use [feature]. Otherwise one calm teaser card with a way to the membership page. */
@Composable
fun MemberGate(feature: Feature, tier: Tier, onUpgrade: () -> Unit, content: @Composable () -> Unit) {
    if (Membership.allows(feature, tier)) { content(); return }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(HeroGradient)).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(shape = CircleShape, color = Color(0x33D8B768)) {
                Icon(Icons.Filled.Lock, null, tint = Gold, modifier = Modifier.padding(14.dp))
            }
            Text(feature.title, color = GoldBright, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text(Membership.lockedMessage(feature), color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodyMedium)
            Text("Explorer is free and stays free. Membership adds more.", color = Color(0x99FFFFFF), style = MaterialTheme.typography.bodySmall)
            GoldButton("See membership", onUpgrade)
        }
    }
}

@Composable
private fun GoldButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick, modifier = modifier,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Ink),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        shape = RoundedCornerShape(50),
    ) {
        Box(Modifier.background(Brush.horizontalGradient(GoldGradient)).padding(horizontal = 22.dp, vertical = 11.dp), contentAlignment = Alignment.Center) {
            Text(text, color = Ink, fontWeight = FontWeight.SemiBold)
        }
    }
}

private fun readClipboard(ctx: Context): String? =
    runCatching { (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString() }.getOrNull()

/** Opens Google's code scanner (it brings its own camera screen, so no camera permission is needed). */
private fun scanCode(ctx: Context, onText: (String) -> Unit, onProblem: (String) -> Unit) {
    com.travelmate.app.security.LockGrace.expectExternal()
    val opts = com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder().setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE).build()
    com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(ctx, opts).startScan()
        .addOnSuccessListener { b -> val v = b.rawValue; if (v != null) onText(v) else onProblem("The code could not be read.") }
        .addOnFailureListener { onProblem("Scanning needs Google Play services on this phone. Paste the code instead.") }
}

private fun dayText(epochDay: Long): String =
    java.time.LocalDate.ofEpochDay(epochDay).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.ENGLISH))

/**
 * The membership page. [onChanged] is called after a code is activated or removed, so the parent can re-read the tier.
 */
@Composable
fun MembershipScreen(onContact: () -> Unit, onOpenGuide: () -> Unit = {}, onChanged: () -> Unit = {}) {
    val ctx = LocalContext.current
    val store = remember { EntitlementStore(ctx) }
    var refresh by remember { mutableIntStateOf(0) }
    val member = remember(refresh) { store.current() }
    val tier = if (member != null) Tier.MEMBER else Tier.EXPLORER
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var msgGood by remember { mutableStateOf(false) }

    fun activate(text: String) {
        val r = store.activate(text)
        msg = r.message; msgGood = r is Entitlement.Result.Valid
        if (msgGood) { code = ""; refresh++; onChanged() }
    }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            // Member-card style header.
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(HeroGradient)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("XPLORE", color = Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                    TierBadge(tier)
                }
                Text(
                    if (member != null) member.payload.name else "Explorer",
                    color = GoldBright, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, fontFamily = androidx.compose.ui.text.font.FontFamily.Serif, // parent: swap to Brand.Display once merged
                )
                Text(
                    when {
                        member == null -> "Free for everyone. Safety tools are always free."
                        member.payload.neverExpires -> "Member. No expiry date."
                        else -> "Member until ${dayText(member.payload.exp)}"
                    },
                    color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item {
            AppCard(title = "What you get") {
                Text("Explorer (free)", color = Gold, fontWeight = FontWeight.SemiBold)
                Membership.freeFeatures.forEach { PlanLine(it.title, true) }
                Text("Member adds", color = Gold, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                Membership.memberFeatures.forEach { PlanLine(it.title, tier == Tier.MEMBER) }
                HintText("SOS, emergency numbers and Take me back are free for everyone, always.")
            }
        }

        if (member == null) {
            item {
                AppCard(title = "Activate my code") {
                    HintText("XPLORE gives clients an activation code. It is checked on this phone. No account and no internet needed.")
                    OutlinedTextField(code, { code = it; msg = null }, label = { Text("Paste your code") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = {
                            val t = readClipboard(ctx)
                            if (t.isNullOrBlank()) { msg = "Nothing to paste yet. Copy your code first."; msgGood = false } else code = t.trim()
                        }) { Text("Paste") }
                        OutlinedButton(onClick = { scanCode(ctx, { activate(it) }, { msg = it; msgGood = false }) }) { Text("Scan QR") }
                    }
                    GoldButton("Activate", { if (code.isBlank()) { msg = "Please paste or scan your code first."; msgGood = false } else activate(code) })
                    msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (msgGood) Gold else MaterialTheme.colorScheme.error) }
                }
            }
        }

        item {
            AppCard(title = "Become an XPLORE client") {
                HintText("XPLORE clients get full membership, and our concierge looks after the rest of your journey.")
                GoldButton("Talk to XPLORE", onContact)
                TextButton(onClick = onOpenGuide) { Text("See the guide to sanctuaries and seasons", color = Gold) }
            }
        }

        item {
            AppCard(title = "Subscribe") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = {}, enabled = false, modifier = Modifier.weight(1f)) { Text("Subscribe") }
                }
                HintText("Paid subscriptions open when the app is published in the Play Store.")
            }
        }

        if (member != null) {
            item {
                AppCard(title = "Your activation") {
                    HintText("Removing it puts this phone back to Explorer. Your data stays. You can activate the same code again while it is valid.")
                    OutlinedButton(onClick = { store.clear(); refresh++; msg = null; onChanged() }, border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)) {
                        Text("Remove activation", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        item { Box(Modifier.padding(bottom = 12.dp)) }
    }
}

@Composable
private fun PlanLine(text: String, on: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.Lock, null, tint = if (on) Gold else Color(0xFF6B6B72), modifier = Modifier.padding(vertical = 2.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
