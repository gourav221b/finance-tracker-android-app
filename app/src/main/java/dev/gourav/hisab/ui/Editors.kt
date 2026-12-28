package dev.gourav.hisab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gourav.hisab.core.Amounts
import dev.gourav.hisab.core.Categories
import dev.gourav.hisab.core.Dates
import dev.gourav.hisab.core.Merchants
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.core.toDay
import dev.gourav.hisab.data.Account
import dev.gourav.hisab.data.AccountKind
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Category
import dev.gourav.hisab.data.Rule
import dev.gourav.hisab.data.Tx
import java.time.LocalDate
import java.time.LocalTime

fun accountIcon(kind: AccountKind): ImageVector = iconSet.getValue(when (kind) { AccountKind.BANK -> "bank"; AccountKind.CARD -> "card"; AccountKind.WALLET -> "wallet"; AccountKind.CASH -> "cash" })

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryGrid(state: AppState, type: TxType, chosen: Set<Long>, onPick: (Category) -> Unit) {
    val c = LocalInk.current
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Edge - 6.dp, vertical = 8.dp), maxItemsInEachRow = 4) {
        val list = state.categories.filter { it.type == type && (!it.archived || it.id in chosen) }
        list.forEach { cat ->
            val on = cat.id in chosen
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) c.wash else c.paper).selectable(on, role = Role.RadioButton) { onPick(cat) }.padding(vertical = 10.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Dot(iconOf(cat.icon), markColor(cat.color))
                Spacer(Modifier.height(6.dp))
                Text(cat.name, style = MaterialTheme.typography.labelMedium, color = if (on) c.ink else c.soft, maxLines = 2, minLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        }
        repeat((4 - list.size % 4) % 4) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
fun EditTx(vm: HisabViewModel, state: AppState, id: Long, done: () -> Unit) {
    val old = remember { state.txs.firstOrNull { it.id == id } }
    val c = LocalInk.current
    var type by rememberSaveable { mutableStateOf(old?.type ?: TxType.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf(old?.let { plainAmount(it.amount) }.orEmpty()) }
    var merchant by rememberSaveable { mutableStateOf(old?.merchant.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(old?.categoryId) }
    var picked by rememberSaveable { mutableStateOf(old != null) }
    var account by rememberSaveable { mutableStateOf(if (old != null) old.accountId else state.settings.defaultAccount.takeIf { d -> d > 0 && state.accountById[d] != null } ?: state.txs.firstOrNull { it.source == Source.MANUAL }?.accountId ?: state.accounts.firstOrNull { !it.archived }?.id) }
    var to by rememberSaveable { mutableStateOf(old?.toAccountId) }
    var day by rememberSaveable { mutableStateOf((old?.date?.toDay() ?: LocalDate.now()).toEpochDay()) }
    var always by rememberSaveable { mutableStateOf(false) }
    var dating by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val value = Amounts.parse(amount) ?: 0
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (old == null) runCatching { focus.requestFocus() } }

    // Fill in the likely category while the name is typed, until the person picks one.
    LaunchedEffect(merchant, type) {
        if (picked || merchant.length < 3) return@LaunchedEffect
        val key = Merchants.key(merchant)
        category = state.txs.firstOrNull { it.type == type && Merchants.key(it.merchant) == key }?.categoryId
            ?: Categories.guess(merchant, type)?.takeIf { it != "other" && it != "income" }?.let { k -> state.categories.firstOrNull { it.key == k }?.id }
    }

    FormPage(
        if (old == null) "Add" else "Transaction", done, save = "Save", canSave = value > 0,
        actions = { if (old != null) IconButton({ asking = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete transaction") } },
        onSave = {
            val date = LocalDate.ofEpochDay(day)
            val at = if (old != null && old.date.toDay() == date) old.date else Dates.millis(date, if (date == LocalDate.now()) LocalTime.now() else null)
            val base = old ?: Tx(type = type, amount = value, date = at)
            vm.save(base.copy(type = type, amount = value, date = at, merchant = merchant.trim(), note = note.trim(), categoryId = if (type == TxType.TRANSFER) null else category, accountId = account, toAccountId = if (type == TxType.TRANSFER) to else null), always)
            done()
        },
        aboveSave = {
            if (old != null && type != TxType.TRANSFER && merchant.isNotBlank() && category != null && category != old.categoryId) {
                Thin()
                SwitchLine("Always use this for ${merchant.trim()}", "Also changes the ones already here", always) { always = it }
            }
        },
    ) {
        Chips(listOf(TxType.EXPENSE to "Spent", TxType.INCOME to "Received", TxType.TRANSFER to "Transfer"), type) { if (it != type) { type = it; category = null; picked = false } }
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(LocalMoney.current.symbol, style = MaterialTheme.typography.displayMedium, color = c.soft)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f)) {
                if (amount.isEmpty()) Text("0", style = MaterialTheme.typography.displayLarge, color = c.line)
                BasicTextField(
                    amount, { t -> if (t.length <= 12 && t.all { it.isDigit() || it == '.' } && t.count { it == '.' } <= 1) amount = t },
                    Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Amount" }, textStyle = MaterialTheme.typography.displayLarge.copy(color = c.ink), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), cursorBrush = SolidColor(c.accent),
                )
            }
        }
        Field(if (type == TxType.EXPENSE) "Paid to" else if (type == TxType.INCOME) "From" else "What for", merchant, { merchant = it })
        if (type != TxType.TRANSFER) {
            CategoryGrid(state, type, setOfNotNull(category)) { category = it.id; picked = true }
        }
        val accounts = listOf<Pair<Long?, String>>(null to "Not set") + state.accounts.filter { !it.archived || it.id == account || it.id == to }.map { it.id to it.name }
        ChoiceLine(if (type == TxType.INCOME) "Into" else "From", account, accounts) { account = it }
        if (type == TxType.TRANSFER) ChoiceLine("To", to, accounts) { to = it }
        Line("Date", tight = false, onClick = { dating = true }, trailing = { Value(friendlyDay(LocalDate.ofEpochDay(day))) })
        Field("Note", note, { note = it }, singleLine = false)
        if (old != null && old.raw.isNotBlank()) {
            Heading(if (old.source == Source.SMS) "From this message" else "From this statement line")
            Text(old.raw, Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium, color = c.soft)
        }
    }
    if (dating) DateDialog(LocalDate.ofEpochDay(day), { dating = false }) { day = it.toEpochDay() }
    if (asking) Confirm("Delete this transaction?", if (old?.source == Source.SMS || old?.source == Source.FILE) "It won't come back the next time you sync." else "You can undo this straight afterwards.", "Delete", { asking = false }) { vm.delete(old!!); done() }
}

@Composable
fun EditAccount(vm: HisabViewModel, state: AppState, id: Long, done: () -> Unit) {
    val old = remember { state.accountById[id] }
    val now = remember { old?.let { plainAmount(state.balanceOf(it)) }.orEmpty() }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(old?.kind ?: AccountKind.BANK) }
    var digits by rememberSaveable { mutableStateOf(old?.digits.orEmpty()) }
    var balance by rememberSaveable { mutableStateOf(now) }
    var color by rememberSaveable { mutableStateOf(old?.color ?: (state.accounts.size % 12)) }
    var inTotal by rememberSaveable { mutableStateOf(old?.inTotal ?: true) }
    var archived by rememberSaveable { mutableStateOf(old?.archived ?: false) }
    var asking by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    if (stopping && old != null) Confirm("Stop tracking ${old.name}?", "This removes the ${count(state.txs.count { (it.accountId == old.id || it.accountId == null && it.toAccountId == old.id) && (it.source == Source.SMS || it.source == Source.FILE) }, "transaction")} read for it. Ones you added yourself stay. You can track it again from Accounts.", "Stop tracking", { stopping = false }) { vm.stopTracking(old); done() }
    FormPage(if (old == null) "New account" else "Account", done, save = "Save account", canSave = name.isNotBlank(), actions = { if (old != null) IconButton({ asking = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete account") } }, onSave = {
        val base = old ?: Account(name = name)
        // A changed balance is a fresh starting point. Everything after now is added to it.
        val a = base.copy(name = name.trim(), kind = kind, digits = digits.split(',', ' ').map { d -> d.filter { it.isDigit() }.takeLast(4) }.filter { it.length >= 3 }.distinct().joinToString(",").ifEmpty { null }, color = color, inTotal = inTotal, archived = archived)
            .let { if (balance != now || old == null) it.copy(balance = Amounts.parse(balance) ?: 0, balanceAt = System.currentTimeMillis()) else it }
        vm.edit { save(a) }; done()
    }) {
        Chips(listOf(AccountKind.BANK to "Bank", AccountKind.CARD to "Card", AccountKind.WALLET to "Wallet", AccountKind.CASH to "Cash"), kind) { kind = it }
        Field("Name", name, { name = it })
        Field("Balance right now", balance, { balance = it }, number = true, helper = if (kind == AccountKind.CARD) "Use a minus sign for money you owe" else "Hisab keeps it current from here")
        if (kind != AccountKind.CASH) Field("Last 3 or 4 digits", digits, { digits = it }, helper = "How messages find this account. Add its debit card too, separated by a comma, such as 1234, 4321.")
        Heading("Colour")
        ColorRow(color) { color = it }
        SwitchLine("Count in the total", null, inTotal) { inTotal = it }
        SwitchLine("Hide this account", "Its transactions stay", archived) { archived = it }
        if (old != null) {
            Thin()
            val others = state.accounts.filter { it.id != old.id && !it.archived && it.kind != AccountKind.CASH }
            if (others.isNotEmpty()) Line("Combine with another account", subtitle = "For a debit card or a second name for the same account", tight = false, onClick = { joining = true })
            if (old.digits != null) Line("Stop tracking", subtitle = "Removes what was read for it and ignores its messages", tight = false, onClick = { stopping = true })
            if (joining) ChoiceDialog("Same money as", null, others.map { it.id to it.name }, { joining = false }) { joining = false; vm.join(old.id, it); done() }
        }
    }
    if (asking) Confirm("Delete this account?", "Its transactions stay, without an account.", "Delete account", { asking = false }) { vm.remove(old!!); done() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorRow(value: Int, onPick: (Int) -> Unit) {
    val names = listOf("Green", "Orange", "Blue", "Olive", "Purple", "Brown", "Mustard", "Indigo", "Rose", "Magenta", "Teal", "Grey")
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Edge - 6.dp), maxItemsInEachRow = 6) {
        markColors.indices.forEach { i ->
            Box(Modifier.weight(1f).height(52.dp).selectable(i == value, role = Role.RadioButton) { onPick(i) }.semantics { contentDescription = names[i] }, Alignment.Center) {
                Box(Modifier.size(if (i == value) 38.dp else 30.dp).then(if (i == value) Modifier.border(2.dp, LocalInk.current.ink, CircleShape).padding(5.dp) else Modifier).clip(CircleShape).background(markColor(i)))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditCategory(vm: HisabViewModel, state: AppState, id: Long, done: () -> Unit) {
    val old = remember { state.categoryById[id] }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(old?.type ?: TxType.EXPENSE) }
    var icon by rememberSaveable { mutableStateOf(old?.icon ?: "star") }
    var color by rememberSaveable { mutableStateOf(old?.color ?: 0) }
    var counts by rememberSaveable { mutableStateOf(old?.counts ?: true) }
    var archived by rememberSaveable { mutableStateOf(old?.archived ?: false) }
    var asking by remember { mutableStateOf(false) }
    val c = LocalInk.current
    val fallback = old?.key == "other" || old?.key == "income"
    FormPage(if (old == null) "New category" else "Category", done, save = "Save category", canSave = name.isNotBlank(), actions = { if (old != null && !fallback) IconButton({ asking = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete category") } }, onSave = {
        val cat = (old ?: Category(name = name, icon = icon, color = color, type = type, position = 1000)).copy(name = name.trim(), type = type, icon = icon, color = color, counts = counts, archived = archived)
        vm.edit { save(cat) }; done()
    }) {
        if (old == null) Chips(listOf(TxType.EXPENSE to "Spending", TxType.INCOME to "Income"), type) { type = it }
        Row(Modifier.padding(start = Edge), verticalAlignment = Alignment.CenterVertically) { Dot(iconOf(icon), markColor(color), 48.dp); Field("Name", name, { name = it }, Modifier.weight(1f)) }
        Heading("Colour")
        ColorRow(color) { color = it }
        Heading("Icon")
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = Edge - 6.dp), maxItemsInEachRow = 6) {
            iconSet.forEach { (key, image) ->
                Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(10.dp)).background(if (key == icon) c.wash else c.paper).selectable(key == icon, role = Role.RadioButton) { icon = key }, Alignment.Center) {
                    Icon(image, key, Modifier.size(24.dp), tint = if (key == icon) c.accent else c.soft)
                }
            }
            repeat((6 - iconSet.size % 6) % 6) { Spacer(Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(16.dp))
        if (type == TxType.EXPENSE) SwitchLine("Count as spending", "Turn this off for things like investments, so they don't use up your budget", counts) { counts = it }
        if (!fallback) SwitchLine("Hide this category", "Keeps past transactions, but you won't be offered it again", archived) { archived = it }
    }
    if (asking) Confirm("Delete ${old!!.name}?", "Its transactions move to \"${state.categories.firstOrNull { it.key == (if (old.type == TxType.EXPENSE) "other" else "income") }?.name}\". Budgets only for this category are deleted.", "Delete category", { asking = false }) { vm.remove(old); done() }
}

@Composable
fun EditRule(vm: HisabViewModel, state: AppState, id: Long, done: () -> Unit) {
    val old = remember { state.rules.firstOrNull { it.id == id } }
    var text by rememberSaveable { mutableStateOf(old?.text.orEmpty()) }
    var rename by rememberSaveable { mutableStateOf(old?.rename.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(old?.categoryId) }
    var skip by rememberSaveable { mutableStateOf(old?.skip ?: false) }
    FormPage(if (old == null) "New rule" else "Rule", done, save = "Save rule", canSave = text.trim().length >= 2 && (skip || category != null || rename.isNotBlank()), actions = { if (old != null) IconButton({ vm.edit { delete(old) }; done() }) { Icon(Icons.Outlined.DeleteOutline, "Delete rule") } }, onSave = {
        val r = Rule(id, text.trim(), category.takeIf { !skip }, rename.trim().ifEmpty { null }, skip); vm.edit { save(r) }; done()
    }) {
        Field("When the message or shop contains", text, { text = it }, helper = "Such as a shop name, a UPI ID or a phone number")
        SwitchLine("Leave it out", "Hisab won't tick matching transactions when you sync", skip) { skip = it }
        if (!skip) {
            Field("Call it", rename, { rename = it }, helper = "Optional. Replaces the name the bank uses.")
            Heading("Put it in")
            CategoryGrid(state, TxType.EXPENSE, setOfNotNull(category)) { category = if (category == it.id) null else it.id }
            Heading("Or, for money coming in")
            CategoryGrid(state, TxType.INCOME, setOfNotNull(category)) { category = if (category == it.id) null else it.id }
        }
    }
}
