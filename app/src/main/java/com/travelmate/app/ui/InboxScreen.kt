package com.travelmate.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.travelmate.app.BuildConfig
import androidx.compose.runtime.collectAsState
import com.travelmate.app.cloud.AccountManager
import com.travelmate.app.cloud.CloudSync
import com.travelmate.app.data.AppDb
import com.travelmate.app.data.CloudKeys
import com.travelmate.app.data.InboxItem
import com.travelmate.app.logic.CloudCrypto
import com.travelmate.app.logic.CloudLogic
import com.travelmate.app.logic.TripCheck
import com.travelmate.app.ui.theme.AppCard
import com.travelmate.app.ui.theme.HintText
import com.travelmate.app.ui.theme.ScreenHeader
import com.travelmate.app.ui.theme.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val Gold = Color(0xFFD8B768)
private val Ink = Color(0xFF1A1405)

/**
 * XPLORE Inbox: connect switch, trips sent by XPLORE (end-to-end locked), messages, announcements, update notice, last sync.
 * Works offline from the cached lists. Parent: show it from More (and when the app is opened with intent extra open="inbox").
 */
@Composable
fun InboxScreen(db: AppDb, isMember: Boolean, onOpenItinerary: () -> Unit, onUpgrade: () -> Unit, onAccount: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cloud = remember { CloudSync.get(ctx) }
    val store = cloud.store
    val account by remember { AccountManager.get(ctx).state }.collectAsState()
    // sync runs only for a signed-in, verified account
    val consent = account.signedIn && account.verified && cloud.available
    var items by remember { mutableStateOf(store.items) }
    var broadcasts by remember { mutableStateOf(store.broadcasts) }
    var cfg by remember { mutableStateOf(store.appConfig) }
    var lastSync by remember { mutableStateOf(store.lastSync) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val added = remember { mutableStateOf(setOf<String>()) }

    fun reload() {
        items = store.items; broadcasts = store.broadcasts; cfg = store.appConfig; lastSync = store.lastSync
    }

    fun sync() {
        if (busy) return
        scope.launch {
            busy = true
            val r = cloud.syncNow()
            reload()
            status = if (r.ok) "" else r.message
            busy = false
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { /* notifications are optional */ }

    LaunchedEffect(consent) {
        if (consent) {
            if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            sync()
        }
    }

    val iso = remember { TripState(ctx).homeCountry.ifBlank { Locale.getDefault().country } }
    val now = System.currentTimeMillis()
    val news = remember(broadcasts, isMember) { CloudLogic.visibleBroadcasts(broadcasts, isMember, iso, now) }
    val newItems = items.filter { it.status == "new" && CloudLogic.itemLive(it.expiresAt, now) }
    val installed = BuildConfig.VERSION_CODE
    val mustUpdate = CloudLogic.updateRequired(installed, cfg)
    val canUpdate = CloudLogic.updateAvailable(installed, cfg)

    LazyColumn(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("XPLORE Inbox", "Trips, news and updates from XPLORE") }

        if (mustUpdate) item {
            AppCard(accent = Color(0xFF4A1A1A)) {
                Text("Please update the app", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text("This version is too old to keep working properly. Please install the new one.", color = Color.White)
                UpdateButton(ctx, cfg)
            }
        }

        // 1. account
        item {
            AppCard(title = "Your XPLORE account") {
                Text(
                    "Get trips, news and updates from XPLORE. Only your account, your phone's public key and notification address are sent; " +
                        "trips arrive locked and only this phone can open them. Signing out switches it all off.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                when {
                    !cloud.available -> HintText("XPLORE Cloud is not switched on in this version of the app yet. Everything else works as normal.")
                    !account.signedIn -> Button(onClick = onAccount, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Create free account or sign in") }
                    !account.verified -> {
                        Text("Please verify your email (${account.email}) to receive trips and news.", fontWeight = FontWeight.SemiBold)
                        Button(onClick = onAccount, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Verify email") }
                    }
                    else -> Text("Signed in as ${account.name.ifBlank { account.email }}", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (status.isNotBlank()) item { HintText(status) }

        if (canUpdate && !mustUpdate) item {
            AppCard(title = "Update available") {
                Text("Version ${cfg?.latestVersionName?.ifBlank { null } ?: cfg?.latestVersionCode}", fontWeight = FontWeight.SemiBold)
                cfg?.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                UpdateButton(ctx, cfg)
            }
        }

        // 2. items from XPLORE (members only)
        if (!isMember) {
            item {
                AppCard(title = "Trips from XPLORE") {
                    Text("Trips sent by XPLORE are for Members.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onUpgrade) { Text("See Membership") }
                }
            }
        } else if (consent) {
            if (newItems.isNotEmpty()) item { SectionTitle("From XPLORE") }
            items(newItems, key = { it.id }) { entry ->
                InboxItemCard(ctx, db, cloud, entry, isMember, added.value, onAdded = { added.value = added.value + entry.id; reload() }, onChanged = { reload() }, onOpenItinerary = onOpenItinerary)
            }
            if (newItems.isEmpty()) item { HintText("Nothing new from XPLORE right now.") }
        }

        // 3. announcements
        if (consent && news.isNotEmpty()) {
            item { SectionTitle("News") }
            items(news, key = { "b" + it.id }) { b ->
                AppCard(title = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(b.createdAt))) {
                    Text(b.title, fontWeight = FontWeight.SemiBold)
                    if (b.body.isNotBlank()) Text(b.body, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // 4. sync line
        if (consent) item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HintText(
                    if (lastSync > 0) "Last synced ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastSync))}"
                    else "Not synced yet",
                    Modifier.weight(1f),
                )
                Button(onClick = { sync() }, enabled = !busy && cloud.available, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) {
                    Text(if (busy) "Syncing..." else "Sync now")
                }
            }
        }
    }
}

@Composable
private fun UpdateButton(ctx: Context, cfg: CloudLogic.AppConfig?) {
    val url = cfg?.apkUrl?.let { CloudLogic.safeUrl(it) }
    if (url != null) Button(
        onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink),
    ) { Text("Download the update") }
    else HintText("Ask XPLORE for the new version.")
}

@Composable
private fun InboxItemCard(
    ctx: Context, db: AppDb, cloud: CloudSync, item: InboxItem, isMember: Boolean, added: Set<String>,
    onAdded: () -> Unit, onChanged: () -> Unit, onOpenItinerary: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val done = item.id in added

    // MESSAGE items are read on the phone as soon as they are shown
    val body by remember(item.id) {
        mutableStateOf(
            if (item.kind != "MESSAGE") "" else {
                val plain = runCatching { CloudCrypto.decryptToString(item.cipher, CloudKeys.keyPair(ctx).private) }.getOrNull()
                if (plain == null) "This message could not be opened on this phone." else messageText(plain)
            },
        )
    }

    AppCard(title = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(item.createdAt))) {
        when (item.kind) {
            "TRIP" -> Text("XPLORE sent you a trip: ${item.title}", fontWeight = FontWeight.SemiBold)
            "MESSAGE" -> { Text(item.title.ifBlank { "Message from XPLORE" }, fontWeight = FontWeight.SemiBold); Text(body, style = MaterialTheme.typography.bodyMedium) }
            else -> { Text(item.title.ifBlank { "Document from XPLORE" }, fontWeight = FontWeight.SemiBold); HintText("Documents from XPLORE will open in a later version of the app.") }
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodyMedium, color = if (done) Gold else MaterialTheme.colorScheme.onSurface)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (done) {
                Button(onClick = onOpenItinerary, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Open my trip") }
            } else if (item.kind == "TRIP") {
                Button(enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink), onClick = {
                    scope.launch {
                        busy = true
                        message = acceptTrip(ctx, db, cloud, item, isMember).also { if (it == "Trip added") onAdded() }
                        busy = false
                    }
                }) { Text("Accept") }
                OutlinedButton(enabled = !busy, onClick = { scope.launch { busy = true; cloud.setItemStatus(item.id, "dismissed"); onChanged(); busy = false } }) { Text("Not now") }
            } else {
                OutlinedButton(enabled = !busy, onClick = { scope.launch { busy = true; cloud.setItemStatus(item.id, "dismissed"); onChanged(); busy = false } }) { Text("Dismiss") }
            }
        }
    }
}

/** Opens the locked trip with this phone's private key, checks the XPLORE signature, saves it. Plain-English result; "Trip added" on success. */
private suspend fun acceptTrip(ctx: Context, db: AppDb, cloud: CloudSync, item: InboxItem, isMember: Boolean): String {
    if (!isMember) return "Trips from XPLORE are for Members."
    val plain = withContext(Dispatchers.Default) { runCatching { CloudCrypto.decryptToString(item.cipher, CloudKeys.keyPair(ctx).private) }.getOrNull() }
        ?: return "This trip could not be opened on this phone. Please ask XPLORE to send it again."
    val check = handleIncomingTripText(plain)
    if (check !is TripCheck.Verified) return check.message
    val result = importTripText(ctx, db, plain, isMember)
    val ok = result.isNotBlank() && !result.startsWith("Sorry") && !result.contains("could not", ignoreCase = true)
    if (!ok) return result
    cloud.setItemStatus(item.id, "accepted")
    return "Trip added"
}

/** A message plain text may be JSON {"title","body"} or plain text. */
internal fun messageText(plain: String): String = try {
    val j = JSONObject(plain)
    j.optString("body").ifBlank { j.optString("text") }.ifBlank { j.optString("title") }
} catch (e: Exception) { plain }
