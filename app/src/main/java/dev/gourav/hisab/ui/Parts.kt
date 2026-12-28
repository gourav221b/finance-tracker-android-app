package dev.gourav.hisab.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.gourav.hisab.core.Amounts
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.core.toDay
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Tx
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

val Edge = 22.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}, bottom: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = LocalInk.current.paper,
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.padding(start = if (onBack == null) Edge - 16.dp else 0.dp), style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } },
                actions = actions, colors = TopAppBarDefaults.topAppBarColors(containerColor = LocalInk.current.paper),
            )
        },
        bottomBar = bottom, content = content,
    )
}

/** A page whose content simply scrolls. */
@Composable
fun FormPage(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, save: String? = null, canSave: Boolean = true, onSave: () -> Unit = {}, aboveSave: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) =
    Page(title, onBack, actions, bottom = {
        if (save != null) Column(Modifier.background(LocalInk.current.paper).navigationBarsPadding()) {
            aboveSave()
            Button(onSave, Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp).height(52.dp), enabled = canSave, shape = RoundedCornerShape(12.dp)) { Text(save) }
        }
    }) { pad -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad).padding(bottom = 28.dp), content = content) }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = Edge, end = 10.dp, top = 26.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (action != null) TextButton(onAction) { Text(action) }
    }
}

@Composable
fun Thin() = HorizontalDivider(Modifier.padding(horizontal = Edge), thickness = 1.dp, color = LocalInk.current.line)

@Composable
fun Dot(icon: ImageVector, color: Color, size: Dp = 38.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color.copy(alpha = if (LocalInk.current.dark) 0.18f else 0.13f)), Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.52f), tint = color)
    }
}

/** The one list row used everywhere: a name, a quieter second line, and something on the right. */
@Composable
fun Line(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, onClick: (() -> Unit)? = null, tight: Boolean = LocalCompact.current,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = if (tight) 48.dp else 60.dp).padding(horizontal = Edge, vertical = if (tight) 4.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(12.dp)); trailing() }
    }
}

@Composable
fun SwitchLine(title: String, subtitle: String? = null, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = onChange).heightIn(min = 60.dp).padding(horizontal = Edge, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.soft)
        }
        Spacer(Modifier.width(14.dp))
        Switch(on, null, enabled = enabled, colors = SwitchDefaults.colors(uncheckedTrackColor = LocalInk.current.wash, uncheckedBorderColor = LocalInk.current.soft, uncheckedThumbColor = LocalInk.current.soft))
    }
}

@Composable
fun Value(text: String) = Text(text, Modifier.widthIn(max = 170.dp), style = MaterialTheme.typography.bodyMedium, color = LocalInk.current.accent, maxLines = 2, overflow = TextOverflow.Ellipsis)

/** A setting with a few possible answers. */
@Composable
fun <T> ChoiceLine(title: String, value: T, options: List<Pair<T, String>>, subtitle: String? = null, onChange: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Line(title, subtitle = subtitle, tight = false, onClick = { open = true }, trailing = { Value(options.firstOrNull { it.first == value }?.second ?: "Choose") })
    if (open) ChoiceDialog(title, value, options, { open = false }) { open = false; onChange(it) }
}

@Composable
fun <T> ChoiceDialog(title: String, value: T?, options: List<Pair<T, String>>, onClose: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onClose, title = { Text(title, style = MaterialTheme.typography.titleLarge) },
    text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            options.forEach { (v, label) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).selectable(v == value, role = Role.RadioButton) { onPick(v) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(v == value, null); Spacer(Modifier.width(12.dp)); Text(label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    },
    confirmButton = { TextButton(onClose) { Text("Cancel") } },
)

@Composable
fun TextLine(title: String, value: String, subtitle: String? = null, placeholder: String = "", number: Boolean = false, empty: String = "Not set", onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Line(title, subtitle = subtitle, tight = false, onClick = { open = true }, trailing = { Value(value.ifBlank { empty }) })
    if (open) {
        var text by rememberSaveable { mutableStateOf(value) }
        AlertDialog(
            onDismissRequest = { open = false }, title = { Text(title, style = MaterialTheme.typography.titleLarge) },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text(placeholder) }, keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text)) },
            confirmButton = { TextButton({ open = false; onChange(text.trim()) }) { Text("Save") } }, dismissButton = { TextButton({ open = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun MoneyLine(title: String, value: Long, subtitle: String? = null, onChange: (Long) -> Unit) = TextLine(
    title, if (value == 0L) "" else plainAmount(value), subtitle, "0", number = true, empty = "Off",
) { onChange((Amounts.parse(it) ?: 0).coerceAtLeast(0)) }

@Composable
fun Confirm(title: String, text: String, yes: String, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onClose, title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
    confirmButton = { TextButton({ onClose(); onYes() }) { Text(yes, color = LocalInk.current.alert) } }, dismissButton = { TextButton(onClose) { Text("Cancel") } },
)

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, number: Boolean = false, helper: String? = null, singleLine: Boolean = true) = OutlinedTextField(
    value, onChange, modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 6.dp), label = { Text(label) }, singleLine = singleLine, shape = RoundedCornerShape(10.dp),
    supportingText = helper?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
    keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text, capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
)

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val c = LocalInk.current
    val back by animateColorAsState(if (on) c.accent else Color.Transparent, label = "chip")
    Row(
        modifier.clip(RoundedCornerShape(10.dp)).background(back).border(1.dp, if (on) c.accent else c.line, RoundedCornerShape(10.dp))
            .selectable(on, role = Role.Tab, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = if (on) c.onAccent else c.soft); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (on) c.onAccent else c.ink, maxLines = 1)
    }
}

@Composable
fun <T> Chips(options: List<Pair<T, String>>, value: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, label) -> Chip(label, v == value) { onPick(v) } }
    }
}

/** One measure, one hue: how much of the whole this is. */
@Composable
fun Meter(fraction: Float, modifier: Modifier = Modifier, over: Boolean = false, height: Dp = 6.dp, color: Color? = null) {
    val c = LocalInk.current
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(3.dp)).background(c.line)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(RoundedCornerShape(3.dp)).background(if (over) c.alert else color ?: c.accent))
    }
}

@Composable
fun Empty(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 36.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = LocalInk.current.soft)
        if (action != null) { Spacer(Modifier.height(18.dp)); OutlinedButton(onAction, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, LocalInk.current.accent)) { Text(action) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(value: LocalDate, onClose: () -> Unit, onPick: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = value.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(onClose, confirmButton = {
        TextButton({ onClose(); state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } }) { Text("OK") }
    }, dismissButton = { TextButton(onClose) { Text("Cancel") } }) { DatePicker(state) }
}

@Composable
fun TxLine(tx: Tx, state: AppState, showDate: Boolean = false, onClick: () -> Unit) {
    val c = LocalInk.current
    val category = state.categoryById[tx.categoryId]
    val account = state.accountById[tx.accountId]
    val what = if (tx.type == TxType.TRANSFER) listOfNotNull(account?.name, state.accountById[tx.toAccountId]?.name).joinToString(" to ").ifEmpty { "Transfer" } else category?.name ?: "No category"
    val second = listOfNotNull(if (showDate) shortDay(tx.date.toDay()) else null, what, tx.note.ifBlank { null } ?: account?.name?.takeIf { tx.type != TxType.TRANSFER }).joinToString(", ")
    Line(
        tx.merchant.ifBlank { category?.name ?: "Transaction" }, subtitle = second, onClick = onClick,
        leading = { if (tx.type == TxType.TRANSFER) Dot(iconSet.getValue("repeat"), c.soft) else Dot(iconOf(category?.icon), markColor(category?.color ?: 11)) },
        trailing = {
            Text(
                LocalMoney.current.format(if (tx.type == TxType.EXPENSE) tx.amount else tx.amount, signed = tx.type == TxType.INCOME),
                style = figures, color = when (tx.type) { TxType.INCOME -> c.good; TxType.TRANSFER -> c.soft; else -> c.ink },
            )
        },
    )
}

// ---- Words for dates and amounts ----

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val dayMonthYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH)

fun shortDay(d: LocalDate, today: LocalDate = LocalDate.now()): String = d.format(if (d.year == today.year) dayMonth else dayMonthYear)
fun friendlyDay(d: LocalDate, today: LocalDate = LocalDate.now()): String = when {
    d == today -> "Today"
    d == today.minusDays(1) -> "Yesterday"
    d == today.plusDays(1) -> "Tomorrow"
    d.year == today.year -> d.format(weekday)
    else -> d.format(dayMonthYear)
}
fun ago(days: Long): String = when (days) { 0L -> "today"; 1L -> "yesterday"; else -> "$days days ago" }
fun count(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "$n $many"
fun clock(minutes: Int): String { val h = minutes / 60; return "${if (h % 12 == 0) 12 else h % 12}:${(minutes % 60).toString().padStart(2, '0')} ${if (h < 12) "am" else "pm"}" }
fun plainAmount(p: Long): String = if (p % 100 == 0L) (p / 100).toString() else "${p / 100}.${(p % 100).toString().padStart(2, '0')}"
