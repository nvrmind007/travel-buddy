package com.travelmate.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.travelmate.app.ui.theme.AppCard
import com.travelmate.app.ui.theme.PageIcons
import com.travelmate.app.ui.theme.ScreenHeader

data class MoreItem(val sub: String, val title: String, val hint: String, val icon: ImageVector)

/** What is under the More tab, grouped by what you want to do, so nothing has to be hunted for in a long row of tabs. */
object MoreMenuData {
    val sections: List<Pair<String, List<MoreItem>>> get() = listOf(
        "XPLORE" to listOf(
            MoreItem("Inbox", "XPLORE inbox", "Trips, news and updates from XPLORE", Icons.Filled.Info),
            MoreItem("Account", "My account", "Sign in or create an account, verify email, delete account", Icons.Filled.WorkspacePremium),
            MoreItem("Itinerary", "My XPLORE trip", "Your day-by-day trip from XPLORE, with drivers and bookings", Icons.Filled.Luggage),
            MoreItem("Sanctuaries", "Sanctuaries", "XPLORE's handpicked destinations around the world", Icons.Filled.TravelExplore),
            MoreItem("Seasons", "Where to go this month", "The best places for every month", Icons.Filled.EventAvailable),
            MoreItem("Concierge", "Talk to your concierge", "WhatsApp, call or email the XPLORE founders", Icons.Filled.SupportAgent),
            MoreItem("DriverCard", "Driver name card", "A big card to hold up at the airport", Icons.Filled.Badge),
            MoreItem("PlanJourney", "Plan your journey", "Tell XPLORE your dream trip, we design it for you", Icons.Filled.TravelExplore),
            MoreItem("Consult", "Book a consultation", "A private hour with the founders", Icons.Filled.EventAvailable),
            MoreItem("Services", "Atelier services", "Villas, flights, visas, safaris and more", Icons.Filled.Diamond),
            MoreItem("Membership", "Membership", "Explorer or XPLORE Member: see and activate your benefits", Icons.Filled.WorkspacePremium),
            MoreItem("About", "About XPLORE", "Our story and founders", Icons.Filled.Info),
        ),
        "Papers and travel info" to listOf(
            MoreItem("Docs", "Documents", "Passport, visa, tickets, insurance and cards", PageIcons.Docs),
            MoreItem("Notes", "Notes", "Saved conversations, camera translations and your own notes", PageIcons.Chat),
            MoreItem("Languages", "Language packs", "Download languages so translation works offline", PageIcons.Languages),
            MoreItem("Essentials", "Country essentials", "Plugs, driving side, tipping, dialling", PageIcons.Essentials),
            MoreItem("Time", "Time and calls", "Home time, other cities, jet lag", PageIcons.Time),
            MoreItem("Intel", "Destination facts", "Holidays and local facts, with their source", PageIcons.Intel),
            MoreItem("Travels", "My travels", "Days abroad and Schengen days", PageIcons.Travels),
        ),
        "Safety" to listOf(
            MoreItem("SOS", "SOS", "Emergency numbers, medical card, tell someone", PageIcons.Sos),
            MoreItem("Safety", "Backup and security", "Backup, safety copies, PIN, emergency contacts", PageIcons.Safety),
            MoreItem("Vault", "Passwords", "Saved passwords, encrypted", PageIcons.Vault),
            MoreItem("Privacy", "Privacy and storage", "What is protected and what takes space", PageIcons.Privacy),
        ),
        "App" to listOf(
            MoreItem("Settings", "AI settings", "Your own AI key, if you want the AI guide", PageIcons.Settings),
        ),
    )

    /** Every page that lives under More. */
    /** Pages reached from somewhere else (your name on Home, the Group page), not listed in the menu. */
    private val unlisted = mapOf("MyDetails" to "My details")
    val subs: Set<String> get() = sections.flatMap { it.second }.map { it.sub }.toSet() + unlisted.keys

    fun title(sub: String): String = sections.flatMap { it.second }.firstOrNull { it.sub == sub }?.title ?: unlisted[sub] ?: sub
}

@Composable
fun MoreMenuScreen(onOpen: (String, String) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { ScreenHeader("More", "Money, papers, safety and settings", Icons.Filled.Apps) }
        MoreMenuData.sections.forEach { (title, items) ->
            item(key = "more-$title") {
                AppCard(title = title) {
                    items.forEach { it ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpen("More", it.sub) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(it.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                            Column(Modifier.weight(1f)) {
                                Text(it.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(it.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item { com.travelmate.app.ui.theme.BrandFooter() }
    }
}
