package dev.gourav.hisab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.gourav.hisab.core.BudgetStatus
import dev.gourav.hisab.core.Budgets
import dev.gourav.hisab.core.Insights
import dev.gourav.hisab.core.Period
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.core.toDay
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Bill
import dev.gourav.hisab.data.Budget
import dev.gourav.hisab.data.HomePart
import dev.gourav.hisab.sync.SmsInbox
import java.time.LocalDate
import java.time.temporal.ChronoUnit

fun AppState.status(b: Budget, today: LocalDate): BudgetStatus = Budgets.status(counted, b.amount, b.categoryIds, b.span, b.rollover, settings.calendar, today)

@Composable
fun Home(vm: HisabViewModel, state: AppState, nav: NavHostController, go: (String) -> Unit) {
    val s = state.settings
    val money = LocalMoney.current
    val c = LocalInk.current
    val context = LocalContext.current
    val today = LocalDate.now()
    val month = remember(s, today) { s.calendar.period(Span.MONTH, today) }
    val inMonth = remember(state, month) { Insights.inside(state.counted, month) }
    val spent = remember(inMonth) { Insights.spent(inMonth) }
    val limit = state.budgets.firstOrNull { it.categoryIds == null && it.span == Span.MONTH }
    val status = remember(state, today) { limit?.let { state.status(it, today) } }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = Edge, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(monthName(month), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = c.soft)
                IconButton({ vm.settings { it.copy(hidden = !it.hidden) } }) { Icon(if (s.hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (s.hidden) "Show amounts" else "Hide amounts", tint = c.soft) }
                IconButton({ nav.navigate("settings") }) { Icon(Icons.Outlined.Settings, "Settings", tint = c.soft) }
            }
        }
        item { Headline(status, spent, month, today) { nav.navigate("budget/0") } }
        // With nothing recorded there is only one useful thing to do, so show that instead of empty sections.
        val empty = state.txs.isEmpty()
        if (!s.accountsChosen && state.txs.any { it.source == Source.SMS }) item(key = "tidy") {
            Ask("Seeing payments that don't belong?", "Hisab now leaves out deposits, TDS and similar messages, and lets you choose which accounts to track. Read your messages again to clean things up. You check the result first.", "Choose my accounts", { if (SmsInbox.allowed(context)) vm.readAgain(go) else nav.navigate("sync") }, "Not now") { vm.settings { it.copy(accountsChosen = true) } }
        }
        if (empty) item(key = "start") { StartHere({ nav.navigate("sync") }) { nav.navigate("tx/0") } }
        s.homeParts.filter { !empty || it == HomePart.BUDGETS || it == HomePart.BILLS || it == HomePart.ACCOUNTS && state.accounts.size > 1 }.forEach { part ->
            when (part) {
                HomePart.DAYS -> item(key = "days") { DayStrip(inMonth.let { Insights.byDay(it, month) }, month, today, Modifier.padding(top = 22.dp)) }
                HomePart.BUDGETS -> {
                    val others = state.budgets.filter { it.id != limit?.id }
                    if (others.isNotEmpty()) {
                        item(key = "budgets") { Heading("Budgets", action = "All") { nav.tab("plan") } }
                        items(others.take(4), key = { "b${it.id}" }) { b -> BudgetLine(b, state, today) { nav.navigate("budget/${b.id}") } }
                    }
                }
                HomePart.BILLS -> {
                    val soon = state.bills.filter { it.dueDay - today.toEpochDay() <= 10 }
                    if (soon.isNotEmpty()) {
                        item(key = "bills") { Heading("Coming up") }
                        items(soon.take(4), key = { "u${it.id}" }) { b -> BillLine(b, state, today) { nav.navigate("bill/${b.id}") } }
                    }
                }
                HomePart.ACCOUNTS -> {
                    val list = state.accounts.filter { !it.archived }
                    item(key = "accounts") { Heading("Accounts", action = "Edit") { nav.navigate("accounts") } }
                    items(list, key = { "a${it.id}" }) { a -> Line(a.name, onClick = { nav.navigate("list?account=${a.id}") }, leading = { Dot(accountIcon(a.kind), markColor(a.color)) }, trailing = { Text(money.format(state.balanceOf(a)), style = figures) }) }
                    if (list.count { it.inTotal } > 1) item(key = "total") {
                        Thin()
                        Line("Together", trailing = { Text(money.format(list.filter { it.inTotal }.sumOf { state.balanceOf(it) }), style = figures) })
                    }
                }
                HomePart.RECENT -> {
                    item(key = "recent") { Heading("Latest", action = if (state.txs.size > 5) "All" else null) { nav.tab("transactions") } }
                    items(state.txs.take(5), key = { "t${it.id}" }) { t -> TxLine(t, state, showDate = true) { nav.navigate("tx/${t.id}") } }
                }
            }
            if (!empty && part == s.homeParts.first()) item(key = "sync") { SyncStrip(state, today) { nav.navigate("sync") } }
        }
        if (!empty && s.homeParts.isEmpty()) item { SyncStrip(state, today) { nav.navigate("sync") } }
    }
}

@Composable
private fun StartHere(onSync: () -> Unit, onAdd: () -> Unit) = Ask("Bring in your payments", "Hisab fills this page from your bank messages or a statement. You check everything before it's saved.", "Choose how", onSync, "Add one yourself", onAdd)

/** One thing worth doing now, with one clear button. */
@Composable
private fun Ask(title: String, text: String, main: String, onMain: () -> Unit, second: String, onSecond: () -> Unit) {
    val c = LocalInk.current
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 24.dp).clip(shape).background(c.raised).border(1.dp, c.line, shape).padding(20.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = c.soft)
        Spacer(Modifier.height(18.dp))
        Button(onMain, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(12.dp)) { Text(main) }
        TextButton(onSecond, Modifier.fillMaxWidth().padding(top = 4.dp).height(48.dp)) { Text(second) }
    }
}

/** The one question the app opens with: how much is left, and what does that mean per day? */
@Composable
private fun Headline(status: BudgetStatus?, spent: Long, month: Period, today: LocalDate, onLimit: () -> Unit) {
    val money = LocalMoney.current
    val c = LocalInk.current
    val left = month.daysLeft(today)
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(top = 10.dp)) {
        val shown = money.format(if (status == null) spent else kotlin.math.abs(status.left))
        Text(shown, style = if (shown.length > 11) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displayLarge, color = if (status != null && status.left < 0) c.alert else c.ink, maxLines = 1)
        Text(if (status == null) "spent this month" else if (status.left < 0) "over your limit this month" else "left to spend this month", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        when {
            status == null -> TextButton(onLimit, Modifier.padding(0.dp), contentPadding = PaddingValues(vertical = 8.dp)) { Text("Set a monthly limit") }
            status.left < 0 -> Text("${money.format(status.spent)} spent of ${money.format(status.total)}", style = MaterialTheme.typography.bodyLarge, color = c.soft)
            else -> Text(if (left <= 1) "Last day of the month" else "About ${money.format(status.perDay)} a day for the next $left days", style = MaterialTheme.typography.bodyLarge, color = c.soft)
        }
    }
}

/** Every day of the month as one thin line. Tap or slide to read a day. */
@Composable
fun DayStrip(days: LongArray, month: Period, today: LocalDate, modifier: Modifier = Modifier) {
    val c = LocalInk.current
    val money = LocalMoney.current
    val now = ChronoUnit.DAYS.between(month.start, today).toInt()
    var picked by rememberSaveable(month.start.toString()) { mutableStateOf(-1) }
    val shown = if (picked in days.indices) picked else now.coerceIn(days.indices)
    // One rent day would flatten every other day, so very tall days stop at the top and show a break.
    val top = remember(days) {
        val spent = days.filter { it > 0 }.sorted()
        if (spent.isEmpty()) 1L else minOf(spent.last(), spent[spent.size / 2] * 4)
    }
    Column(modifier.fillMaxWidth().padding(horizontal = Edge)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(friendlyDay(month.start.plusDays(shown.toLong()), today), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.soft)
            Text(if (shown > now) "Not yet" else if (days[shown] == 0L) "Nothing spent" else money.format(days[shown]), style = figuresSmall)
        }
        Canvas(
            Modifier.fillMaxWidth().height(92.dp).padding(top = 8.dp)
                .semantics { contentDescription = "Spending by day. ${friendlyDay(month.start.plusDays(shown.toLong()), today)}: ${money.format(days[shown])}" }
                .pointerInput(days.size) { detectTapGestures { picked = (it.x / size.width * days.size).toInt().coerceIn(days.indices) } }
                .pointerInput(days.size) { detectHorizontalDragGestures { change, _ -> change.consume(); picked = (change.position.x / size.width * days.size).toInt().coerceIn(days.indices) } },
        ) {
            val step = size.width / days.size
            val w = (step * 0.42f).coerceAtMost(5.dp.toPx())
            val base = size.height - w
            days.forEachIndexed { i, v ->
                val x = step * (i + 0.5f)
                val color = when { i == shown -> c.accent; i > now || v == 0L -> c.line; else -> c.accent.copy(alpha = 0.38f) }
                val full = base - w
                fun bar(from: Float, to: Float) = drawLine(color, Offset(x, base - from), Offset(x, base - to), strokeWidth = w, cap = StrokeCap.Round)
                if (v > top) { bar(0f, full - w * 4.4f); bar(full - w * 2f, full) } else bar(0f, if (v == 0L) 0.01f else (v.toFloat() / top * full).coerceAtLeast(w))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text(shortDay(month.start), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.soft)
            Text(shortDay(month.end.minusDays(1)), style = MaterialTheme.typography.bodySmall, color = c.soft)
        }
    }
}

@Composable
fun SyncStrip(state: AppState, today: LocalDate, onClick: () -> Unit) {
    val c = LocalInk.current
    val last = state.settings.lastSync
    val days = if (last == 0L) -1 else ChronoUnit.DAYS.between(last.toDay(), today)
    val late = last == 0L || days >= state.settings.remindAfter
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp).background(if (late) c.wash else c.paper).clickable(onClick = onClick).heightIn(min = 54.dp).padding(horizontal = Edge),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Sync, null, Modifier.size(20.dp), tint = if (late) c.accent else c.soft)
        Spacer(Modifier.width(12.dp))
        Text(when { last == 0L -> "Not synced yet"; late -> "Not synced for ${count(days.toInt(), "day")}"; else -> "Synced ${ago(days)}" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (late) c.ink else c.soft)
        Text("Sync", style = MaterialTheme.typography.labelLarge, color = c.accent)
    }
}

@Composable
fun BudgetLine(b: Budget, state: AppState, today: LocalDate, onClick: () -> Unit) {
    val money = LocalMoney.current
    val c = LocalInk.current
    val st = remember(state, b, today) { state.status(b, today) }
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Edge, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(b.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(if (st.left < 0) "${money.format(-st.left)} over" else "${money.format(st.left)} left", style = figures, color = if (st.left < 0) c.alert else c.ink)
        }
        Spacer(Modifier.height(8.dp))
        Meter(st.percent / 100f, over = st.left < 0, color = b.categoryIds?.singleOrNull()?.let { state.categoryById[it] }?.let { markColor(it.color) })
        Spacer(Modifier.height(6.dp))
        val span = when (b.span) { Span.WEEK -> "this week"; Span.MONTH -> "this month"; Span.YEAR -> "this year" }
        Text("${money.format(st.spent)} of ${money.format(st.total)} $span" + if (st.carried > 0) ", with ${money.format(st.carried)} carried over" else "", style = MaterialTheme.typography.bodyMedium, color = c.soft)
    }
}

@Composable
fun BillLine(b: Bill, state: AppState, today: LocalDate, onClick: () -> Unit) {
    val c = LocalInk.current
    val category = state.categoryById[b.categoryId]
    val left = (b.dueDay - today.toEpochDay()).toInt()
    Line(
        b.name, subtitle = when { left < 0 -> "${count(-left, "day")} late"; left == 0 -> "Due today"; left == 1 -> "Due tomorrow"; left <= 10 -> "Due in $left days"; else -> "Due ${shortDay(LocalDate.ofEpochDay(b.dueDay), today)}" },
        onClick = onClick, leading = { Dot(iconOf(category?.icon ?: "receipt"), markColor(category?.color ?: 11)) },
        trailing = { Text(LocalMoney.current.format(b.amount), style = figures, color = if (left < 0) c.alert else c.ink) },
    )
}

fun monthName(p: Period): String = if (p.start.dayOfMonth == 1) p.start.month.name.lowercase().replaceFirstChar { it.uppercase() } else "${shortDay(p.start)} to ${shortDay(p.end.minusDays(1))}"
