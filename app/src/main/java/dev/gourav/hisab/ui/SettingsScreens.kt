package dev.gourav.hisab.ui

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import dev.gourav.hisab.BuildConfig
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Category
import dev.gourav.hisab.data.HomePart
import dev.gourav.hisab.data.Palette
import dev.gourav.hisab.data.ThemeMode
import dev.gourav.hisab.sync.Notifier
import java.time.LocalDate

@Composable
private fun SettingsPage(title: String, nav: NavHostController, content: @Composable ColumnScope.() -> Unit) = FormPage(title, { nav.popBackStack() }, content = content)

@Composable
fun SettingsHome(state: AppState, nav: NavHostController) = SettingsPage("Settings", nav) {
    val s = state.settings
    @Composable fun go(title: String, about: String, route: String) = Line(title, subtitle = about, tight = false, onClick = { nav.navigate(route) })
    go("Look", "Colours, dark mode, spacing", "settings/look")
    go("Home screen", "What shows and in what order", "settings/home")
    go("Money and dates", "Currency, month start, default account", "settings/money")
    Thin()
    go("Accounts", count(state.accounts.count { !it.archived }, "account"), "accounts")
    go("Categories", "${count(state.categories.count { !it.archived }, "category", "categories")}, add or change any", "categories")
    go("Rules", if (state.rules.isEmpty()) "Teach Hisab how to sort your payments" else count(state.rules.size, "rule"), "rules")
    Thin()
    go("Syncing and reminders", if (s.remindSync) "Reminds you after ${count(s.remindAfter, "day")} without a sync" else "Reminder off", "settings/sync")
    go("Alerts", "Budgets, large payments, bills, weekly summary", "settings/alerts")
    go("Privacy", if (s.lock) "Locked with your screen lock" else "App lock, hide from recent apps", "settings/privacy")
    go("Backup and export", "Save a copy or make a spreadsheet", "settings/backup")
    Text("Hisab ${BuildConfig.VERSION_NAME}, made by Gourav", Modifier.padding(horizontal = Edge, vertical = 24.dp), style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft)
}

@Composable
fun LookSettings(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Look", nav) {
    val s = state.settings
    val c = LocalInk.current
    Chips(listOf(ThemeMode.SYSTEM to "Follow phone", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), s.theme) { v -> vm.settings { it.copy(theme = v) } }
    Heading("Colour")
    val options = listOf(
        Triple(Palette.NEEL, "Neel, indigo", Color(0xFF3D4F9F)), Triple(Palette.CHA, "Cha, tea green", Color(0xFF35684A)), Triple(Palette.PADMA, "Padma, lotus pink", Color(0xFF96416B)),
        Triple(Palette.SHIULI, "Shiuli, jasmine orange", Color(0xFFA84A12)), Triple(Palette.KASH, "Kash, quiet grey", Color(0xFF3F4E5C)),
    ) + if (Build.VERSION.SDK_INT >= 31) listOf(Triple(Palette.WALLPAPER, "From your wallpaper", Color(0xFF8A8FA3))) else emptyList()
    options.forEach { (p, name, color) ->
        val on = s.palette == p
        Row(Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) { vm.settings { it.copy(palette = p) } }.padding(horizontal = Edge, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).then(if (on) Modifier.border(2.dp, c.ink, CircleShape).padding(5.dp) else Modifier.padding(3.dp)).clip(CircleShape).background(color))
            Spacer(Modifier.width(16.dp)); Text(name, style = MaterialTheme.typography.bodyLarge)
        }
    }
    Heading("Details")
    SwitchLine("Pure black in dark mode", "Easier on OLED screens", s.black) { v -> vm.settings { it.copy(black = v) } }
    SwitchLine("Tighter lists", "Fits more on the screen", s.compact) { v -> vm.settings { it.copy(compact = v) } }
}

private val partNames = mapOf(HomePart.DAYS to "Day by day", HomePart.BUDGETS to "Budgets", HomePart.BILLS to "Coming up", HomePart.ACCOUNTS to "Accounts", HomePart.RECENT to "Latest transactions")

@Composable
fun HomeSettings(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Home screen", nav) {
    val parts = state.settings.homeParts
    fun put(list: List<HomePart>) = vm.settings { it.copy(homeParts = list) }
    Text("What's left to spend always stays on top.", Modifier.padding(horizontal = Edge, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge, color = LocalInk.current.soft)
    (parts + (HomePart.entries - parts.toSet())).forEach { p ->
        val at = parts.indexOf(p)
        val name = partNames.getValue(p)
        Row(Modifier.fillMaxWidth().padding(start = Edge, end = Edge).height(60.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = if (at >= 0) LocalInk.current.ink else LocalInk.current.soft)
            if (at >= 0) {
                IconButton({ put(parts.toMutableList().apply { add(at - 1, removeAt(at)) }) }, enabled = at > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Move $name up") }
                IconButton({ put(parts.toMutableList().apply { add(at + 1, removeAt(at)) }) }, enabled = at < parts.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Move $name down") }
            }
            Spacer(Modifier.width(8.dp))
            Switch(at >= 0, { on -> put(if (on) parts + p else parts - p) }, Modifier.semantics { contentDescription = "Show $name" })
        }
    }
}

@Composable
fun CurrencyLine(vm: HisabViewModel, state: AppState) = ChoiceLine(
    "Currency", state.settings.symbol, listOf("₹" to "₹ Rupee", "$" to "$ Dollar", "€" to "€ Euro", "£" to "£ Pound", "৳" to "৳ Taka", "AED " to "AED Dirham", "S$" to "S$ Singapore dollar", "¥" to "¥ Yen").let { l -> if (l.any { it.first == state.settings.symbol }) l else l + (state.settings.symbol to state.settings.symbol) },
) { v -> vm.settings { it.copy(symbol = v, lakh = v == "₹" || v == "৳") } }

@Composable
fun MoneySettings(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Money and dates", nav) {
    val s = state.settings
    CurrencyLine(vm, state)
    TextLine("Another symbol", s.symbol, "Type any currency sign") { v -> if (v.isNotBlank()) vm.settings { it.copy(symbol = v.take(5)) } }
    ChoiceLine("Number style", s.lakh, listOf(true to "12,34,567", false to "1,234,567")) { v -> vm.settings { it.copy(lakh = v) } }
    SwitchLine("Show paise", null, s.paise) { v -> vm.settings { it.copy(paise = v) } }
    Thin()
    ChoiceLine("Month starts on", s.monthStart, (1..28).map { it to "The ${ordinal(it)}" }, "Budgets and totals follow this") { v -> vm.settings { it.copy(monthStart = v) } }
    ChoiceLine("Week starts on", s.weekStart, java.time.DayOfWeek.entries.map { d -> d.value to d.name.lowercase().replaceFirstChar { it.uppercase() } }) { v -> vm.settings { it.copy(weekStart = v) } }
    ChoiceLine("Year starts in", s.yearStart, listOf(1 to "January", 4 to "April, the financial year")) { v -> vm.settings { it.copy(yearStart = v) } }
    Thin()
    ChoiceLine("Usual account", s.defaultAccount, listOf(0L to "The one used last") + state.accounts.filter { !it.archived }.map { it.id to it.name }, "Picked for you when you add something") { v -> vm.settings { it.copy(defaultAccount = v) } }
}

/** Asks for notification permission the first time a reminder is switched on. */
@Composable
private fun rememberAskToNotify(): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return { if (Build.VERSION.SDK_INT >= 33 && !Notifier.allowed(context)) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

@Composable
private fun NotifyWarning() {
    val context = LocalContext.current
    if (!Notifier.allowed(context)) Line("Notifications are off", subtitle = "Turn them on in your phone's settings, or reminders can't reach you", tight = false, onClick = {
        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
    }, trailing = { Value("Turn on") })
}

@Composable
fun SyncSettings(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Syncing and reminders", nav) {
    val s = state.settings
    val context = LocalContext.current
    val ask = rememberAskToNotify()
    NotifyWarning()
    SwitchLine("Remind me to sync", "Says how many days it has been", s.remindSync) { v -> vm.settings { it.copy(remindSync = v) }; if (v) ask() }
    if (s.remindSync) {
        ChoiceLine("After", s.remindAfter, listOf(1, 2, 3, 4, 5, 7, 10, 14, 30).let { if (s.remindAfter in it) it else it + s.remindAfter }.map { it to "${count(it, "day")} without a sync" }) { v -> vm.settings { it.copy(remindAfter = v) } }
        ChoiceLine("Then", s.remindEvery, listOf(1 to "Every day until I sync", 2 to "Every 2 days", 3 to "Every 3 days", 7 to "Once a week")) { v -> vm.settings { it.copy(remindEvery = v) } }
        Line("Time of day", subtitle = "Also used for bills and summaries. Your phone may shift it by a few minutes.", tight = false, onClick = {
            TimePickerDialog(context, { _, h, m -> vm.settings { it.copy(remindAt = h * 60 + m) } }, s.remindAt / 60, s.remindAt % 60, false).show()
        }, trailing = { Value(clock(s.remindAt)) })
    }
    Heading("Reading messages")
    SwitchLine("Check before saving", "Shows what was found so you can correct it first", s.reviewFirst) { v -> vm.settings { it.copy(reviewFirst = v) } }
    ChoiceLine("Read by itself", s.autoSyncHours, listOf(0 to "Off", 6 to "Every 6 hours", 12 to "Twice a day", 24 to "Once a day"), "Adds new payments in the background without asking. Needs message permission.") { v -> vm.settings { it.copy(autoSyncHours = v) }; if (v > 0) ask() }
    SwitchLine("Only business senders", "Ignores payment messages that come from a phone number", s.businessOnly) { v -> vm.settings { it.copy(businessOnly = v) } }
    SwitchLine("Add new accounts without asking", "Otherwise Hisab asks the first time a new account appears", s.makeAccounts) { v -> vm.settings { it.copy(makeAccounts = v) } }
    TextLine("Senders to ignore", s.ignoredSenders, "Separate them with commas", "PAYTM, AMAZON", empty = "None") { v -> vm.settings { it.copy(ignoredSenders = v) } }
}

@Composable
fun AlertSettings(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Alerts", nav) {
    val s = state.settings
    val ask = rememberAskToNotify()
    NotifyWarning()
    SwitchLine("Budget levels", "Each budget has its own percentages. Set them in Plan.", s.budgetAlerts) { v -> vm.settings { it.copy(budgetAlerts = v) }; if (v) ask() }
    SwitchLine("Heading over budget", "Warns you early when your pace is too fast", s.paceAlerts && s.budgetAlerts, enabled = s.budgetAlerts) { v -> vm.settings { it.copy(paceAlerts = v) } }
    MoneyLine("Daily limit", s.dailyLimit, "Alerts you when one day goes past this") { v -> vm.settings { it.copy(dailyLimit = v) }; ask() }
    MoneyLine("Large payment", s.largeAmount, "Alerts you when a payment is at least this much") { v -> vm.settings { it.copy(largeAmount = v) }; ask() }
    SwitchLine("Bills", "Each bill has its own reminder day", s.billAlerts) { v -> vm.settings { it.copy(billAlerts = v) }; if (v) ask() }
    SwitchLine("Weekly summary", "One line about your last week", s.weeklySummary) { v -> vm.settings { it.copy(weeklySummary = v) }; if (v) ask() }
}

@Composable
fun PrivacySettings(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Privacy", nav) {
    val s = state.settings
    val context = LocalContext.current
    val can = Build.VERSION.SDK_INT >= 28 && remember { BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) } == BiometricManager.BIOMETRIC_SUCCESS
    SwitchLine("Lock Hisab", if (can) "Asks for your fingerprint, face or PIN" else "Set a screen lock on your phone first", s.lock, enabled = can || s.lock) { v -> vm.settings { it.copy(lock = v) } }
    SwitchLine("Hide in recent apps", "Also blocks screenshots", s.secure) { v -> vm.settings { it.copy(secure = v) } }
    SwitchLine("Hide amounts", "Same as the eye on the home screen", s.hidden) { v -> vm.settings { it.copy(hidden = v) } }
    Heading("What Hisab can see")
    Text("Hisab reads messages only when you sync, or on the schedule you choose. It keeps the ones about payments and ignores the rest. It has no internet permission, so nothing can be sent anywhere.", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyLarge, color = LocalInk.current.soft)
}

@Composable
fun BackupSettings(vm: HisabViewModel, nav: NavHostController) = SettingsPage("Backup and export", nav) {
    val today = LocalDate.now()
    var asking by remember { mutableStateOf(false) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { uri -> vm.export(uri, false) } }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { uri -> vm.export(uri, true) } }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::restore) }
    Text("Your records live only on this phone. Save a backup now and then, and before you change phones.", Modifier.padding(horizontal = Edge, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge, color = LocalInk.current.soft)
    Line("Save a backup", subtitle = "Everything, including settings. The file isn't encrypted, so keep it somewhere private.", tight = false, onClick = { backup.launch("hisab-backup-$today.json") })
    Line("Restore a backup", subtitle = "Replaces what's on this phone", tight = false, onClick = { asking = true })
    Line("Export a spreadsheet", subtitle = "All transactions as CSV, for Excel or Google Sheets", tight = false, onClick = { csv.launch("hisab-$today.csv") })
    if (asking) Confirm("Replace everything?", "The backup takes the place of every transaction, budget and setting now in Hisab. This can't be undone.", "Choose a backup", { asking = false }) { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
}

@Composable
fun Accounts(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Accounts", nav) {
    state.accounts.forEach { a ->
        Line(a.name, subtitle = listOfNotNull(a.digits?.let { "Ends in ${it.replace(",", " and ")}" }, if (a.archived) "Hidden" else null, if (!a.inTotal) "Not in the total" else null).joinToString(", "), onClick = { nav.navigate("account/${a.id}") },
            leading = { Dot(accountIcon(a.kind), markColor(a.color)) }, trailing = { Text(LocalMoney.current.format(state.balanceOf(a)), style = figures) })
    }
    Line("Add an account", onClick = { nav.navigate("account/0") }, leading = { Dot(iconSet.getValue("star"), LocalInk.current.accent) })
    val out = state.settings.leftOut.lines().filter { '|' in it }
    if (out.isNotEmpty()) {
        Heading("Not tracked")
        Text("Messages about these are ignored.", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft)
        out.forEach { line ->
            val (bank, digits) = line.split('|', limit = 2)
            Line(if (digits.isEmpty()) "Messages that name no account" else "${bank.ifEmpty { "Account" }} $digits", trailing = { androidx.compose.material3.TextButton({ vm.trackAgain(line) }) { Text("Track") } })
        }
    }
}

@Composable
fun CategoriesScreen(vm: HisabViewModel, state: AppState, nav: NavHostController) = SettingsPage("Categories", nav) {
    var coloring by remember { mutableStateOf<Category?>(null) }
    var resetting by remember { mutableStateOf(false) }
    Text("Tap an icon to change its colour. Tap a name for everything else.", Modifier.padding(horizontal = Edge, vertical = 6.dp), style = MaterialTheme.typography.bodyLarge, color = LocalInk.current.soft)
    listOf(TxType.EXPENSE to "Spending", TxType.INCOME to "Income").forEach { (type, title) ->
        Heading(title, action = if (type == TxType.EXPENSE) "New category" else null) { nav.navigate("category/0") }
        state.categories.filter { it.type == type }.forEach { c ->
            Line(c.name, subtitle = listOfNotNull(if (c.archived) "Hidden" else null, if (!c.counts) "Not counted as spending" else null).joinToString(", "), onClick = { nav.navigate("category/${c.id}") }, leading = {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Change colour", role = Role.Button) { coloring = c }.semantics { contentDescription = "Colour of ${c.name}" }, Alignment.Center) { Dot(iconOf(c.icon), markColor(c.color), 42.dp) }
            })
        }
    }
    androidx.compose.material3.TextButton({ resetting = true }, Modifier.padding(start = 10.dp, top = 12.dp)) { Text("Use the original colours") }
    coloring?.let { c -> CategoryColorDialog(state, c, { coloring = null }) { vm.recolor(c, it); coloring = null } }
    if (resetting) Confirm("Use the original colours?", "Built-in categories go back to the colours they came with. Categories you made keep theirs.", "Use original colours", { resetting = false }) { vm.resetColors() }
}

@Composable
fun Rules(state: AppState, nav: NavHostController) = SettingsPage("Rules", nav) {
    if (state.rules.isEmpty()) Empty("No rules yet", "A rule sorts, renames or leaves out payments that contain some text. Hisab also makes one when you choose \"Always use this\" on a transaction.", "Make a rule") { nav.navigate("rule/0") }
    else {
        state.rules.forEach { r ->
            Line(r.text, subtitle = if (r.skip) "Leave out" else listOfNotNull(state.categoryById[r.categoryId]?.name, r.rename?.let { "called $it" }).joinToString(", "), onClick = { nav.navigate("rule/${r.id}") })
        }
        Line("Add a rule", onClick = { nav.navigate("rule/0") }, leading = { Dot(iconSet.getValue("star"), LocalInk.current.accent) })
    }
}
