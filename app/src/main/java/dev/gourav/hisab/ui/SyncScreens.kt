package dev.gourav.hisab.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import dev.gourav.hisab.core.Match
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.core.toDay
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.ReviewItem
import dev.gourav.hisab.sync.SmsInbox
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val statementTypes = arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "application/pdf", "text/*", "application/csv", "application/octet-stream")

private class Reader(val messages: (Long?) -> Unit, val file: () -> Unit)

/** The permission, the file picker, and what to do when Android says no. */
@Composable
private fun rememberReader(vm: HisabViewModel, onReview: () -> Unit): Reader {
    val context = LocalContext.current
    var since by rememberSaveable { mutableStateOf<Long?>(null) }
    var blocked by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.readMessages(since, onReview) else blocked = true }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.openFile(it, onReview = onReview) } }
    if (blocked) AlertDialog(
        onDismissRequest = { blocked = false }, title = { Text("Android is blocking messages", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                Text("Hisab needs your permission to read bank messages. Newer Android versions switch this off for apps that don't come from the Play Store.")
                Text("1. Open Hisab's app info below.\n2. Tap the three dots at the top and choose \"Allow restricted settings\". Skip this if you don't see it.\n3. Tap Permissions, then SMS, then Allow.\n4. Come back and sync again.")
                Text("You can also import a statement, or copy a bank message and paste it here.")
            }
        },
        confirmButton = { TextButton({ blocked = false; context.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }) { Text("Open app info") } },
        dismissButton = { TextButton({ blocked = false }) { Text("Not now") } },
    )
    return remember(vm) {
        Reader({ from -> since = from; if (SmsInbox.allowed(context)) vm.readMessages(from, onReview) else permission.launch(Manifest.permission.READ_SMS) }, { picker.launch(statementTypes) })
    }
}

@Composable
fun Sync(vm: HisabViewModel, state: AppState, nav: NavHostController, onReview: () -> Unit) {
    val s = state.settings
    val c = LocalInk.current
    val today = LocalDate.now()
    val reader = rememberReader(vm, onReview)
    var pasting by rememberSaveable { mutableStateOf(false) }
    var ranging by remember { mutableStateOf(false) }
    val ranges = listOf(7 to "The last week", 30 to "The last month", 90 to "The last 3 months", 180 to "The last 6 months", 365 to "The last year", 36_500 to "Everything")

    Page("Sync", { nav.popBackStack(); Unit }, actions = { TextButton({ nav.navigate("settings/sync") }) { Text("Settings") } }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Column(Modifier.padding(horizontal = Edge, vertical = 10.dp)) {
                    val days = if (s.lastSync == 0L) -1 else ChronoUnit.DAYS.between(s.lastSync.toDay(), today)
                    Text(if (days < 0) "Not synced yet" else "Synced ${ago(days)}", style = MaterialTheme.typography.displaySmall)
                    val latest = state.txs.firstOrNull { it.source == Source.SMS || it.source == Source.FILE }
                    Text(if (latest == null) "Start with your messages, or bring in a statement." else "The latest transaction read is from ${friendlyDay(latest.date.toDay(), today).replaceFirstChar { it.lowercase() }.let { d -> if (d == "today" || d == "yesterday") d else friendlyDay(latest.date.toDay(), today) }}.", style = MaterialTheme.typography.bodyLarge, color = c.soft)
                    Spacer(Modifier.height(18.dp))
                    Button({ reader.messages(null) }, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp)) { Text(if (s.lastSmsSync == 0L) "Read the last 3 months of messages" else "Read new messages") }
                }
            }
            item {
                Line("Choose how far back", subtitle = "Reads older messages. Nothing is added twice.", onClick = { ranging = true }, leading = { Dot(Icons.Outlined.Sms, c.accent) })
                Line("Import a statement", subtitle = "Excel, CSV or PDF, including locked PDFs", onClick = reader.file, leading = { Dot(Icons.Outlined.UploadFile, c.accent) })
                Line("Paste a bank message", subtitle = "Works without message permission", onClick = { pasting = true }, leading = { Dot(Icons.Outlined.ContentPaste, c.accent) })
            }
            if (state.logs.isNotEmpty()) item { Heading("Past syncs") }
            itemsIndexed(state.logs, key = { _, l -> l.id }) { i, log ->
                val time = Instant.ofEpochMilli(log.at).atZone(ZoneId.systemDefault())
                Line(
                    log.label, subtitle = "${friendlyDay(time.toLocalDate(), today)} at ${clock(time.hour * 60 + time.minute)}. " + if (log.undone) "Undone" else "${log.added} added, ${log.found - log.added} already here or left out",
                    trailing = if (!log.undone && log.added > 0 && i < 10) ({ TextButton({ vm.undo(log) }) { Text("Undo") } }) else null,
                )
            }
        }
    }
    if (ranging) ChoiceDialog<Int>("How far back?", null, ranges, { ranging = false }) { ranging = false; reader.messages(System.currentTimeMillis() - it * SmsInbox.DAY) }
    if (pasting) {
        var text by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            { pasting = false }, { TextButton({ pasting = false; vm.readPasted(text, onReview) }, enabled = text.isNotBlank()) { Text("Read it") } }, dismissButton = { TextButton({ pasting = false }) { Text("Cancel") } },
            title = { Text("Paste a bank message", style = MaterialTheme.typography.titleLarge) },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().height(180.dp), placeholder = { Text("Leave an empty line between messages to add several") }) },
        )
    }
}

@Composable
fun Welcome(vm: HisabViewModel, state: AppState, onReview: () -> Unit, done: () -> Unit) {
    val c = LocalInk.current
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun finish() {
        vm.settings { it.copy(onboarded = true) }
        done()
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    val reader = rememberReader(vm) { vm.settings { it.copy(onboarded = true) }; done(); onReview() }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Column(Modifier.padding(horizontal = Edge).padding(top = 56.dp, bottom = 20.dp)) {
            Text("Know what's left to spend.", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(12.dp))
            Text("Hisab turns your bank messages and statements into a clear record of your money. It has no internet access, so everything stays on this phone.", style = MaterialTheme.typography.bodyLarge, color = c.soft)
        }
        Heading("How do you want to start?")
        Line("Read my bank messages", subtitle = "Finds payments from the last 3 months. You check them before anything is saved.", tight = false, onClick = { reader.messages(null) }, leading = { Dot(Icons.Outlined.Sms, c.accent, 44.dp) })
        Line("Import a statement", subtitle = "Excel, CSV or PDF from your bank, or your own spreadsheet", tight = false, onClick = { reader.file() }, leading = { Dot(Icons.Outlined.UploadFile, c.accent, 44.dp) })
        Line("Start empty", subtitle = "Add things yourself. You can sync any time.", tight = false, onClick = { finish() }, leading = { Dot(Icons.Outlined.EditNote, c.accent, 44.dp) })
        Heading("Set it up your way")
        ChoiceLine("My month starts on", state.settings.monthStart, (1..28).map { it to if (it == 1) "The 1st" else "The ${ordinal(it)}" }, "Pick your payday to budget from salary to salary") { v -> vm.settings { it.copy(monthStart = v) } }
        CurrencyLine(vm, state)
    }
}

fun ordinal(n: Int) = "$n" + when { n in 11..13 -> "th"; n % 10 == 1 -> "st"; n % 10 == 2 -> "nd"; n % 10 == 3 -> "rd"; else -> "th" }

@Composable
fun Review(vm: HisabViewModel, state: AppState, done: () -> Unit) {
    val current by vm.session.collectAsStateWithLifecycle()
    // Keep showing the last content while the page closes.
    var last by remember { mutableStateOf(current) }
    if (current != null) last = current
    val s = last ?: return
    val c = LocalInk.current
    val money = LocalMoney.current
    val today = LocalDate.now()
    var picking by remember { mutableStateOf<Int?>(null) }
    var fixing by rememberSaveable { mutableStateOf(false) }
    var showOld by rememberSaveable { mutableStateOf(false) }
    val chosen = s.items.count { it.include }
    val fresh = s.items.withIndex().filter { it.value.verdict.match == Match.NEW }
    val maybe = s.items.withIndex().filter { it.value.verdict.match == Match.LIKELY_SAME }
    val saved = s.items.count { it.verdict.match == Match.SAVED }

    Page("Check before saving", done, actions = {
        if (s.opened != null && s.opened.pdf == null) TextButton({ fixing = true }) { Text("Columns") }
    }, bottom = {
        Column(Modifier.background(c.raised).navigationBarsPadding().padding(horizontal = Edge, vertical = 12.dp)) {
            Button({ vm.commit(s); done() }, Modifier.fillMaxWidth().height(52.dp), enabled = current != null && (chosen > 0 || s.items.isNotEmpty()), shape = RoundedCornerShape(12.dp)) { Text(if (chosen == 0) "Done, add nothing" else "Add ${count(chosen, "transaction")}") }
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
                    Text(s.label, style = MaterialTheme.typography.titleMedium)
                    val out = s.items.filter { it.include && it.candidate.type == TxType.EXPENSE }.sumOf { it.candidate.amount }
                    val inn = s.items.filter { it.include && it.candidate.type == TxType.INCOME }.sumOf { it.candidate.amount }
                    Text(listOfNotNull("${fresh.size} new", if (maybe.isNotEmpty()) "${maybe.size} probably here already" else null, if (saved > 0) "$saved saved before" else null, if (s.skippedRows > 0) "${count(s.skippedRows, "row")} without a payment" else null).joinToString(", ") + ".", style = MaterialTheme.typography.bodyLarge, color = c.soft)
                    if (chosen > 0) Text("${money.format(out)} spent and ${money.format(inn)} received.", style = MaterialTheme.typography.bodyLarge, color = c.soft)
                }
            }
            if (s.source == Source.FILE) item {
                ChoiceLine("Put these in", s.account, listOf<Pair<Long?, String>>(null to "The account named in the file") + state.accounts.filter { !it.archived }.map { it.id to it.name }) { vm.account(it) }
            }
            if (s.items.isEmpty()) item {
                Empty("No transactions found", "Hisab couldn't tell which columns hold the date and the amount.", if (s.opened?.pdf == null && s.opened != null) "Choose the columns" else null) { fixing = true }
            }
            if (fresh.isNotEmpty()) item {
                val all = fresh.all { it.value.include }
                Heading("New", action = if (all) "Untick all" else "Tick all") { vm.changeAll(!all) }
            }
            itemsIndexed(fresh, key = { _, x -> "n${x.index}" }) { _, x -> ReviewLine(x.value, state, today, { vm.change(x.index, x.value.copy(include = it)) }) { picking = x.index } }
            if (maybe.isNotEmpty()) item {
                Heading("Probably here already", action = if (showOld) "Hide" else "Show") { showOld = !showOld }
                Text("Same amount and nearly the same date as something saved from another source. Tick any that really are separate.", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium, color = c.soft)
            }
            if (showOld) itemsIndexed(maybe, key = { _, x -> "o${x.index}" }) { _, x -> ReviewLine(x.value, state, today, { vm.change(x.index, x.value.copy(include = it)) }) { picking = x.index } }
        }
    }
    picking?.let { i ->
        val item = s.items[i]
        val options = state.categories.filter { it.type == item.candidate.type && !it.archived }.map { it.id to it.name }
        if (options.isEmpty()) picking = null
        else ChoiceDialog("Category for ${item.merchant}", item.categoryId, options, { picking = null }) { id ->
            // The same shop appears many times in one import, so change them together.
            s.items.forEachIndexed { n, other -> if (n == i || other.merchant == item.merchant && other.candidate.type == item.candidate.type && item.merchant != "Payment" && item.merchant != "Money received") vm.change(n, other.copy(categoryId = id)) }
            picking = null
        }
    }
    if (fixing && s.opened != null) ColumnDialog(s, { fixing = false }) { sheet, map, us -> vm.columns(sheet, map, us) }
}

@Composable
private fun ReviewLine(item: ReviewItem, state: AppState, today: LocalDate, onTick: (Boolean) -> Unit, onCategory: () -> Unit) {
    val c = LocalInk.current
    val k = item.candidate
    val category = state.categoryById[item.categoryId]
    Line(
        item.merchant, subtitle = "${shortDay(k.date.toDay(), today)}, ${if (k.type == TxType.TRANSFER) "Transfer" else category?.name ?: "No category"}", onClick = onCategory,
        leading = { Checkbox(item.include, onTick) },
        trailing = {
            Text(LocalMoney.current.format(k.amount, signed = k.type == TxType.INCOME), style = figures, textDecoration = if (item.include) null else TextDecoration.LineThrough,
                color = if (!item.include || k.type == TxType.TRANSFER) c.soft else if (k.type == TxType.INCOME) c.good else c.ink)
        },
    )
}

@Composable
private fun ColumnDialog(s: Session, onClose: () -> Unit, onChange: (Int, dev.gourav.hisab.core.ColumnMap, Boolean?) -> Unit) {
    val tables = s.opened!!.tables
    val table = tables[s.sheet]
    val m = s.columns
    val header = table.getOrNull(m.headerRow)
    val example = table.getOrNull(m.headerRow + 1)
    val width = table.take(100).maxOf { it.size }
    val columns = listOf(-1 to "Not in this file") + (0 until width).map { i -> i to (header?.getOrNull(i)?.ifBlank { null } ?: "Column ${i + 1}${example?.getOrNull(i)?.ifBlank { null }?.let { " ($it)" } ?: ""}").take(40) }
    AlertDialog(
        onClose, { TextButton(onClose) { Text("Done") } }, title = { Text("Which column is which?", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (tables.size > 1) ColumnLine("Sheet", s.sheet, tables.indices.map { it to "Sheet ${it + 1}, ${tables[it].size} rows" }) { onChange(it, m, s.monthFirst) }
                ColumnLine("Date", m.date, columns) { onChange(s.sheet, m.copy(date = it), s.monthFirst) }
                ColumnLine("Description", m.description, columns) { onChange(s.sheet, m.copy(description = it), s.monthFirst) }
                ColumnLine("Money out", m.debit, columns) { onChange(s.sheet, m.copy(debit = it, amount = if (it >= 0) -1 else m.amount), s.monthFirst) }
                ColumnLine("Money in", m.credit, columns) { onChange(s.sheet, m.copy(credit = it, amount = if (it >= 0) -1 else m.amount), s.monthFirst) }
                ColumnLine("Or one amount column", m.amount, columns) { onChange(s.sheet, if (it >= 0) m.copy(amount = it, debit = -1, credit = -1) else m.copy(amount = it), s.monthFirst) }
                ColumnLine("Debit or credit", m.direction, columns) { onChange(s.sheet, m.copy(direction = it), s.monthFirst) }
                ColumnLine("Balance", m.balance, columns) { onChange(s.sheet, m.copy(balance = it), s.monthFirst) }
                ColumnLine("Dates are written", s.monthFirst, listOf(null to "Work it out", false to "Day first, 31/12", true to "Month first, 12/31")) { onChange(s.sheet, m, it) }
                Text("${s.items.size} transactions found", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft)
            }
        },
    )
}

@Composable
private fun <T> ColumnLine(label: String, value: T, options: List<Pair<T, String>>, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton({ open = true }) { Value(options.firstOrNull { it.first == value }?.second ?: "Choose") }
    }
    if (open) ChoiceDialog(label, value, options, { open = false }) { open = false; onPick(it) }
}
