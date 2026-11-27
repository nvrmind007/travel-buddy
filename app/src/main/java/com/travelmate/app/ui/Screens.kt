package com.travelmate.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.travelmate.app.data.Event
import com.travelmate.app.data.EventDao
import com.travelmate.app.data.Expense
import com.travelmate.app.data.ExpenseDao
import com.travelmate.app.data.VaultDao
import com.travelmate.app.data.VaultItem
import com.travelmate.app.logic.Splitter
import java.text.DateFormat
import java.util.Date
import androidx.compose.material.icons.filled.Mic
import kotlinx.coroutines.launch

@Composable
fun ExpensesScreen(
    dao: ExpenseDao,
    approx: (Long, String) -> String? = { _, _ -> null },
    defaultCurrency: String = "USD",
    rates: Map<String, Double> = emptyMap(),
    home: String = "USD",
) {
    val items by dao.all().collectAsState(initial = emptyList())
    var payment by remember { mutableStateOf("") }
    val tripCtx = androidx.compose.ui.platform.LocalContext.current
    val tripState = remember { TripState(tripCtx) }
    var allowText by remember { mutableStateOf(tripState.allowance) }
    var showAllow by remember { mutableStateOf(false) }
    var dailyIn by remember { mutableStateOf(com.travelmate.app.logic.Allowance.decode(allowText).dailyHome.takeIf { it > 0 }?.let { Splitter.format(Math.round(it * 100)) } ?: "") }
    var foodIn by remember { mutableStateOf(com.travelmate.app.logic.Allowance.decode(allowText).caps[com.travelmate.app.logic.Cat.FOOD]?.let { Splitter.format(Math.round(it * 100)) } ?: "") }
    var transIn by remember { mutableStateOf(com.travelmate.app.logic.Allowance.decode(allowText).caps[com.travelmate.app.logic.Cat.TRANSPORT]?.let { Splitter.format(Math.round(it * 100)) } ?: "") }
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(defaultCurrency) }
    var paidBy by remember { mutableStateOf("Me") }
    var people by remember { mutableStateOf("Me") }
    var business by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var heard by remember { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var scanning by remember { mutableStateOf(false) }

    // Scan a receipt: the total, shop name and currency are read on the phone, and the photo is deleted straight away.
    fun scan(uri: android.net.Uri, cleanup: java.io.File?) {
        scanning = true; heard = "Reading the receipt…"; error = ""
        scope.launch {
            try {
                val blocks = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.travelmate.app.ocr.Ocr.read(ctx, uri, com.travelmate.app.ocr.Ocr.Script.LATIN) }
                val r = com.travelmate.app.logic.ReceiptParser.parse(blocks)
                if (r.total == null) heard = "Could not find a total on that photo. Try again, or type it in."
                else {
                    amount = r.total
                    if (title.isBlank()) r.merchant?.let { title = it }
                    r.currency?.let { currency = it }
                    heard = "Receipt read: total ${r.total}${r.currency?.let { " $it" } ?: ""}. Check it, then tap Save."
                }
            } catch (e: Exception) { heard = "Could not read that photo (${e.javaClass.simpleName})." }
            finally { cleanup?.delete(); scanning = false }
        }
    }
    var pendingShot by remember { mutableStateOf<java.io.File?>(null) }
    val takeShot = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingShot; pendingShot = null
        if (ok && f != null) scan(androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f), f) else f?.delete()
    }
    val pickShot = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) scan(uri, null) }

    // Say it instead of typing it: "lunch 500 dong split with Raj". The form is filled in and you check it.
    val voice = rememberVoiceInput(
        prompt = "Say what you spent",
        onResult = { text ->
            val d = com.travelmate.app.logic.VoiceParser.parse(text, currency)
            if (d == null) { heard = "Heard: \"$text\". Say an amount too, like \"lunch 500 dong\"."; error = "" }
            else {
                title = d.title; amount = Splitter.format(d.amountMinor); currency = d.currency
                paidBy = d.paidBy; people = d.people.joinToString(", ")
                heard = "Heard: \"$text\". Check the details, then tap Save."; error = ""
            }
        },
        onError = { error = it },
    )

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            com.travelmate.app.ui.theme.ScreenHeader("Expenses", "Add what you spend, split it, see where it goes", com.travelmate.app.ui.theme.PageIcons.Expenses, trailing = {
                androidx.compose.material3.FilledTonalButton(onClick = voice) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Mic, null)
                    Text("  Speak it")
                }
            })
        }
        item {
          com.travelmate.app.ui.theme.AppCard(title = "Add expense") {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled = !scanning, onClick = {
                    val dir = java.io.File(ctx.cacheDir, "camera").apply { mkdirs() }
                    val f = java.io.File.createTempFile("receipt", ".jpg", dir); pendingShot = f
                    takeShot.launchExternal(androidx.core.content.FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f))
                }) { Text("Scan receipt") }
                TextButton(enabled = !scanning, onClick = { pickShot.launchExternal(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("From a photo") }
            }
            if (heard.isNotEmpty()) Text(heard, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(title, { title = it }, label = { Text("What for") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount") }, modifier = Modifier.weight(1f))
                OutlinedTextField(currency, { currency = it.uppercase().take(3) }, label = { Text("Cur") }, modifier = Modifier.weight(0.6f))
            }
            OutlinedTextField(paidBy, { paidBy = it }, label = { Text("Paid by") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(people, { people = it }, label = { Text("Shared by (comma separated)") }, modifier = Modifier.fillMaxWidth())
            LabeledCheck(business, { business = it }, "Business expense")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Paid with", style = MaterialTheme.typography.bodySmall)
                listOf("Cash", "Card").forEach { p ->
                    androidx.compose.material3.FilterChip(selected = payment == p, onClick = { payment = if (payment == p) "" else p }, label = { Text(p) })
                }
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = {
                val minor = Splitter.parseMinor(amount)
                when {
                    title.isBlank() -> error = "Enter what it was for"
                    minor == null -> error = "Enter a valid amount, like 12.50"
                    currency.length != 3 -> error = "Currency is 3 letters, like USD"
                    Splitter.names(people).isEmpty() -> error = "Add at least one person"
                    else -> {
                        error = ""
                        // copy the form now: it is cleared right below, before the saving coroutine runs
                        val saved = Expense(title = title.trim(), amountMinor = minor, currency = currency,
                            category = com.travelmate.app.logic.Insights.categorize(title).label, paidBy = paidBy.trim().ifEmpty { "Me" },
                            participants = people, dateMillis = System.currentTimeMillis(), business = business, payment = payment,
                            homeMinor = com.travelmate.app.logic.Insights.freeze(minor, currency, home, rates), homeCurrency = home)
                        scope.launch { dao.insert(saved) }
                        title = ""; amount = ""
                    }
                }
            }) { Text("Save") }
          }
        }
        item {
            val ins = com.travelmate.app.logic.Insights
            val settings = com.travelmate.app.logic.Allowance.decode(allowText)
            val today = java.time.LocalDate.now()
            val days = ins.byDay(items, home, rates).take(7)
            val people = ins.perPerson(items, home, rates)
            fun money(v: Double) = com.travelmate.app.logic.CurrencyLogic.format(v, home) + " " + home
          com.travelmate.app.ui.theme.AppCard(title = "Spending") {
            if (settings.enabled) {
                val st = com.travelmate.app.logic.Allowance.status(settings, items, today, home, rates)
                Text(
                    if (settings.dailyHome > 0) (if (st.overDaily) "Today: ${money(st.spent)}, over the daily allowance by ${money(-st.left)}" else "Today: ${money(st.spent)}, ${money(st.left)} left of ${money(settings.dailyHome)}")
                    else "Today: ${money(st.spent)}",
                    color = if (st.over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                st.overCaps.forEach { (c, v, cap) -> Text("${c.label} is over its limit: ${money(v)} of ${money(cap)}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            TextButton(onClick = { showAllow = !showAllow }) { Text(if (settings.enabled) "Change daily allowance" else "Set a daily allowance (per-diem)") }
            if (showAllow) {
                Text("In $home. Leave a box empty for no limit.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(dailyIn, { dailyIn = it }, label = { Text("Per day") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(foodIn, { foodIn = it }, label = { Text("Food per day") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(transIn, { transIn = it }, label = { Text("Transport per day") }, modifier = Modifier.weight(1f))
                }
                Button(onClick = {
                    fun d(s: String) = Splitter.parseMinor(s)?.let { it / 100.0 } ?: 0.0
                    val caps = linkedMapOf<com.travelmate.app.logic.Cat, Double>()
                    d(foodIn).takeIf { it > 0 }?.let { caps[com.travelmate.app.logic.Cat.FOOD] = it }
                    d(transIn).takeIf { it > 0 }?.let { caps[com.travelmate.app.logic.Cat.TRANSPORT] = it }
                    allowText = com.travelmate.app.logic.Allowance.encode(com.travelmate.app.logic.AllowanceSettings(d(dailyIn), caps))
                    tripState.allowance = allowText; showAllow = false
                }) { Text("Save allowance") }
            }
            if (days.isNotEmpty()) {
                Text("By day", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                days.forEach { (d, v) -> Text("${d.dayOfMonth} ${d.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault())}: ${money(v)}", style = MaterialTheme.typography.bodySmall) }
            }
            if (people.size > 1) {
                Text("Each person's share", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                people.forEach { (n, v) -> Text("$n: ${money(v)}", style = MaterialTheme.typography.bodySmall) }
            }
          }
        }
        item {
          val transfers = Splitter.settle(items)
          com.travelmate.app.ui.theme.AppCard(title = "Who pays whom") {
            if (transfers.isEmpty()) Text("Everyone is even.")
            transfers.forEach { t ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("${t.from} pays ${t.to}  ${Splitter.format(t.amountMinor)} ${t.currency}", Modifier.weight(1f))
                    // Records the repayment, so the debt is cleared and the list stays accurate. It is not counted as spending.
                    TextButton(onClick = {
                        scope.launch {
                            dao.insert(Expense(title = "${t.from} paid ${t.to} back", amountMinor = t.amountMinor, currency = t.currency,
                                category = com.travelmate.app.logic.Insights.SETTLEMENT, paidBy = t.from, participants = t.to,
                                dateMillis = System.currentTimeMillis(), business = false))
                        }
                    }) { Text("Mark paid") }
                }
            }
          }
        }
        // ---- expense report for whoever reimburses you ----
        if (items.isNotEmpty()) item {
            var period by remember { mutableStateOf(com.travelmate.app.logic.ExpenseReport.Period.MONTH) }
            var businessOnly by remember { mutableStateOf(true) }
            var reportMsg by remember { mutableStateOf("") }
            val nowMs = System.currentTimeMillis()
            val rep = remember(items, period, businessOnly, home) {
                com.travelmate.app.logic.ExpenseReport.build(items, com.travelmate.app.logic.ExpenseReport.start(period, nowMs), nowMs + 86_400_000L, businessOnly, home)
            }
            // how many expenses the period holds in all, so an empty "business only" report can say why it is empty
            val everyKind = remember(items, period, home) {
                com.travelmate.app.logic.ExpenseReport.build(items, com.travelmate.app.logic.ExpenseReport.start(period, nowMs), nowMs + 86_400_000L, false, home).lines.size
            }
            com.travelmate.app.ui.theme.AppCard(title = "Expense report") {
                com.travelmate.app.ui.theme.HintText("A tidy list for your employer or accountant, with totals in $home. Share it as a PDF or a spreadsheet file.")
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(com.travelmate.app.logic.ExpenseReport.Period.entries.toList(), key = { "rp-${it.name}" }) { p ->
                        androidx.compose.material3.FilterChip(selected = period == p, onClick = { period = p }, label = { Text(p.label) })
                    }
                }
                LabeledCheck(businessOnly, { businessOnly = it }, "Business expenses only")
                Text(
                    "${rep.lines.size} expense${if (rep.lines.size == 1) "" else "s"} · total ${Splitter.format(rep.totalHomeMinor)} $home" +
                        if (rep.notConverted.isNotEmpty()) " (plus ${rep.notConverted.entries.joinToString(", ") { "${Splitter.format(it.value)} ${it.key}" }} not converted)" else "",
                    style = MaterialTheme.typography.titleSmall,
                )
                if (rep.lines.isEmpty() && businessOnly && everyKind > 0)
                    Text("No expense in this period is marked \"Business expense\". Untick \"Business expenses only\" to include the $everyKind other${if (everyKind == 1) "" else "s"}, or tick \"Business expense\" when you add one.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                else if (rep.lines.isEmpty() && everyKind == 0) Text("Nothing was spent in this period.", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = rep.lines.isNotEmpty(), onClick = {
                        scope.launch {
                            reportMsg = runCatching {
                                val f = java.io.File(java.io.File(ctx.cacheDir, "reports").apply { mkdirs() }, "travelmate-expense-report.pdf")
                                val secs = com.travelmate.app.logic.ExpenseReport.sections(rep, period.label, businessOnly)
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { TripPdf.write(f, "Expense report", secs) }
                                ShareFile.file(ctx, f, "application/pdf", "TravelMate expense report") ?: ""
                            }.getOrElse { "Could not make the report: ${it.message ?: it.javaClass.simpleName}" }
                        }
                    }) { Text("Share PDF") }
                    androidx.compose.material3.FilledTonalButton(enabled = rep.lines.isNotEmpty(), onClick = {
                        reportMsg = ShareFile.text(ctx, "travelmate-expenses.csv", "text/csv", com.travelmate.app.logic.ExpenseReport.csv(rep), "TravelMate expenses") ?: ""
                    }) { Text("Share spreadsheet (CSV)") }
                }
                if (reportMsg.isNotEmpty()) Text(reportMsg, style = MaterialTheme.typography.bodySmall)
                com.travelmate.app.ui.theme.HintText("Receipt photos are not kept by TravelMate, so keep the paper receipts.")
            }
        }
        item { com.travelmate.app.ui.theme.SectionTitle("History") }
        if (items.isEmpty()) item { com.travelmate.app.ui.theme.HintText("Nothing spent yet.") }
        items(items, key = { it.id }) { e ->
            com.travelmate.app.ui.theme.AppCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${e.title}${if (e.business) "  [business]" else ""}${if (e.payment.isNotEmpty()) "  [${e.payment.lowercase()}]" else ""}", style = MaterialTheme.typography.titleSmall)
                        Text("${Splitter.format(e.amountMinor)} ${e.currency}" +
                            (approx(e.amountMinor, e.currency)?.let { "  (about $it)" } ?: "") + ", paid by ${e.paidBy}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { scope.launch { dao.delete(e) } }) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
fun ScheduleScreen(dao: EventDao) {
    val items by dao.all().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var hoursFromNow by remember { mutableStateOf("1") }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Add to schedule", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(title, { title = it }, label = { Text("What") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(hoursFromNow, { hoursFromNow = it }, label = { Text("In how many hours") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val h = hoursFromNow.toDoubleOrNull()
                if (title.isNotBlank() && h != null && h >= 0) {
                    scope.launch { dao.insert(Event(title = title.trim(), timeMillis = System.currentTimeMillis() + (h * 3_600_000).toLong())) }
                    title = ""
                }
            }) { Text("Save") }
            TextButton(onClick = { scope.launch { dao.deleteOlderThan(System.currentTimeMillis()) } }) { Text("Clear past items") }
        }
        items(items, key = { it.id }) { e ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.title)
                    Text(fmt.format(Date(e.timeMillis)), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { scope.launch { dao.delete(e) } }) { Text("Delete") }
            }
        }
    }
}

@Composable
fun VaultScreen(dao: VaultDao) {
    val items by dao.all().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(setOf<Long>()) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            com.travelmate.app.ui.theme.ScreenHeader("Passwords", "Saved passwords, encrypted on this phone", com.travelmate.app.ui.theme.PageIcons.Vault)
        }
        item {
            com.travelmate.app.ui.theme.AppCard(title = "Save a password") {
                OutlinedTextField(title, { title = it }, label = { Text("Site / app") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(user, { user = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(secret, { secret = it }, label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    if (title.isNotBlank() && secret.isNotEmpty()) {
                        scope.launch { dao.insert(VaultItem(title = title.trim(), username = user.trim(), secret = secret)) }
                        title = ""; user = ""; secret = ""
                    }
                }) { Text("Save") }
            }
        }
        if (items.isEmpty()) item { com.travelmate.app.ui.theme.HintText("No passwords saved yet.") }
        items(items, key = { it.id }) { v ->
            com.travelmate.app.ui.theme.AppCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(v.title, style = MaterialTheme.typography.titleSmall)
                        Text(v.username, style = MaterialTheme.typography.bodySmall)
                        Text(if (v.id in shown) v.secret else "••••••••")
                    }
                    TextButton(onClick = { shown = if (v.id in shown) shown - v.id else shown + v.id }) {
                        Text(if (v.id in shown) "Hide" else "Show")
                    }
                    val vctx = androidx.compose.ui.platform.LocalContext.current
                    TextButton(onClick = { ClipboardGuard.copySecret(vctx, v.title, v.secret) }) { Text("Copy") }
                    TextButton(onClick = { scope.launch { dao.delete(v) } }) { Text("Delete") }
                }
            }
        }
    }
}
