package com.travelmate.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.travelmate.app.logic.CurrencyLogic
import com.travelmate.app.money.RateStore
import kotlinx.coroutines.launch

@Composable
fun CurrencyScreen(store: RateStore, country: String?) {
    val scope = rememberCoroutineScope()
    var rates by remember { mutableStateOf(store.rates()) }
    var home by remember { mutableStateOf(store.homeCurrency) }
    var local by remember { mutableStateOf(CurrencyLogic.currencyOf(country) ?: "USD") }
    var amount by remember { mutableStateOf("1000") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val value = CurrencyLogic.parseAmount(amount)
    val forward = value?.let { CurrencyLogic.convert(it, local, home, rates) }
    val back = value?.let { CurrencyLogic.convert(it, home, local, rates) }
    val age = store.ageDays()

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val fresh = com.travelmate.app.logic.RateTrend.freshness(age, true)
            com.travelmate.app.ui.theme.ScreenHeader(
                "Currency",
                if (rates.isEmpty()) "No rates saved yet" else com.travelmate.app.logic.RateTrend.badge(fresh, age) + (if (age == 0L) " (saved today)" else ""),
                com.travelmate.app.ui.theme.PageIcons.Currency,
            )
        }
        item {
            com.travelmate.app.ui.theme.AppCard(title = "Rates") {
                if (rates.isEmpty()) Text("Tap Update rates once while online. After that it works offline.", style = MaterialTheme.typography.bodyMedium)
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch { status = store.refresh(); rates = store.rates(); busy = false }
                }) { Text(if (busy) "Updating…" else "Update rates") }
                if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
            }
        }

        item {
            com.travelmate.app.ui.theme.AppCard(title = "Convert") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(local, { local = it.uppercase().filter(Char::isLetter).take(3) }, label = { Text("Local") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(home, { home = it.uppercase().filter(Char::isLetter).take(3); if (CurrencyLogic.isCode(home)) store.homeCurrency = home },
                        label = { Text("Home") }, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount in $local") }, modifier = Modifier.fillMaxWidth())
                when {
                    rates.isEmpty() -> {}
                    value == null -> Text("Enter a number.")
                    forward == null || back == null -> Text("Currency code not found. Use 3 letters like USD, INR, VND.")
                    else -> {
                        Text("${CurrencyLogic.format(value, local)} $local = ${CurrencyLogic.format(forward, home)} $home", style = MaterialTheme.typography.titleMedium)
                        Text("${CurrencyLogic.format(value, home)} $home = ${CurrencyLogic.format(back, local)} $local", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }

        if (rates.isNotEmpty()) item {
            var favs by remember { mutableStateOf(store.favourites) }
            val hist = remember(favs, rates) { store.history() }
            val pairNow = com.travelmate.app.logic.RateTrend.Pair(local, home)
            com.travelmate.app.ui.theme.AppCard(title = "Saved pairs") {
                if (CurrencyLogic.isCode(local) && CurrencyLogic.isCode(home) && local != home && pairNow !in favs)
                    androidx.compose.material3.OutlinedButton(onClick = { favs = com.travelmate.app.logic.RateTrend.add(favs, pairNow); store.favourites = favs }) { Text("Save $local to $home") }
                if (favs.isEmpty()) Text("Save the pairs you use most to see them here with how they moved.", style = MaterialTheme.typography.bodySmall)
                favs.forEach { p ->
                    val one = CurrencyLogic.convert(1.0, p.from, p.to, rates)
                    // tiny values (like dong to dollars) are shown for 10, 100, 1,000... units so they stay readable
                    val unit = com.travelmate.app.logic.RateTrend.unitFor(one)
                    val now1 = one?.times(unit)
                    val change = com.travelmate.app.logic.RateTrend.changePercent(com.travelmate.app.logic.RateTrend.series(hist, p.from, p.to))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                            Text("${CurrencyLogic.format(unit, p.from)} ${p.from} = ${now1?.let { CurrencyLogic.format(it, p.to) } ?: "?"} ${p.to}", style = MaterialTheme.typography.titleSmall)
                            Text(com.travelmate.app.logic.RateTrend.describeChange(change), style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.material3.TextButton(onClick = { local = p.from; home = p.to }) { Text("Use") }
                        androidx.compose.material3.TextButton(onClick = { favs = favs - p; store.favourites = favs }) { Text("Remove") }
                    }
                }
            }
        }

        if (local == home) item {
            com.travelmate.app.ui.theme.HintText("Both currencies are $home, so nothing is converted. To see prices in your own money, save your home country on the Home screen (tap Set home), or change the Home box above.")
        }
        if (rates.isNotEmpty() && CurrencyLogic.isCode(local) && CurrencyLogic.isCode(home)) item {
            com.travelmate.app.ui.theme.AppCard(title = "Quick prices ($local to $home)") {
                listOf(1.0, 10.0, 100.0, 1_000.0, 10_000.0, 100_000.0).forEach { n ->
                    val v = CurrencyLogic.convert(n, local, home, rates)
                    if (v != null) Text("${CurrencyLogic.format(n, local)} $local  =  ${CurrencyLogic.format(v, home)} $home", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (rates.isNotEmpty() && CurrencyLogic.isCode(local) && CurrencyLogic.isCode(home) && local != home) item {
            var cardFx by remember { mutableStateOf("3") }
            var atmFlat by remember { mutableStateOf("0") }
            var atmFx by remember { mutableStateOf("3") }
            var desk by remember { mutableStateOf("6") }
            com.travelmate.app.ui.theme.AppCard(title = "Card, ATM or exchange desk?") {
                Text("Enter the amount above, then your own fees. The numbers below are examples; check your bank's.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(cardFx, { cardFx = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Card fee %") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(atmFx, { atmFx = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("ATM bank fee %") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(atmFlat, { atmFlat = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("ATM flat fee ($local)") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(desk, { desk = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Desk margin %") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                val opts = value?.let {
                    com.travelmate.app.logic.PaymentCompare.compare(it, local, home, rates, cardFx.toDoubleOrNull() ?: 0.0, atmFlat.toDoubleOrNull() ?: 0.0, atmFx.toDoubleOrNull() ?: 0.0, desk.toDoubleOrNull() ?: 0.0)
                }
                if (opts == null) Text("Type an amount to compare.", style = MaterialTheme.typography.bodyMedium)
                else opts.forEachIndexed { i, o ->
                    Text("${if (i == 0) "Cheapest: " else ""}${o.name}: ${CurrencyLogic.format(o.totalHome, home)} $home (extra ${CurrencyLogic.format(o.extraHome, home)})", style = MaterialTheme.typography.titleSmall)
                    Text(o.note, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item { com.travelmate.app.ui.theme.HintText(RateStore.CREDIT) }
    }
}
