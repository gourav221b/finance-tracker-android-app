package dev.gourav.hisab.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.gourav.hisab.core.Cadence
import dev.gourav.hisab.core.Insights
import dev.gourav.hisab.core.Period
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Tx
import java.time.LocalDate
import kotlin.math.abs

private const val WHERE = 0
private const val TIME = 1
private const val REGULAR = 2

@Composable
fun InsightsScreen(state: AppState, nav: NavHostController) {
    var span by rememberSaveable { mutableStateOf(Span.MONTH) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    var view by rememberSaveable { mutableIntStateOf(WHERE) }
    var accountId by rememberSaveable { mutableStateOf<Long?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var allMerchants by rememberSaveable { mutableStateOf(false) }
    var slice by remember(span, back, accountId) { mutableStateOf<Int?>(null) }
    val c = LocalInk.current
    val money = LocalMoney.current
    val cal = state.settings.calendar
    val today = LocalDate.now()
    val account = accountId?.takeIf { it in state.accountById }
    val all = remember(state, account) { if (account == null) state.counted else state.counted.filter { it.accountId == account } }
    val period = remember(state.settings, span, back, today) { cal.shift(cal.period(span, today), -back) }
    val list = remember(all, period) { Insights.inside(all, period) }
    val spent = remember(list) { Insights.spent(list) }
    val before = remember(all, period, today) { Insights.samePointBefore(all, period, cal, today) }
    val slices = remember(list) { Insights.byCategory(list) }

    Page("Insights", null) { pad ->
        if (state.txs.isEmpty()) {
            Column(Modifier.padding(pad)) { Empty("Nothing to look at yet", "Once a few transactions are in, this page shows where your money goes and what has changed.", "Bring in transactions") { nav.navigate("sync") } }
            return@Page
        }
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(8.dp)) {
                    listOf(Span.WEEK to "Week", Span.MONTH to "Month", Span.YEAR to "Year").forEach { (v, label) -> Chip(label, v == span) { span = v; back = 0 } }
                    if (state.accounts.count { !it.archived } > 1) Chip(state.accountById[account]?.name ?: "All accounts", account != null) { choosing = true }
                }
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ back++ }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Earlier") }
                    Text(periodName(period), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton({ back-- }, enabled = back > 0) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Later") }
                }
                Column(Modifier.padding(horizontal = Edge, vertical = 6.dp)) {
                    Text(money.format(spent), style = MaterialTheme.typography.displayMedium)
                    Text(comparison(spent, Insights.spent(before), period, today) { money.format(it) }, style = MaterialTheme.typography.bodyLarge, color = c.soft)
                }
                TabRow(view, Modifier.padding(top = 10.dp), containerColor = c.paper, contentColor = c.accent, divider = { Thin() }) {
                    listOf("Where", "Over time", "Regular").forEachIndexed { i, label -> Tab(view == i, { view = i }, text = { Text(label, style = MaterialTheme.typography.labelLarge) }, unselectedContentColor = c.soft) }
                }
            }
            when (view) {
                WHERE -> {
                    if (slices.isEmpty()) item { Empty("Nothing spent", "There's no spending in this period.") }
                    else {
                        item {
                            val main = if (slices.size <= 6) slices else slices.take(5)
                            val rest = slices.drop(main.size).sumOf { it.amount }
                            val parts = main.map { s -> Part(state.categoryById[s.key]?.name ?: "No category", iconOf(state.categoryById[s.key]?.icon), s.amount, categoryColor(state, s.key)) } +
                                if (rest > 0) listOf(Part("${slices.size - main.size} more", iconOf("dots"), rest, restColor())) else emptyList()
                            Ring(parts, slice, { slice = it })
                        }
                        items(slices, key = { "c${it.key}" }) { s ->
                            CategoryBar(state, s.key, s.amount, s.count, spent, slices[0].amount) { nav.navigate("spend/${s.key ?: 0}?span=$span&back=$back&account=${account ?: -1}") }
                        }
                    }
                    val merchants = Insights.merchants(list)
                    if (merchants.isNotEmpty()) {
                        item(key = "places") { Heading("Top places", action = if (merchants.size > 5) (if (allMerchants) "Fewer" else "More") else null) { allMerchants = !allMerchants } }
                        items(merchants.take(if (allMerchants) 25 else 5), key = { "m${it.name}" }) { m -> PlaceBar(m.name, m.amount, m.count, merchants[0].amount) }
                    }
                }
                TIME -> {
                    item(key = "running") {
                        Heading("Running total")
                        val prior = cal.shift(period, -1)
                        val limit = state.budgets.firstOrNull { it.categoryIds == null && it.span == span }?.takeIf { account == null }?.let { state.status(it, if (today in period) today else period.start).total }
                        RunningTotal(Insights.byDay(list, period), Insights.byDay(Insights.inside(all, prior), prior), period, today, limit, if (back == 0) "This ${span.name.lowercase()}" else periodName(period), if (back == 0) "Last ${span.name.lowercase()}" else periodName(prior))
                        Insights.projection(list, period, today)?.let { Text("Heading for about ${money.format(it)} by the end.", Modifier.padding(horizontal = Edge).padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = c.soft) }
                    }
                    item(key = "stack") {
                        Heading("By category")
                        val periods = remember(period) { (5 downTo 0).map { cal.shift(period, -it) } }
                        val byPeriod = remember(all, period) { periods.map { p -> Insights.byCategory(Insights.inside(all, p)).associate { it.key to it.amount } } }
                        val ranked = remember(byPeriod) { byPeriod.flatMap { it.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }.entries.sortedByDescending { it.value }.map { it.key } }
                        val main = if (ranked.size <= 7) ranked else ranked.take(6)
                        val rest = ranked.drop(main.size)
                        val layers = main.map { k -> Layer(state.categoryById[k]?.name ?: "No category", categoryColor(state, k), byPeriod.map { it[k] ?: 0 }) } +
                            if (rest.isEmpty()) emptyList() else listOf(Layer("${rest.size} more", restColor(), byPeriod.map { m -> rest.sumOf { m[it] ?: 0L } }))
                        if (layers.isEmpty()) Text("Nothing spent in these six.", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyLarge, color = c.soft)
                        else Stack(periods, layers, period, ::shortPeriod) { back += it }
                    }
                    item(key = "inout") {
                        Heading("Received and spent")
                        val data = remember(all, period) { (5 downTo 0).map { n -> cal.shift(period, -n).let { p -> Insights.inside(all, p).let { Triple(p, Insights.earned(it), Insights.spent(it)) } } } }
                        InAndOut(data, period, ::shortPeriod) { back += it }
                        val earned = Insights.earned(list)
                        val gone = if (today in period) period.daysGone(today) else period.days
                        Spacer(Modifier.height(10.dp))
                        Line("Kept", subtitle = if (earned > 0 && earned > spent) "${(earned - spent) * 100 / earned}% of what came in" else null, trailing = { Text(money.format(earned - spent), style = figures, color = if (earned < spent) c.alert else c.ink) })
                        Line("Average day", trailing = { Text(money.format(if (gone == 0) 0 else spent / gone), style = figures) })
                    }
                    val changes = Insights.changes(list, before).filter { abs(it.difference) >= 10_000 }.take(5)
                    if (changes.isNotEmpty() && Insights.spent(before) > 0) {
                        item(key = "changed") { Heading("What changed") }
                        items(changes, key = { "x${it.categoryId}" }) { ch ->
                            Line(state.categoryById[ch.categoryId]?.name ?: "No category", leading = { Dot(iconOf(state.categoryById[ch.categoryId]?.icon), categoryColor(state, ch.categoryId)) }, subtitle = if (ch.before == 0L) "Nothing by this point last time" else "${money.format(ch.before)} by this point last time",
                                trailing = { Text("${money.format(abs(ch.difference))} ${if (ch.difference > 0) "more" else "less"}", style = figures, color = if (ch.difference > 0) c.ink else c.good) })
                        }
                    }
                    if (span != Span.WEEK && spent > 0) item(key = "weekdays") { Weekdays(state, list, period, today) }
                }
                else -> {
                    val regulars = Insights.regulars(if (account == null) state.txs else state.txs.filter { it.accountId == account }, today)
                    if (regulars.isEmpty()) item { Empty("No regular costs found yet", "When the same payment comes back about every week or month, it shows up here with what it costs in a year.") }
                    else {
                        item(key = "regular") {
                            Column(Modifier.padding(horizontal = Edge, vertical = 16.dp)) {
                                Text(money.format(regulars.sumOf { it.perYear }), style = MaterialTheme.typography.headlineLarge)
                                Text("a year, for payments that keep coming back", style = MaterialTheme.typography.bodyLarge, color = c.soft)
                            }
                        }
                        items(regulars, key = { "r${it.name}" }) { r ->
                            val every = when (r.span) { Cadence.WEEKLY -> "every week"; Cadence.MONTHLY -> "every month"; Cadence.QUARTERLY -> "every three months"; Cadence.YEARLY -> "every year" }
                            Line(r.name, subtitle = "${money.format(r.amount)} $every, next around ${shortDay(r.next, today)}", trailing = { Text("${money.format(r.perYear)} a year", style = figuresSmall) })
                        }
                    }
                }
            }
        }
    }
    if (choosing) ChoiceDialog("Account", account, listOf<Pair<Long?, String>>(null to "All accounts") + state.accounts.filter { !it.archived }.map { it.id to it.name }, { choosing = false }) { accountId = it; choosing = false }
}

/** One category, or uncategorised spending when [id] is null: how it moves, where it goes, and every payment. */
@Composable
fun SpendScreen(vm: HisabViewModel, state: AppState, nav: NavHostController, id: Long?, span: Span, startBack: Int, account: Long?) {
    var back by rememberSaveable { mutableIntStateOf(startBack) }
    val c = LocalInk.current
    val money = LocalMoney.current
    val cal = state.settings.calendar
    val today = LocalDate.now()
    val period = remember(state.settings, back, today) { cal.shift(cal.period(span, today), -back) }
    val all = remember(state) { state.txs.filter { it.type == TxType.EXPENSE && it.categoryId == id && (account == null || it.accountId == account) } }
    val list = remember(all, period) { Insights.inside(all, period) }
    val spent = Insights.spent(list)
    val places = remember(list) { Insights.merchants(list) }
    val category = state.categoryById[id]
    val color = categoryColor(state, id)
    var coloring by remember { mutableStateOf(false) }
    Page(category?.name ?: "No category", { nav.popBackStack(); Unit }, actions = {
        if (category != null) {
            IconButton({ coloring = true }) { Icon(Icons.Outlined.Palette, "Change colour", tint = color) }
            IconButton({ nav.navigate("category/${category.id}") }) { Icon(Icons.Outlined.Edit, "Edit category", tint = c.soft) }
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 40.dp)) {
            item {
                Column(Modifier.padding(horizontal = Edge, vertical = 6.dp)) {
                    Text(money.format(spent), style = MaterialTheme.typography.displayMedium)
                    Text("in ${count(list.size, "payment")}, ${periodName(period)}" + (state.accountById[account]?.let { " from ${it.name}" } ?: ""), style = MaterialTheme.typography.bodyLarge, color = c.soft)
                }
                Trend((5 downTo 0).map { n -> cal.shift(period, -n).let { it to Insights.spent(Insights.inside(all, it)) } }, period, ::shortPeriod, color) { back += it }
            }
            if (places.size > 1) {
                item { Heading("Places") }
                items(places.take(6), key = { "p${it.name}" }) { m -> PlaceBar(m.name, m.amount, m.count, places[0].amount, color) }
            }
            item { Heading("Payments") }
            if (list.isEmpty()) item { Text("None in this period. Tap another bar above.", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyLarge, color = c.soft) }
            items(list, key = { it.id }) { t -> TxLine(t, state, showDate = true) { nav.navigate("tx/${t.id}") } }
        }
    }
    if (coloring && category != null) CategoryColorDialog(state, category, { coloring = false }) { vm.recolor(category, it); coloring = false }
}

/** Spending without a category is grey, like the category for everything else. */
@Composable
private fun categoryColor(state: AppState, id: Long?) = markColor(state.categoryById[id]?.color ?: 11)

/** Several small categories together, which belong to none of the colours. */
@Composable
private fun restColor() = LocalInk.current.let { lerp(it.line, it.soft, 0.45f) }

@Composable
private fun CategoryBar(state: AppState, id: Long?, amount: Long, payments: Int, total: Long, top: Long, onClick: () -> Unit) {
    val category = state.categoryById[id]
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Edge, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Dot(iconOf(category?.icon), markColor(category?.color ?: 11))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text(category?.name ?: "No category", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(LocalMoney.current.format(amount), style = figures)
            }
            Spacer(Modifier.height(5.dp))
            Meter(amount.toFloat() / top, height = 5.dp, color = markColor(category?.color ?: 11))
            Spacer(Modifier.height(4.dp))
            val share = amount * 100 / total.coerceAtLeast(1)
            Text("${if (share == 0L) "Under 1" else share}% in ${count(payments, "payment")}", style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft)
        }
    }
}

@Composable
private fun PlaceBar(name: String, amount: Long, payments: Int, top: Long, color: Color? = null) {
    val money = LocalMoney.current
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 9.dp)) {
        Row {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.width(12.dp))
            Text(money.format(amount), style = figures)
        }
        Spacer(Modifier.height(5.dp))
        Meter(amount.toFloat() / top, height = 4.dp, color = color)
        Spacer(Modifier.height(4.dp))
        Text(if (payments == 1) "1 payment" else "$payments payments, about ${money.format(amount / payments)} each", style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft)
    }
}

@Composable
private fun Weekdays(state: AppState, list: List<Tx>, period: Period, today: LocalDate) {
    val money = LocalMoney.current
    val c = LocalInk.current
    val by = remember(list, today) { Insights.byWeekday(list, period, today) }
    val first = state.settings.weekStart
    val order = (0..6).map { java.time.DayOfWeek.of((first - 1 + it) % 7 + 1) }
    val top = by.values.max().coerceAtLeast(1)
    Heading("On an average day")
    order.forEach { d ->
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(d.name.lowercase().replaceFirstChar { it.uppercase() }, Modifier.width(98.dp), style = MaterialTheme.typography.bodyMedium)
            Meter(by.getValue(d).toFloat() / top, Modifier.weight(1f))
            Text(money.format(by.getValue(d)), Modifier.width(84.dp), style = figuresSmall, color = c.soft, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

private fun comparison(now: Long, was: Long, p: Period, today: LocalDate, money: (Long) -> String): String {
    val last = when (p.span) { Span.WEEK -> "the week before"; Span.MONTH -> "the month before"; Span.YEAR -> "the year before" }
    if (was == 0L) return "spent"
    val d = now - was
    val point = if (today in p) "this point in $last" else last
    return if (abs(d) * 100 < was * 2) "spent, about the same as $point" else "spent, ${money(abs(d))} ${if (d > 0) "more" else "less"} than $point"
}

private fun periodName(p: Period): String = when (p.span) {
    Span.WEEK -> "${shortDay(p.start)} to ${shortDay(p.end.minusDays(1))}"
    Span.MONTH -> monthName(p) + if (p.start.dayOfMonth == 1 && p.start.year != LocalDate.now().year) " ${p.start.year}" else ""
    Span.YEAR -> if (p.start.dayOfYear == 1) "${p.start.year}" else "${p.start.year} to ${p.end.minusDays(1).year}"
}

private fun shortPeriod(p: Period): String = when (p.span) {
    Span.WEEK -> "${p.start.dayOfMonth}/${p.start.monthValue}"
    Span.MONTH -> p.start.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    Span.YEAR -> "${p.start.year}"
}
