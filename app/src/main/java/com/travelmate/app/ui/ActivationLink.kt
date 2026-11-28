package com.travelmate.app.ui

import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.travelmate.app.data.EntitlementStore
import com.travelmate.app.logic.Entitlement

/**
 * One-tap links sent by XPLORE: `travelbuddy://activate?code=XB1-...` (membership) and `travelbuddy://trip?code=XPT1-...` (a trip).
 * The link only carries the same signed code a client could paste by hand. Nothing happens until the person confirms.
 */
object DeepLink {
    enum class Kind { ACTIVATE, TRIP }
    data class Pending(val kind: Kind, val code: String)

    var pending by mutableStateOf<Pending?>(null)

    /** The plain-English result of a trip link, shown once in a dialog. */
    var tripNote by mutableStateOf<String?>(null)

    /** Reads a `travelbuddy://` link from an intent, if there is one. */
    fun take(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "travelbuddy") return
        val code = uri.getQueryParameter("code")?.trim().orEmpty()
        if (code.isEmpty() || code.length > 300_000) return
        pending = when (uri.host) {
            "activate" -> Pending(Kind.ACTIVATE, code)
            "trip" -> Pending(Kind.TRIP, code)
            else -> null
        }
    }

    /** What a membership link says, without changing anything. Null when the code is not genuine. */
    fun previewName(code: String): String? = (Entitlement.verify(code, todayEpochDay()) as? Entitlement.Result.Valid)?.payload?.name

    private fun todayEpochDay() = java.time.LocalDate.now().toEpochDay()
}

/** Asks before activating a membership from a link. Trip links are handled by the itinerary screen (see MainActivity). */
@Composable
fun ActivationLinkDialog(store: EntitlementStore, onChanged: () -> Unit) {
    val p = DeepLink.pending ?: return
    if (p.kind != DeepLink.Kind.ACTIVATE) return
    val name = DeepLink.previewName(p.code)
    if (name == null) {
        AlertDialog(
            onDismissRequest = { DeepLink.pending = null },
            title = { Text("This link did not work") },
            text = { Text("The code in this link is not genuine, or it has expired. Please ask XPLORE to send it again.") },
            confirmButton = { TextButton(onClick = { DeepLink.pending = null }) { Text("OK") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { DeepLink.pending = null },
        title = { Text("Activate XPLORE Member?") },
        text = { Text("This code was made for $name. It unlocks all Member benefits on this phone.") },
        confirmButton = {
            TextButton(onClick = { store.activate(p.code); DeepLink.pending = null; onChanged() }) { Text("Activate") }
        },
        dismissButton = { TextButton(onClick = { DeepLink.pending = null }) { Text("Not now") } },
    )
}
