package dev.gourav.hisab.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.gourav.hisab.App
import dev.gourav.hisab.core.ColumnMap
import dev.gourav.hisab.core.ImportException
import dev.gourav.hisab.core.Match
import dev.gourav.hisab.core.ParsedStatement
import dev.gourav.hisab.core.SmsParser
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.StatementParser
import dev.gourav.hisab.data.AccountChoice
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.HisabDao
import dev.gourav.hisab.data.ReviewItem
import dev.gourav.hisab.data.Settings
import dev.gourav.hisab.data.SyncLog
import dev.gourav.hisab.data.Tx
import dev.gourav.hisab.sync.Files
import dev.gourav.hisab.sync.NeedsPassword
import dev.gourav.hisab.sync.Opened
import dev.gourav.hisab.sync.Schedule
import dev.gourav.hisab.sync.SmsInbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Something that has been read and is waiting for the person to check it. */
data class Session(
    val label: String, val source: Source, val items: List<ReviewItem> = emptyList(), val account: Long? = null,
    val opened: Opened? = null, val sheet: Int = 0, val columns: ColumnMap = ColumnMap(), val monthFirst: Boolean? = null, val skippedRows: Int = 0,
    /** True when this replaces what earlier message syncs saved. */
    val again: Boolean = false,
)

/** Accounts found in the messages, waiting for the person to say which to track. */
class Picking(val found: List<dev.gourav.hisab.core.Candidate>, val choices: List<AccountChoice>, val again: Boolean)

class Notice(val text: String, val action: String? = null, val onAction: () -> Unit = {})

class HisabViewModel(app: Application) : AndroidViewModel(app) {
    private val hisab = app as App
    val repo = hisab.repo
    val state: StateFlow<AppState?> = repo.state.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val session = MutableStateFlow<Session?>(null)
    val picking = MutableStateFlow<Picking?>(null)
    val busy = MutableStateFlow<String?>(null)
    /** Set while a locked PDF waits for its password. The Boolean is true after a wrong attempt. */
    val locked = MutableStateFlow<Pair<Uri, Boolean>?>(null)
    private val noticeChannel = Channel<Notice>(Channel.BUFFERED)
    val notices = noticeChannel.receiveAsFlow()

    init {
        viewModelScope.launch {
            repo.seed()
            Schedule.apply(hisab, repo.settings(), restart = false)
        }
    }

    fun say(text: String, action: String? = null, onAction: () -> Unit = {}) { noticeChannel.trySend(Notice(text, action, onAction)) }

    fun settings(change: (Settings) -> Settings) = viewModelScope.launch {
        val before = repo.settings()
        repo.settingsStore.update(change)
        val after = repo.settings()
        if (before.remindAt != after.remindAt || before.autoSyncHours != after.autoSyncHours) Schedule.apply(hisab, after, restart = true)
        if (before.dailyLimit != after.dailyLimit) hisab.alerts.afterChange()
    }

    /** Small saves from the editing screens. */
    fun edit(block: suspend HisabDao.() -> Unit) = viewModelScope.launch { repo.dao.block(); hisab.alerts.afterChange() }

    fun save(tx: Tx, always: Boolean) = viewModelScope.launch { repo.save(tx, always); hisab.alerts.afterChange(if (tx.id == 0L) listOf(tx) else emptyList()) }

    fun delete(tx: Tx) = viewModelScope.launch {
        repo.delete(tx)
        say("Transaction deleted", "Undo") { viewModelScope.launch { repo.dao.save(tx) } }
    }

    fun recolor(category: dev.gourav.hisab.data.Category, color: Int) = viewModelScope.launch { repo.dao.save(category.copy(color = color)) }
    fun resetColors() = viewModelScope.launch { repo.resetColors(); say("Original colours are back") }

    fun markPaid(bill: dev.gourav.hisab.data.Bill) = viewModelScope.launch {
        repo.payBill(bill)
        say("${bill.name} recorded as paid")
        hisab.alerts.afterChange()
    }

    fun stopTracking(account: dev.gourav.hisab.data.Account) = viewModelScope.launch { repo.stopTracking(account); say("${account.name} is no longer tracked") }
    fun join(from: Long, into: Long) = viewModelScope.launch { repo.join(from, into); say("Accounts combined") }
    fun trackAgain(line: String) = viewModelScope.launch {
        repo.settingsStore.update { s -> s.copy(leftOut = s.leftOut.lines().filter { it != line }.joinToString("\n")) }
        say("It will be offered the next time you read messages")
    }

    fun remove(account: dev.gourav.hisab.data.Account) = viewModelScope.launch { repo.delete(account) }
    fun remove(category: dev.gourav.hisab.data.Category) = viewModelScope.launch { repo.delete(category) }

    private fun work(label: String, block: suspend () -> Unit) {
        if (busy.value != null) return
        busy.value = label
        viewModelScope.launch {
            try { block() } catch (e: ImportException) { say(e.message ?: "That didn't work.") } finally { busy.value = null }
        }
    }

    /** Reads the inbox. When an account is new to Hisab, the person chooses what to track before anything else. */
    fun readMessages(since: Long?, again: Boolean = false, go: (String) -> Unit) = work("Reading messages") {
        val s = repo.settings()
        val found = SmsInbox.read(hisab, since ?: SmsInbox.resumeFrom(s), s)
        val choices = repo.accountChoices(found)
        val ask = !s.makeAccounts && (again || !s.accountsChosen || repo.unfamiliar(found, s).isNotEmpty())
        when {
            !ask || choices.isEmpty() -> proceed(found, again, go)
            // With a single account there is nothing to choose.
            choices.size == 1 && choices[0].known == null && choices[0].track && !again -> { repo.choose(choices); proceed(found, again, go) }
            else -> { picking.value = Picking(found, choices, again); go("pick") }
        }
    }

    /** Reads every message once more with today's rules and choices. What is saved now stays until the result is accepted. */
    fun readAgain(go: (String) -> Unit) = viewModelScope.launch {
        val oldest = repo.dao.txsNow().filter { it.source == Source.SMS }.minOfOrNull { it.date } ?: Long.MAX_VALUE
        readMessages(minOf(oldest - 60_000, System.currentTimeMillis() - 90 * SmsInbox.DAY), again = true, go)
    }

    fun choose(choices: List<AccountChoice>, go: (String) -> Unit, onNothing: () -> Unit) = work("Sorting payments") {
        val p = picking.value ?: return@work
        repo.choose(choices)
        proceed(p.found, p.again, go, onNothing)
        picking.value = null
    }

    private suspend fun proceed(found: List<dev.gourav.hisab.core.Candidate>, again: Boolean, go: (String) -> Unit, onNothing: () -> Unit = {}) {
        val kept = repo.keep(found, repo.settings())
        offer(Session("Messages", Source.SMS, again = again), repo.review(kept, again = again), go, if (found.isEmpty()) "No bank messages found for these dates." else "Up to date. Everything in your messages is already here.", onNothing)
    }

    fun readPasted(text: String, go: (String) -> Unit) = work("Reading") {
        val now = System.currentTimeMillis()
        // Messages pasted together are separated by blank lines.
        val found = text.split(Regex("\\n\\s*\\n")).mapNotNull { SmsParser.parse("", it, now) }.ifEmpty { listOfNotNull(SmsParser.parse("", text, now)) }
        if (found.isEmpty()) throw ImportException("No payment found in that text. Paste the whole message from your bank.")
        // Reading the same text again must not add it again, so leave the time out of its identity.
        val stable = found.map { it.copy(fingerprint = "paste:" + SmsParser.hash(it.raw)) }
        offer(Session("Pasted message", Source.SMS), repo.review(stable), go, "This payment is already in Hisab.")
    }

    private suspend fun offer(base: Session, items: List<ReviewItem>, go: (String) -> Unit, nothing: String, onNothing: () -> Unit = {}) {
        val inbox = base.label == "Messages"
        val aside = items.count { it.verdict.match == Match.NEW && it.why != null }
        val useful = items.any { it.verdict.match == Match.LIKELY_SAME || it.verdict.match == Match.NEW && it.why == null }
        val ready = base.copy(items = items)
        if (!useful && !base.again && (inbox || aside == 0)) {
            val now = System.currentTimeMillis()
            repo.settingsStore.update { it.copy(lastSync = now, lastSmsSync = if (inbox) now else it.lastSmsSync) }
            if (aside == 0) say(nothing) else say("Up to date. ${count(aside, "message")} left out, not everyday payments.", "Show") { session.value = ready; go("review") }
            onNothing()
            return
        }
        if (inbox && !base.again && !repo.settings().reviewFirst && repo.settings().lastSync > 0) { commit(ready); onNothing() } else { session.value = ready; go("review") }
    }

    fun openFile(uri: Uri, password: String? = null, go: (String) -> Unit) {
        if (busy.value != null) return
        busy.value = "Opening file"
        viewModelScope.launch {
            try {
                val opened = Files.open(hisab, uri, password)
                locked.value = null
                val columns = opened.tables.firstOrNull()?.let { StatementParser.detect(it) } ?: ColumnMap()
                session.value = Session(opened.name, Source.FILE, opened = opened, columns = columns)
                rebuild()
                go("review")
            } catch (e: NeedsPassword) {
                locked.value = uri to e.wrong
            } catch (e: ImportException) {
                say(e.message ?: "That file couldn't be read.")
            } finally { busy.value = null }
        }
    }

    fun columns(sheet: Int, map: ColumnMap, monthFirst: Boolean?) = viewModelScope.launch {
        val s = session.value ?: return@launch
        session.value = s.copy(sheet = sheet, columns = if (sheet != s.sheet) StatementParser.detect(s.opened!!.tables[sheet]) else map, monthFirst = monthFirst)
        rebuild()
    }

    private suspend fun rebuild() {
        val s = session.value ?: return
        val opened = s.opened ?: return
        val parsed: ParsedStatement = opened.pdf ?: withContext(Dispatchers.Default) {
            if (s.columns.usable) StatementParser.parse(opened.tables[s.sheet], s.columns, s.monthFirst) else ParsedStatement(emptyList(), 0, null)
        }
        val names = parsed.rows.mapNotNull { r -> r.categoryName?.let { r.candidate.fingerprint to it } }.toMap()
        session.value = s.copy(items = repo.review(parsed.rows.map { it.candidate }, names), skippedRows = parsed.skipped)
    }

    fun change(index: Int, item: ReviewItem) = session.update { s -> s?.copy(items = s.items.toMutableList().also { it[index] = item }) }
    fun changeAll(include: Boolean) = session.update { s -> s?.copy(items = s.items.map { if (it.verdict.match == Match.NEW && it.why == null) it.copy(include = include) else it }) }
    fun account(id: Long?) = session.update { it?.copy(account = id) }

    fun commit(s: Session) = viewModelScope.launch {
        val added = repo.commit(s.items, s.label, s.source, s.account, s.again)
        session.value = null
        val log = repo.dao.logsNow().maxByOrNull { it.id }
        // Setup shows the result on its next step.
        if (added.isEmpty() || repo.settings().onboarded) say(if (added.isEmpty()) "Nothing added" else "${count(added.size, "transaction")} added", if (added.isEmpty() || log == null || s.again) null else "Undo") { log?.let(::undo) }
        hisab.alerts.afterChange(added)
    }

    fun undo(log: SyncLog) = viewModelScope.launch { repo.undo(log); say("Removed what that sync added") }

    fun export(uri: Uri, csv: Boolean) = work("Saving") {
        val text = if (csv) hisab.backup.csv() else hisab.backup.export()
        withContext(Dispatchers.IO) { hisab.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } } ?: throw ImportException("Hisab couldn't write to that place.")
        say(if (csv) "Spreadsheet saved" else "Backup saved")
    }

    fun restore(uri: Uri) = work("Restoring") {
        val text = withContext(Dispatchers.IO) { hisab.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } } ?: throw ImportException("Hisab couldn't open that file.")
        hisab.backup.restore(text)
        repo.seed()
        Schedule.apply(hisab, repo.settings(), restart = true)
        say("Backup restored")
    }
}
