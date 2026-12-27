package dev.gourav.hisab.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.gourav.hisab.core.Amounts
import dev.gourav.hisab.core.Insights
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.core.toDay
import dev.gourav.hisab.data.AppState
import java.time.LocalDate

private enum class When(val label: String) { ALL("Any time"), WEEK("This week"), MONTH("This month"), LAST("Last month"), YEAR("This year") }

@Composable
fun Transactions(state: AppState, nav: NavHostController, category: Long?, account: Long?) {
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<TxType?>(null) }
    var whenKey by rememberSaveable { mutableStateOf(When.ALL) }
    var categoryId by rememberSaveable { mutableStateOf(category) }
    var accountId by rememberSaveable { mutableStateOf(account) }
    var picking by remember { mutableStateOf<String?>(null) }
    val today = LocalDate.now()
    val c = LocalInk.current
    val money = LocalMoney.current

    val list = remember(state, query, type, whenKey, categoryId, accountId, today) {
        val cal = state.settings.calendar
        val base = when (whenKey) {
            When.ALL -> state.txs
            When.WEEK -> Insights.inside(state.txs, cal.period(Span.WEEK, today))
            When.MONTH -> Insights.inside(state.txs, cal.period(Span.MONTH, today))
            When.LAST -> Insights.inside(state.txs, cal.shift(cal.period(Span.MONTH, today), -1))
            When.YEAR -> Insights.inside(state.txs, cal.period(Span.YEAR, today))
        }
        val q = query.trim().lowercase()
        val amount = Amounts.parse(q)
        base.filter { t ->
            (type == null || t.type == type) && (categoryId == null || t.categoryId == categoryId) && (accountId == null || t.accountId == accountId || t.toAccountId == accountId) &&
                (q.isEmpty() || t.merchant.lowercase().contains(q) || t.note.lowercase().contains(q) || state.categoryById[t.categoryId]?.name?.lowercase()?.contains(q) == true || (amount != null && (t.amount == amount || t.amount / 100 == amount / 100)) || t.ref?.contains(q, true) == true)
        }
    }
    val days = remember(list) { list.groupBy { it.date.toDay() }.toList() }
    val filtered = query.isNotBlank() || type != null || whenKey != When.ALL || categoryId != null || accountId != null
    val inside = category != null || account != null

    Page(if (inside) state.categoryById[category]?.name ?: state.accountById[account]?.name ?: "Transactions" else "Transactions", if (inside) ({ nav.popBackStack(); Unit }) else null) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 4.dp), placeholder = { Text("Search a shop, note or amount") }, singleLine = true, shape = RoundedCornerShape(10.dp),
                    leadingIcon = { Icon(Icons.Outlined.Search, null, tint = c.soft) }, trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Outlined.Close, "Clear search") } },
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = c.line),
                )
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                    Chip(whenKey.label, whenKey != When.ALL) { picking = "when" }
                    Chip(when (type) { null -> "All types"; TxType.EXPENSE -> "Spent"; TxType.INCOME -> "Received"; TxType.TRANSFER -> "Transfers" }, type != null) { picking = "type" }
                    if (category == null) Chip(state.categoryById[categoryId]?.name ?: "Category", categoryId != null) { picking = "category" }
                    if (account == null) Chip(state.accountById[accountId]?.name ?: "Account", accountId != null) { picking = "account" }
                }
            }
            if (list.isEmpty()) item {
                if (filtered && state.txs.isNotEmpty()) Empty("No matches", "Nothing fits this search and these filters.", "Clear filters") { query = ""; type = null; whenKey = When.ALL; categoryId = category; accountId = account }
                else Empty("Nothing here yet", "Read your bank messages, import a statement, or add something you just paid for.", "Bring in transactions") { nav.navigate("sync") }
            } else if (filtered) item {
                val out = Insights.spent(list); val inn = Insights.earned(list)
                Text(listOfNotNull(count(list.size, "transaction"), if (out > 0) "${money.format(out)} spent" else null, if (inn > 0) "${money.format(inn)} received" else null).joinToString(", "), Modifier.padding(horizontal = Edge, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = c.soft)
            }
            days.forEach { (day, txs) ->
                item(key = "d$day") {
                    Row(Modifier.fillMaxWidth().padding(start = Edge, end = Edge, top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                        Text(friendlyDay(day, today), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        val total = Insights.spent(txs)
                        if (total > 0 && txs.size > 1) Text(money.format(total), style = figuresSmall, color = c.soft)
                    }
                    Thin()
                }
                items(txs, key = { it.id }) { t -> TxLine(t, state) { nav.navigate("tx/${t.id}") } }
            }
        }
    }
    when (picking) {
        "when" -> ChoiceDialog("When", whenKey, When.entries.map { it to it.label }, { picking = null }) { whenKey = it; picking = null }
        "type" -> ChoiceDialog("Type", type, listOf(null to "All types", TxType.EXPENSE to "Spent", TxType.INCOME to "Received", TxType.TRANSFER to "Transfers"), { picking = null }) { type = it; picking = null }
        "category" -> ChoiceDialog("Category", categoryId, listOf<Pair<Long?, String>>(null to "All categories") + state.categories.map { it.id to it.name }, { picking = null }) { categoryId = it; picking = null }
        "account" -> ChoiceDialog("Account", accountId, listOf<Pair<Long?, String>>(null to "All accounts") + state.accounts.map { it.id to it.name }, { picking = null }) { accountId = it; picking = null }
    }
}
