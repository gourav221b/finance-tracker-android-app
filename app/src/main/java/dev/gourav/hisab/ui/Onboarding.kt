package dev.gourav.hisab.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.gourav.hisab.core.Amounts
import dev.gourav.hisab.core.Insights
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Budget
import java.time.LocalDate

private const val INTRO = 0
private const val PAYMENTS = 1
private const val LIMIT = 2
private const val REMINDERS = 3

/**
 * The first few minutes with Hisab: one decision on each screen, one main button that says what it does,
 * and a skip in the same place every time.
 */
@Composable
fun Onboarding(vm: HisabViewModel, state: AppState, go: (String) -> Unit, done: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(INTRO) }
    var seen by rememberSaveable { mutableIntStateOf(0) }
    // Finishing and restoring a backup both end here.
    LaunchedEffect(state.settings.onboarded) { if (state.settings.onboarded) done() }
    // Payments were just saved, so this step is complete. Going back to it later stays put.
    LaunchedEffect(step, state.txs.size) { if (step == PAYMENTS && state.txs.size > seen) { seen = state.txs.size; step = LIMIT } }
    BackHandler(step > INTRO) { step-- }

    AnimatedContent(
        step, label = "step",
        transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            (slideInHorizontally(tween(240)) { it / 8 * way } + fadeIn(tween(240))) togetherWith fadeOut(tween(100))
        },
    ) { at ->
        when (at) {
            INTRO -> Intro(vm) { step = PAYMENTS }
            PAYMENTS -> Payments(vm, go, back = { step = INTRO }) { step = LIMIT }
            LIMIT -> Limit(vm, state, back = { step = PAYMENTS }) { step = REMINDERS }
            else -> Reminders(vm, state) { step = LIMIT }
        }
    }
}

/** The shape every step shares: where you are, the question, the answer, and what to press. */
@Composable
private fun Step(
    number: Int, required: String, title: String, text: String, back: () -> Unit, main: String, canMain: Boolean = true, onMain: () -> Unit, skip: String, onSkip: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalInk.current
    Column(Modifier.fillMaxSize().background(c.paper).systemBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 10.dp, end = Edge), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Row(Modifier.weight(1f).padding(horizontal = 8.dp).semantics(mergeDescendants = true) { contentDescription = "Step $number of 3" }, Arrangement.spacedBy(6.dp)) {
                (1..3).forEach { Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (it <= number) c.accent else c.line)) }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 14.dp, bottom = 20.dp)) {
            Text("Step $number of 3, $required", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.labelLarge, color = c.accent)
            Spacer(Modifier.height(10.dp))
            Text(title, Modifier.padding(horizontal = Edge).semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text(text, Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.bodyLarge, color = c.soft)
            Spacer(Modifier.height(22.dp))
            content()
        }
        Actions(main, canMain, onMain, skip, onSkip)
    }
}

@Composable
private fun Actions(main: String, canMain: Boolean, onMain: () -> Unit, second: String, onSecond: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(top = 10.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Button(onMain, Modifier.fillMaxWidth().height(56.dp), enabled = canMain, shape = RoundedCornerShape(14.dp)) { Text(main, style = MaterialTheme.typography.titleMedium) }
        TextButton(onSecond, Modifier.fillMaxWidth().padding(top = 4.dp).height(48.dp)) { Text(second) }
    }
}

@Composable
private fun Intro(vm: HisabViewModel, next: () -> Unit) {
    val c = LocalInk.current
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::restore) }
    Column(Modifier.fillMaxSize().background(c.paper).systemBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // A month of days, the same picture the home screen draws from real spending.
            Canvas(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(top = 44.dp).height(132.dp)) {
                val days = listOf(.30f, .52f, .22f, .66f, .40f, .18f, .46f, .74f, .34f, .56f, .26f, .94f, 0f, 0f, 0f, 0f)
                val gap = size.width / days.size
                val w = 7.dp.toPx()
                days.forEachIndexed { i, v ->
                    val x = gap * (i + .5f)
                    val base = size.height - w
                    val color = when { v == 0f -> c.line; i == 11 -> c.accent; else -> c.accent.copy(alpha = .28f) }
                    drawLine(color, Offset(x, base), Offset(x, base - (v * (base - w)).coerceAtLeast(.01f)), w, StrokeCap.Round)
                }
            }
            Text("Know what's left to spend", Modifier.padding(horizontal = Edge).padding(top = 34.dp).semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(18.dp))
            Point(Icons.Outlined.Sms, "Finds your payments in bank messages and statements")
            Point(Icons.Outlined.CalendarToday, "Tells you what you can spend each day")
            Point(Icons.Outlined.Lock, "Keeps everything on this phone, with no internet access")
        }
        Text("Three short steps. You can skip any of them.", Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = c.soft, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Actions("Get started", true, next, "Restore a backup instead") { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
    }
}

@Composable
private fun Point(icon: ImageVector, text: String) = Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
    Dot(icon, LocalInk.current.accent, 40.dp)
    Spacer(Modifier.width(14.dp))
    Text(text, style = MaterialTheme.typography.bodyLarge)
}

private enum class From { MESSAGES, STATEMENT }

@Composable
private fun Payments(vm: HisabViewModel, go: (String) -> Unit, back: () -> Unit, skip: () -> Unit) {
    var from by rememberSaveable { mutableStateOf(From.MESSAGES) }
    val reader = rememberReader(vm, go)
    Step(
        1, "recommended", "Bring in your payments", "Pick one way to start. You can use the other later.", back,
        main = if (from == From.MESSAGES) "Read my messages" else "Choose a file", onMain = { if (from == From.MESSAGES) reader.messages(null) else reader.file() },
        skip = "Skip, I'll add payments myself", onSkip = skip,
    ) {
        Option(Icons.Outlined.Sms, "Bank messages", "Finds payments from the last 3 months. Quickest way to start.", from == From.MESSAGES) { from = From.MESSAGES }
        Option(Icons.Outlined.UploadFile, "A statement", "Excel, CSV or PDF from your bank, or your own spreadsheet.", from == From.STATEMENT) { from = From.STATEMENT }
        Spacer(Modifier.height(14.dp))
        Text("What happens next", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.titleSmall)
        Text(
            if (from == From.MESSAGES) "Android asks for permission to read SMS. Then you choose which accounts to track and check what Hisab found. Nothing is saved until you say so."
            else "You pick the file. Then you see what Hisab found, and nothing is saved until you say so.",
            Modifier.padding(horizontal = Edge).padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft,
        )
    }
}

@Composable
private fun Option(icon: ImageVector, title: String, text: String, on: Boolean, onPick: () -> Unit) {
    val c = LocalInk.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 6.dp).clip(shape).background(if (on) c.wash else c.raised).border(if (on) 2.dp else 1.dp, if (on) c.accent else c.line, shape)
            .selectable(on, role = Role.RadioButton, onClick = onPick).heightIn(min = 84.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(26.dp), tint = if (on) c.accent else c.soft)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(3.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = c.soft)
        }
        Spacer(Modifier.width(10.dp))
        RadioButton(on, null)
    }
}

@Composable
private fun Limit(vm: HisabViewModel, state: AppState, back: () -> Unit, next: () -> Unit) {
    val c = LocalInk.current
    val money = LocalMoney.current
    val today = LocalDate.now()
    val old = state.budgets.firstOrNull { it.categoryIds == null && it.span == Span.MONTH }
    var amount by rememberSaveable { mutableStateOf(old?.let { plainAmount(it.amount) }.orEmpty()) }
    val value = Amounts.parse(amount) ?: 0
    val cal = state.settings.calendar
    val month = remember(state.settings, today) { cal.period(Span.MONTH, today) }
    val spent = remember(state, month) { Insights.spent(Insights.inside(state.counted, month)) }
    // Only whole months count. The third month back is usually cut short by how far messages were read.
    val usual = remember(state, month) {
        val past = (1..2).map { Insights.spent(Insights.inside(state.counted, cal.shift(month, -it))) }.filter { it > 0 }
        if (past.isEmpty()) 0L else (past.sum() / past.size + 49_999) / 50_000 * 50_000
    }
    Step(
        2, "optional", "Set a monthly limit", "Hisab uses it to work out what's left and what you can spend each day.", back,
        main = "Set limit", canMain = value > 0, onMain = { vm.edit { save((old ?: Budget(name = "Everything", amount = value)).copy(amount = value)) }; next() },
        skip = "Skip for now", onSkip = next,
    ) {
        if (state.txs.isNotEmpty()) Row(Modifier.padding(horizontal = Edge).padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(20.dp), tint = c.good)
            Spacer(Modifier.width(8.dp))
            Text("${count(state.txs.size, "payment")} added", style = MaterialTheme.typography.titleSmall, color = c.good)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Edge).clip(RoundedCornerShape(14.dp)).background(c.raised).border(1.dp, if (value > 0) c.accent else c.line, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(money.symbol, style = MaterialTheme.typography.displaySmall, color = c.soft)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                if (amount.isEmpty()) Text("Amount", style = MaterialTheme.typography.displaySmall, color = c.soft.copy(alpha = .55f))
                BasicTextField(
                    amount, { t -> if (t.length <= 10 && t.all { it.isDigit() }) amount = t }, Modifier.fillMaxWidth().semantics { contentDescription = "Monthly limit" },
                    textStyle = MaterialTheme.typography.displaySmall.copy(color = c.ink), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), cursorBrush = SolidColor(c.accent),
                )
            }
        }
        val hint = when {
            value == 0L -> null
            spent > value -> "You've already spent ${money.format(spent)} this month, which is more than this."
            spent > 0 -> "You've spent ${money.format(spent)} this month, so ${money.format(value - spent)} is left."
            else -> "That's about ${money.format(value / month.days)} a day."
        }
        if (hint != null) Text(hint, Modifier.padding(horizontal = Edge).padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = c.soft)
        if (usual > 0 && value != usual) OutlinedButton({ amount = plainAmount(usual) }, Modifier.padding(horizontal = Edge).padding(top = 12.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) { Text("Use ${money.format(usual)}, what you usually spend") }
        Spacer(Modifier.height(18.dp))
        ChoiceLine("Month starts on", state.settings.monthStart, (1..28).map { it to "The ${ordinal(it)}" }, "Pick your payday to plan from salary to salary") { v -> vm.settings { it.copy(monthStart = v) } }
        CurrencyLine(vm, state)
    }
}

@Composable
private fun Reminders(vm: HisabViewModel, state: AppState, back: () -> Unit) {
    val c = LocalInk.current
    var days by rememberSaveable { mutableIntStateOf(state.settings.remindAfter) }
    fun finish(on: Boolean) { vm.settings { it.copy(onboarded = true, remindSync = on, remindAfter = days) } }
    // Whatever Android's answer is, setup is finished. Settings shows how to turn notifications on later.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish(true) }
    Step(
        3, "optional", "Get a nudge to sync", "Hisab only knows about new payments after a sync. It can remind you when it has been a while, and warn you near your limit.", back,
        main = "Turn on reminders", onMain = { if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else finish(true) },
        skip = "Skip and finish", onSkip = { finish(false) },
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge).clip(RoundedCornerShape(16.dp)).background(c.raised).border(1.dp, c.line, RoundedCornerShape(16.dp)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Dot(Icons.Outlined.Sms, c.accent, 36.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Not synced for ${count(days, "day")}", style = MaterialTheme.typography.titleSmall)
                Text("New transactions are waiting in your messages.", style = MaterialTheme.typography.bodyMedium, color = c.soft)
            }
        }
        Spacer(Modifier.height(22.dp))
        Text("Remind me after", Modifier.padding(horizontal = Edge), style = MaterialTheme.typography.titleSmall)
        Chips((listOf(1, 3, 5, 7) + days).distinct().sorted().map { it to count(it, "day") }, days) { days = it }
        Text("Around ${clock(state.settings.remindAt)}, then daily until you sync. You can change this in Settings.", Modifier.padding(horizontal = Edge).padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = c.soft)
    }
}
