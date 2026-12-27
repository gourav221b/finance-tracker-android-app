package dev.gourav.hisab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.gourav.hisab.core.Cadence
import dev.gourav.hisab.core.Insights
import dev.gourav.hisab.core.Period
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.data.AppState
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun InsightsScreen(state: AppState, nav: NavHostController) {
    var span by rememberSaveable { mutableStateOf(Span.MONTH) }
    var back by rememberSaveable { mutableIntStateOf(0) }
    var allMerchants by rememberSaveable { mutableStateOf(false) }
    val c = LocalInk.current
    val money = LocalMoney.current
    val cal = state.settings.calendar
    val today = LocalDate.now()
    val period = remember(state.settings, span, back, today) { cal.shift(cal.period(span, today), -back) }
    val list = remember(state, period) { Insights.inside(state.counted, period) }
    val spent = remember(list) { Insights.spent(list) }
    val earned = remember(list) { Insights.earned(list) }
    val before = remember(state, period, today) { Insights.samePointBefore(state.counted, period, cal, today) }
    val slices = remember(list) { Insights.byCategory(list) }
    val merchants = remember(list) { Insights.merchants(list) }
    val changes = remember(list, before) { Insights.changes(list, before).filter { abs(it.difference) >= 10_000 }.take(4) }
    val regulars = remember(state, today) { Insights.regulars(state.txs, today) }
    val trend = remember(state, period) { (5 downTo 0).map { n -> cal.shift(period, -n).let { it to Insights.spent(Insights.inside(state.counted, it)) } } }

    Page("Insights", null) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 40.dp)) {
            item { Chips(listOf(Span.WEEK to "Week", Span.MONTH to "Month", Span.YEAR to "Year"), span) { span = it; back = 0 } }
            item {
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ back++ }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Earlier") }
                    Text(periodName(period), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton({ back-- }, enabled = back > 0) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Later") }
                }
            }
            if (state.txs.isEmpty()) item { Empty("Nothing to look at yet", "Once a few transactions are in, this page shows where your money goes and what has changed.", "Bring in transactions") { nav.navigate("sync") } }
            else {
                item {
                    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
                        Text(money.format(spent), style = MaterialTheme.typography.displayMedium)
                        val was = Insights.spent(before)
                        Text(comparison(spent, was, period, today) { money.format(it) }, style = MaterialTheme.typography.bodyLarge, color = c.soft)
                        Insights.projection(list, period, today)?.let { Text("Heading for about ${money.format(it)} by the end.", style = MaterialTheme.typography.bodyLarge, color = c.soft) }
                    }
                }
                item { Trend(trend, period) { back += it } }
                item {
                    Line("Received", trailing = { Text(money.format(earned), style = figures, color = if (earned > 0) c.good else c.ink) })
                    Line("Kept", subtitle = if (earned > 0 && earned > spent) "${(earned - spent) * 100 / earned}% of what came in" else null, trailing = { Text(money.format(earned - spent), style = figures, color = if (earned < spent) c.alert else c.ink) })
                    val gone = if (today in period) period.daysGone(today) else period.days
                    Line("Average day", trailing = { Text(money.format(if (gone == 0) 0 else spent / gone), style = figures) })
                }
                if (slices.isNotEmpty()) item { Heading("Where it went") }
                items(slices, key = { "c${it.key}" }) { s ->
                    val category = state.categoryById[s.key]
                    Row(Modifier.fillMaxWidth().clickable(enabled = s.key != null) { nav.navigate("list?category=${s.key}") }.padding(horizontal = Edge, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(iconOf(category?.icon), markColor(category?.color ?: 11))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row {
                                Text(category?.name ?: "No category", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Text(money.format(s.amount), style = figures)
                            }
                            Spacer(Modifier.height(5.dp))
                            Meter(s.amount.toFloat() / slices[0].amount, height = 4.dp)
                            Spacer(Modifier.height(4.dp))
                            val share = s.amount * 100 / spent.coerceAtLeast(1)
                            Text("${if (share == 0L) "Under 1" else share}% in ${count(s.count, "payment")}", style = MaterialTheme.typography.bodyMedium, color = c.soft)
                        }
                    }
                }
                if (changes.isNotEmpty() && Insights.spent(before) > 0) {
                    item { Heading("What changed") }
                    items(changes, key = { "x${it.categoryId}" }) { ch ->
                        Line(state.categoryById[ch.categoryId]?.name ?: "No category", subtitle = if (ch.before == 0L) "Nothing by this point last time" else "${money.format(ch.before)} by this point last time",
                            trailing = { Text("${money.format(abs(ch.difference))} ${if (ch.difference > 0) "more" else "less"}", style = figures, color = if (ch.difference > 0) c.ink else c.good) })
                    }
                }
                if (merchants.isNotEmpty()) {
                    item { Heading("Top places", action = if (merchants.size > 5) (if (allMerchants) "Fewer" else "More") else null) { allMerchants = !allMerchants } }
                    items(merchants.take(if (allMerchants) 25 else 5), key = { "m${it.name}" }) { m -> Line(m.name, subtitle = if (m.count == 1) "1 payment" else "${m.count} payments, about ${money.format(m.amount / m.count)} each", trailing = { Text(money.format(m.amount), style = figures) }) }
                }
                if (span != Span.WEEK && spent > 0) item { Weekdays(state, list, period, today) }
                if (regulars.isNotEmpty()) {
                    item {
                        Heading("Regular costs")
                        Text("These keep coming back. Together they cost ${money.format(regulars.sumOf { it.perYear })} a year.", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium, color = c.soft)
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

/** Six periods, one hue. The one being read is solid. Tapping another goes there. */
@Composable
private fun Trend(data: List<Pair<Period, Long>>, current: Period, onMove: (Int) -> Unit) {
    val c = LocalInk.current
    val money = LocalMoney.current
    val top = data.maxOf { it.second }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 14.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
        data.forEachIndexed { i, (p, v) ->
            val on = p.start == current.start
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(6.dp)).clickable { onMove(data.lastIndex - i) }.semantics(mergeDescendants = true) { contentDescription = "${periodName(p)}, ${money.format(v)}" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (v == 0L) "" else money.compact(v), style = MaterialTheme.typography.labelSmall, color = if (on) c.ink else c.soft, maxLines = 1)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth(0.62f).height((84f * v / top).coerceAtLeast(2f).dp).background(if (on) c.accent else c.accent.copy(alpha = 0.3f), RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                Spacer(Modifier.height(6.dp))
                Text(shortPeriod(p), style = MaterialTheme.typography.labelSmall, color = if (on) c.ink else c.soft, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Weekdays(state: AppState, list: List<dev.gourav.hisab.data.Tx>, period: Period, today: LocalDate) {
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
