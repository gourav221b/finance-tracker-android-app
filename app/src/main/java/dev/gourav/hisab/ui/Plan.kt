package dev.gourav.hisab.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.gourav.hisab.core.Amounts
import dev.gourav.hisab.core.Budgets
import dev.gourav.hisab.core.Insights
import dev.gourav.hisab.core.Repeats
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Bill
import dev.gourav.hisab.data.Budget
import java.time.LocalDate

@Composable
fun Plan(vm: HisabViewModel, state: AppState, nav: NavHostController) {
    val today = LocalDate.now()
    Page("Plan", null) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 40.dp)) {
            item { Heading("Budgets", Modifier, action = if (state.budgets.isEmpty()) null else "New budget") { nav.navigate("budget/0") } }
            if (state.budgets.isEmpty()) item { Empty("No budgets yet", "Set one limit for the month and Hisab works out what you can spend each day. You can add limits for single categories too.", "Set a budget") { nav.navigate("budget/0") } }
            items(state.budgets, key = { "b${it.id}" }) { b -> BudgetLine(b, state, today) { nav.navigate("budget/${b.id}") } }
            item { Heading("Bills", action = if (state.bills.isEmpty()) null else "New bill") { nav.navigate("bill/0") } }
            if (state.bills.isEmpty()) item { Empty("No bills yet", "Add rent, a card bill or a recharge and Hisab reminds you before it's due.", "Add a bill") { nav.navigate("bill/0") } }
            items(state.bills, key = { "u${it.id}" }) { b ->
                BillLine(b, state, today) { nav.navigate("bill/${b.id}") }
                if (b.dueDay - today.toEpochDay() <= 10) TextButton({ vm.markPaid(b) }, Modifier.padding(start = 66.dp)) { Text("Mark as paid") }
            }
        }
    }
}

@Composable
fun EditBudget(vm: HisabViewModel, state: AppState, id: Long, done: () -> Unit) {
    val old = remember { state.budgets.firstOrNull { it.id == id } }
    var amount by rememberSaveable { mutableStateOf(old?.let { plainAmount(it.amount) }.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var span by rememberSaveable { mutableStateOf(old?.span ?: Span.MONTH) }
    var chosen by rememberSaveable { mutableStateOf(old?.categories.orEmpty()) }
    var levels by rememberSaveable { mutableStateOf(old?.levels ?: "80,100") }
    var rollover by rememberSaveable { mutableStateOf(old?.rollover ?: false) }
    var asking by remember { mutableStateOf(false) }
    val ids = chosen.split(',').mapNotNull { it.toLongOrNull() }.toSet()
    val value = Amounts.parse(amount) ?: 0
    val money = LocalMoney.current
    val auto = if (ids.isEmpty()) "Everything" else ids.mapNotNull { state.categoryById[it]?.name }.let { if (it.size <= 2) it.joinToString(" and ") else "${it[0]} and ${it.size - 1} more" }

    FormPage(if (old == null) "New budget" else "Budget", done, actions = { if (old != null) IconButton({ asking = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete budget") } }, save = "Save budget", canSave = value > 0, onSave = {
        val b = Budget(id, name.ifBlank { auto }, ids.joinToString(","), value, span, Budgets.levels(levels).joinToString(","), rollover)
        vm.edit { save(b) }; done()
    }) {
        Field("Limit in ${money.symbol}", amount, { amount = it }, number = true)
        val average = remember(state, span, chosen) {
            val cal = state.settings.calendar
            val past = (1..3).map { Insights.spent(Insights.inside(state.counted, cal.shift(cal.period(span, LocalDate.now()), -it)).filter { t -> ids.isEmpty() || t.categoryId in ids }) }.filter { it > 0 }
            if (past.isEmpty()) 0 else past.sum() / past.size
        }
        if (average > 0) TextButton({ amount = (average / 100).toString() }, Modifier.padding(start = 12.dp)) { Text("You usually spend about ${money.format(average)}. Use that") }
        Chips(listOf(Span.WEEK to "Weekly", Span.MONTH to "Monthly", Span.YEAR to "Yearly"), span) { span = it }
        Heading("What it covers")
        Text(if (ids.isEmpty()) "All spending. Pick categories to narrow it." else "Only what you pick here.", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft)
        CategoryGrid(state, TxType.EXPENSE, ids) { c -> chosen = (if (c.id in ids) ids - c.id else ids + c.id).joinToString(",") }
        Heading("Extras")
        Field("Name", name, { name = it }, helper = "Leave empty to call it \"$auto\"")
        Field("Alert me at these percentages", levels, { levels = it }, helper = "Separate them with commas, such as 50, 80, 100")
        SwitchLine("Carry over what's left", "Unspent money from the last ${when (span) { Span.WEEK -> "week"; Span.MONTH -> "month"; Span.YEAR -> "year" }} is added to this one", rollover) { rollover = it }
    }
    if (asking) Confirm("Delete this budget?", "Your transactions stay as they are.", "Delete budget", { asking = false }) { vm.edit { delete(old!!) }; done() }
}

@Composable
fun EditBill(vm: HisabViewModel, state: AppState, id: Long, done: () -> Unit) {
    val old = remember { state.bills.firstOrNull { it.id == id } }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(old?.let { plainAmount(it.amount) }.orEmpty()) }
    var due by rememberSaveable { mutableStateOf(old?.dueDay ?: LocalDate.now().plusDays(1).toEpochDay()) }
    var repeats by rememberSaveable { mutableStateOf(old?.repeats ?: Repeats.MONTHLY) }
    var remind by rememberSaveable { mutableStateOf(old?.remindBefore ?: 1) }
    var category by rememberSaveable { mutableStateOf(old?.categoryId ?: state.categories.firstOrNull { it.key == "utilities" }?.id) }
    var account by rememberSaveable { mutableStateOf(old?.accountId ?: state.settings.defaultAccount.takeIf { it > 0 }) }
    var picking by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val value = Amounts.parse(amount) ?: 0
    fun bill() = Bill(id, name.trim(), value, category, account, due, if (old != null && old.dueDay == due) old.anchorDay else LocalDate.ofEpochDay(due).dayOfMonth, repeats, remind)

    FormPage(if (old == null) "New bill" else "Bill", done, actions = { if (old != null) IconButton({ asking = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete bill") } }, save = "Save bill", canSave = value > 0 && name.isNotBlank(), onSave = { val b = bill(); vm.edit { save(b) }; done() }) {
        Field("Name", name, { name = it })
        Field("Amount in ${LocalMoney.current.symbol}", amount, { amount = it }, number = true)
        Line("Due", tight = false, onClick = { picking = true }, trailing = { Value(friendlyDay(LocalDate.ofEpochDay(due))) })
        ChoiceLine("Repeats", repeats, listOf(Repeats.ONCE to "Just once", Repeats.WEEKLY to "Every week", Repeats.MONTHLY to "Every month", Repeats.QUARTERLY to "Every three months", Repeats.YEARLY to "Every year")) { repeats = it }
        ChoiceLine("Remind me", remind, listOf(0 to "On the day", 1 to "The day before", 2 to "2 days before", 3 to "3 days before", 5 to "5 days before", 7 to "A week before")) { remind = it }
        ChoiceLine("Paid from", account, listOf<Pair<Long?, String>>(null to "Not set") + state.accounts.filter { !it.archived }.map { it.id to it.name }) { account = it }
        Heading("Category")
        CategoryGrid(state, TxType.EXPENSE, setOfNotNull(category)) { category = it.id }
        if (old != null) Column { TextButton({ vm.markPaid(old); done() }, Modifier.padding(start = 12.dp, top = 12.dp)) { Text("Mark as paid today") } }
    }
    if (picking) DateDialog(LocalDate.ofEpochDay(due), { picking = false }) { due = it.toEpochDay() }
    if (asking) Confirm("Delete this bill?", "Payments you already recorded stay as they are.", "Delete bill", { asking = false }) { vm.edit { delete(old!!) }; done() }
}
