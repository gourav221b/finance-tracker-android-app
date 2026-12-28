package dev.gourav.hisab.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.toDay
import dev.gourav.hisab.data.AccountChoice
import dev.gourav.hisab.data.AccountKind
import dev.gourav.hisab.data.AppState
import java.time.LocalDate

/** Shown when messages name accounts Hisab hasn't been told about: which of these are yours to track? */
@Composable
fun PickAccounts(vm: HisabViewModel, state: AppState, back: () -> Unit, go: (String) -> Unit) {
    val current by vm.picking.collectAsStateWithLifecycle()
    var last by remember { mutableStateOf(current) }
    if (current != null) last = current
    val p = last ?: return
    var choices by remember(p) { mutableStateOf(p.choices) }
    var joining by remember { mutableStateOf<Int?>(null) }
    val c = LocalInk.current
    val today = LocalDate.now()
    fun name(a: AccountChoice) = when {
        a.found.digits.isEmpty() -> "No account named"
        else -> state.accountById[a.known]?.name ?: a.found.name
    }
    fun set(i: Int, a: AccountChoice) {
        val key = choices[i].found.key
        // Nothing can stay joined to an account that isn't tracked, or that is itself part of another.
        choices = choices.mapIndexed { n, x -> if (n == i) a else if (x.sameAs == key && (!a.track || a.sameAs != null)) x.copy(sameAs = null) else x }
    }
    val on = choices.count { it.track && it.sameAs == null && it.found.digits.isNotEmpty() }

    Page("Which accounts are yours?", back, bottom = {
        Column(Modifier.background(c.raised).navigationBarsPadding().padding(horizontal = Edge, vertical = 12.dp)) {
            Button({ vm.choose(choices, go, back) }, Modifier.fillMaxWidth().height(52.dp), enabled = current != null && choices.any { it.track }, shape = RoundedCornerShape(12.dp)) {
                Text(if (on == 0) "Continue" else "Track ${count(on, "account")}")
            }
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Text("Your messages mention these. Hisab tracks the ones you leave on and ignores the rest. You can change this later in Accounts.", Modifier.padding(horizontal = Edge, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge, color = c.soft) }
            itemsIndexed(choices, key = { _, a -> a.found.key }) { i, a ->
                val f = a.found
                val icon = if (f.card) AccountKind.CARD else AccountKind.BANK
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().toggleable(a.track, role = Role.Switch) { set(i, a.copy(track = it, sameAs = if (it) a.sameAs else null)) }.padding(horizontal = Edge, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (f.digits.isEmpty()) iconSet.getValue("dots") else accountIcon(icon), if (a.track) c.accent else c.soft)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(name(a), style = MaterialTheme.typography.titleSmall)
                            Text("${count(f.payments, "payment")}, latest ${shortDay(f.latest.toDay(), today)}" + if (f.debitCard) ". Debit card" else if (f.card) ". Credit card" else "", style = MaterialTheme.typography.bodyMedium, color = c.soft)
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(a.track, null)
                    }
                    Column(Modifier.padding(start = Edge + 52.dp, end = Edge)) {
                        Text("\u201C${f.sample.replace(Regex("\\s+"), " ")}\u201D", style = MaterialTheme.typography.bodySmall, color = c.soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val saved = if (a.known == null) 0 else state.txs.count { it.accountId == a.known && (it.source == Source.SMS || it.source == Source.FILE) }
                        AnimatedVisibility(!a.track && saved > 0) { Text("${count(saved, "saved transaction")} will be removed.", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = c.alert) }
                        val others = choices.filter { it.track && it.sameAs == null && it.found.key != f.key && it.found.digits.isNotEmpty() }
                        if (a.track && f.digits.isNotEmpty() && others.isNotEmpty()) Text(
                            a.sameAs?.let { k -> "Same money as ${choices.firstOrNull { it.found.key == k }?.let(::name)}. Change" } ?: "Same money as another account?",
                            Modifier.clickable(role = Role.Button) { joining = i }.padding(vertical = 10.dp), style = MaterialTheme.typography.labelMedium, color = c.accent,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Thin()
                }
            }
        }
    }
    joining?.let { i ->
        val a = choices[i]
        ChoiceDialog("${name(a)} is", a.sameAs, listOf<Pair<String?, String>>(null to "Its own account") + choices.filter { it.track && it.sameAs == null && it.found.key != a.found.key && it.found.digits.isNotEmpty() }.map { it.found.key to "The same money as ${name(it)}" }, { joining = null }) { set(i, a.copy(sameAs = it)); joining = null }
    }
}
