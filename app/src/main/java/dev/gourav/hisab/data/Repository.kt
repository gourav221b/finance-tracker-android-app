package dev.gourav.hisab.data

import android.content.Context
import androidx.room.withTransaction
import dev.gourav.hisab.core.Candidate
import dev.gourav.hisab.core.Categories
import dev.gourav.hisab.core.Dates
import dev.gourav.hisab.core.Found
import dev.gourav.hisab.core.FoundAccount
import dev.gourav.hisab.core.Match
import dev.gourav.hisab.core.Matcher
import dev.gourav.hisab.core.Merchants
import dev.gourav.hisab.core.Reminders
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.core.Verdict
import dev.gourav.hisab.core.toDay
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/** Everything the screens show, in one consistent snapshot. */
data class AppState(
    val txs: List<Tx>,
    val accounts: List<Account>,
    val categories: List<Category>,
    val budgets: List<Budget>,
    val rules: List<Rule>,
    val bills: List<Bill>,
    val logs: List<SyncLog>,
    val settings: Settings,
) {
    val categoryById = categories.associateBy { it.id }
    val accountById = accounts.associateBy { it.id }

    /** Transactions without the categories the person asked to leave out of totals. */
    val counted: List<Tx> = txs.filter { it.type != TxType.EXPENSE || categoryById[it.categoryId]?.counts != false }

    fun balanceOf(a: Account): Long = a.balance + txs.sumOf { t ->
        when {
            t.date <= a.balanceAt -> 0L
            t.accountId == a.id -> if (t.type == TxType.INCOME) t.amount else -t.amount
            t.toAccountId == a.id -> t.amount
            else -> 0L
        }
    }
}

/** One line on the review screen: what was read, whether it looks new, and what will be saved. */
data class ReviewItem(
    val verdict: Verdict, val merchant: String, val categoryId: Long?, val include: Boolean,
    /** Why it starts unticked and apart from the rest. Null for an ordinary payment. */
    val why: String? = null,
) {
    val candidate: Candidate get() = verdict.candidate
}

/** What the person decides about one account found in their messages. */
data class AccountChoice(
    val found: FoundAccount,
    /** The saved account this already is, if any. */
    val known: Long?,
    val track: Boolean,
    /** Key of another choice whose money this is, such as the account behind a debit card. */
    val sameAs: String? = null,
)

class Repository(private val context: Context, val db: HisabDb, val settingsStore: SettingsStore) {
    val dao = db.dao()

    val state: Flow<AppState> = combine(
        combine(dao.txs(), dao.accounts(), dao.categories(), ::Triple),
        combine(dao.budgets(), dao.rules(), dao.bills(), ::Triple),
        dao.logs(), settingsStore.flow,
    ) { (t, a, c), (b, r, bills), logs, s -> AppState(t, a, c, b, r, bills, logs, s) }.flowOn(Dispatchers.Default)

    suspend fun settings() = settingsStore.flow.first()

    suspend fun seed() {
        db.withTransaction {
            if (dao.categoriesNow().isEmpty()) {
                Categories.seeds.forEachIndexed { i, s -> dao.save(Category(key = s.key, name = s.name, icon = s.icon, color = s.color, type = s.type, counts = s.counts, position = i)) }
                dao.save(Account(name = "Cash", kind = AccountKind.CASH, color = 3))
            }
        }
        if (!settings().colorsSpread) {
            // Only touch colours that were never changed by hand.
            val shared = mapOf("education" to 11, "cash" to 3, "invest" to 2, "loans" to 5, "fees" to 11)
            dao.categoriesNow().filter { it.key != null && shared[it.key] == it.color }.forEach { c -> dao.save(c.copy(color = Categories.seeds.first { it.key == c.key }.color)) }
            settingsStore.update { it.copy(colorsSpread = true) }
        }
        if (settings().installedAt == 0L) settingsStore.update { it.copy(installedAt = System.currentTimeMillis()) }
    }

    /** Works out, for everything just read, whether it is new and which category it belongs to. */
    suspend fun review(read: List<Candidate>, categoryNames: Map<String, String> = emptyMap(), again: Boolean = false): List<ReviewItem> = withContext(Dispatchers.Default) {
        val everything = dao.txsNow()
        // Reading again replaces what earlier message syncs saved, so don't match against it.
        val txs = if (again) everything.filter { !fromMessages(it) } else everything
        val accounts = dao.accountsNow()
        val categories = dao.categoriesNow().filter { !it.archived }
        val rules = dao.rulesNow()
        val skipped = (if (again) emptyList() else dao.marks()).filter { it.startsWith("skip:") }.mapTo(HashSet()) { it.removePrefix("skip:") }
        val digits = accounts.associate { it.id to it.digits }
        val byKey = categories.associateBy { it.key }
        val byName = categories.associateBy { it.type to it.name.lowercase() }
        // What the person last chose for the same shop is a better guess than any word list.
        val learned = HashMap<Pair<TxType, String>, Long>()
        for (t in everything) t.categoryId?.let { learned.putIfAbsent(t.type to Merchants.key(t.merchant), it) }

        val halves = Found.ownTransfers(read) { known(it, accounts)?.id }
        val arrivals = halves.values.toSet()
        val found = read.mapIndexed { i, c ->
            val j = halves[i]
            when {
                j != null -> c.copy(type = TxType.TRANSFER, merchant = "Between your accounts", toHint = read[j].accountHint, toBank = read[j].bank)
                i in arrivals -> c.copy(aside = "The other half of a transfer between your accounts")
                else -> c
            }
        }
        val (before, fresh) = found.partition { it.fingerprint in skipped }
        val verdicts = Matcher.check(fresh, txs, { digits[it] }) + before.map { Verdict(it, Match.SAVED) }
        verdicts.sortedByDescending { it.candidate.date }.map { v ->
            val c = v.candidate
            val hay = (c.merchant + " " + c.raw).lowercase()
            val rule = rules.firstOrNull { it.text.isNotBlank() && hay.contains(it.text.trim().lowercase()) }
            val merchant = rule?.rename?.takeIf { it.isNotBlank() } ?: c.merchant
            val category = when {
                c.type == TxType.TRANSFER -> null
                rule?.categoryId != null && categories.any { it.id == rule.categoryId && it.type == c.type } -> rule.categoryId
                else -> categoryNames[c.fingerprint]?.let { byName[c.type to it.lowercase()]?.id }
                    ?: learned[c.type to Merchants.key(c.merchant)]?.takeIf { id -> categories.any { it.id == id } && c.merchant !in GENERIC }
                    ?: (Categories.guess(c.merchant, c.type).takeIf { it != "other" && it != "income" } ?: Categories.guess(c.raw.take(400), c.type).takeIf { c.source == Source.FILE })?.let { byKey[it]?.id }
                    ?: byKey[if (c.type == TxType.EXPENSE) "other" else "income"]?.id
            }
            ReviewItem(v, merchant, category, include = v.match == Match.NEW && rule?.skip != true && c.aside == null, why = c.aside ?: "You have a rule to leave this out".takeIf { rule?.skip == true })
        }
    }

    /** Saves the chosen items as one batch and returns how many were added. */
    suspend fun commit(
        items: List<ReviewItem>, label: String, source: Source, forceAccount: Long? = null, again: Boolean = false,
        /** Where the next sync should start from, when something was held back. */
        resumeAt: Long? = null,
    ): List<Tx> = withContext(Dispatchers.IO) {
        val settings = settings()
        val now = System.currentTimeMillis()
        val chosen = items.filter { it.include }
        val added = db.withTransaction {
            val touched = if (again) dao.txsNow().filter(::fromMessages).flatMap { listOfNotNull(it.accountId, it.toAccountId) }.toSet() else emptySet()
            if (again) {
                dao.deleteFromMessages()
                dao.forgetSkippedMessages()
            }
            val batch = dao.insert(SyncLog(at = now, label = label, source = source, found = items.size, added = chosen.size))
            val accounts = dao.accountsNow().toMutableList()
            val newest = HashMap<Long, Candidate>()
            fun note(account: Long?, c: Candidate) {
                if (account != null && c.balance != null && c.date >= (newest[account]?.date ?: 0)) newest[account] = c
            }
            val txs = chosen.map { item ->
                val c = item.candidate
                val account = forceAccount ?: accountFor(c, accounts, settings)
                note(account, c)
                val transfer = c.type == TxType.TRANSFER
                val other = c.toHint?.let { known(c.copy(accountHint = it, bank = c.toBank), accounts)?.id }
                Tx(
                    type = c.type, amount = c.amount, date = c.date, merchant = item.merchant, categoryId = item.categoryId,
                    // A card bill arrives at the card, so the card is where the money went.
                    accountId = if (transfer && c.inward) null else account, toAccountId = if (transfer && c.inward) account else other,
                    ref = c.ref, source = c.source, fingerprint = c.fingerprint, raw = c.raw, batchId = batch,
                )
            }
            dao.insert(txs)
            // Rows that were already saved still carry a balance worth knowing.
            items.filter { it.verdict.match != Match.NEW }.forEach { note(forceAccount ?: known(it.candidate, accounts)?.id, it.candidate) }
            for ((id, c) in newest) accounts.firstOrNull { it.id == id }?.let { a ->
                // A statement balance is the one at the close of its day.
                val at = if (source == Source.FILE) minOf(Dates.millis(c.date.toDay(), LocalTime.of(23, 59)), now) else c.date
                if (at > a.balanceAt) dao.save(a.copy(balance = c.balance!!, balanceAt = at))
            }
            // Accounts that only ever held messages which are now left out have nothing in them any more.
            if (touched.isNotEmpty()) {
                val used = dao.txsNow().flatMap { listOfNotNull(it.accountId, it.toAccountId) }.toSet()
                dao.accountsNow().filter { it.id in touched && it.id !in used && it.digits != null }.forEach { dao.delete(it) }
            }
            // Unticked new items were seen and turned down, so don't offer them again.
            items.filter { !it.include && it.verdict.match == Match.NEW }.forEach { dao.mark(Mark("skip:" + it.candidate.fingerprint)) }
            txs
        }
        settingsStore.update { it.copy(lastSync = now, lastSmsSync = if (source == Source.SMS) resumeAt ?: now else it.lastSmsSync) }
        added
    }

    private fun known(c: Candidate, accounts: List<Account>): Account? = c.accountHint?.let { hint ->
        accounts.firstOrNull { it.digits != null && Matcher.sameHint(it.digits, hint) && (it.bank == null || c.bank == null || it.bank == c.bank) }
    }

    private suspend fun accountFor(c: Candidate, accounts: MutableList<Account>, settings: Settings): Long? {
        val hint = c.accountHint ?: return accounts.filter { it.bank != null && it.bank == c.bank && !it.archived }.singleOrNull()?.id
        known(c, accounts)?.let { return it.id }
        // A statement or a pasted message was handed over on purpose. For the inbox, the person chooses first.
        if (c.fingerprint.startsWith("sms:") && (!settings.makeAccounts || c.aside != null || settings.isLeftOut(c.bank, hint))) return null
        val card = Regex("(?i)\\bcard\\b").containsMatchIn(c.raw) && !Regex("(?i)\\ba/c\\b|debit card|withdrawn").containsMatchIn(c.raw)
        val fresh = Account(name = "${c.bank ?: if (card) "Card" else "Account"} $hint", kind = if (card) AccountKind.CARD else AccountKind.BANK, digits = hint, bank = c.bank, color = accounts.size % 12)
        return dao.save(fresh).also { accounts.add(fresh.copy(id = it)) }
    }

    /** Drops messages about accounts the person doesn't track. */
    fun keep(found: List<Candidate>, s: Settings) = found.filter { !s.isLeftOut(it.bank, it.accountHint) }

    /** True for an ordinary payment on an account the person hasn't been asked about. */
    suspend fun unfamiliar(found: List<Candidate>, s: Settings): Set<Candidate> {
        val accounts = dao.accountsNow()
        return found.filterTo(HashSet()) { it.accountHint != null && it.aside == null && known(it, accounts) == null && !s.isLeftOut(it.bank, it.accountHint) }
    }

    suspend fun accountChoices(found: List<Candidate>): List<AccountChoice> = withContext(Dispatchers.Default) {
        val s = settings()
        val accounts = dao.accountsNow()
        val seen = Found.accounts(found)
        val unnamed = found.filter { it.accountHint == null && it.aside == null }
        fun knownId(f: FoundAccount) = accounts.firstOrNull { a -> a.digits != null && Matcher.sameHint(a.digits, f.digits) && (a.bank == null || f.bank == null || a.bank == f.bank) }?.id
        seen.map { f ->
            val known = knownId(f)
            // A debit card spends from the bank account, so suggest that when there is only one it could be.
            val behind = if (f.debitCard) seen.filter { it.bank == f.bank && !it.card && !it.debitCard && it.payments > 0 }.singleOrNull() else null
            AccountChoice(f, known, track = f.payments > 0 && !s.isLeftOut(f.bank, f.digits), sameAs = behind?.key)
        } + if (unnamed.isEmpty()) emptyList() else listOf(
            AccountChoice(FoundAccount(null, "", unnamed.size, 0, unnamed.maxOf { it.date }, card = false, debitCard = false, unnamed.maxBy { it.date }.raw), null, track = !s.isLeftOut(null, null)),
        )
    }

    /** Carries out the choices: makes, joins and drops accounts, and remembers what to leave out. */
    suspend fun choose(choices: List<AccountChoice>) = db.withTransaction {
        val ids = HashMap<String, Long>()
        for (c in choices.filter { it.track && it.sameAs == null && it.found.digits.isNotEmpty() }) {
            val f = c.found
            ids[f.key] = c.known ?: dao.save(Account(name = f.name, kind = if (f.card) AccountKind.CARD else AccountKind.BANK, digits = f.digits, bank = f.bank, color = dao.accountsNow().size % 12))
        }
        for (c in choices.filter { it.track && it.sameAs != null }) {
            val into = ids[c.sameAs] ?: continue
            if (c.known != null && c.known != into) join(c.known, into) else if (c.known == null) dao.accountsNow().first { it.id == into }.let { dao.save(it.copy(digits = addDigits(it.digits, c.found.digits))) }
        }
        choices.filter { !it.track && it.known != null && it.known !in ids.values }.forEach { drop(it.known!!) }
        settingsStore.update { s ->
            fun chosenNow(line: String) = line.split('|', limit = 2).let { (b, d) -> choices.any { c -> if (d.isEmpty()) c.found.digits.isEmpty() else c.found.digits.isNotEmpty() && Matcher.sameHint(d, c.found.digits) && (b.isEmpty() || c.found.bank == null || b == c.found.bank) } }
            val lines = s.leftOut.lines().filter { '|' in it && !chosenNow(it) } + choices.filter { !it.track }.map { it.found.key }
            s.copy(leftOut = lines.distinct().joinToString("\n"), accountsChosen = true)
        }
    }

    private fun addDigits(have: String?, more: String?) = (have.orEmpty().split(',') + more.orEmpty().split(',')).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",").ifEmpty { null }

    /** Treats two accounts as one. Everything from the first moves into the second. */
    suspend fun join(from: Long, into: Long) = db.withTransaction {
        val all = dao.accountsNow()
        val a = all.firstOrNull { it.id == from }
        val b = all.firstOrNull { it.id == into }
        if (a != null && b != null && a.id != b.id) {
            dao.moveAccount(from, into)
            dao.moveToAccount(from, into)
            val latest = if (a.balanceAt > b.balanceAt && a.kind == b.kind) a else b
            dao.save(b.copy(digits = addDigits(b.digits, a.digits), bank = b.bank ?: a.bank, balance = latest.balance, balanceAt = latest.balanceAt))
            dao.delete(a)
        }
    }

    private suspend fun drop(id: Long) {
        dao.deleteReadFor(id)
        dao.clearAccount(id)
        dao.clearToAccount(id)
        dao.accountsNow().firstOrNull { it.id == id }?.let { dao.delete(it) }
    }

    /** Removes an account with everything read for it, and leaves its messages out from now on. */
    suspend fun stopTracking(account: Account) = db.withTransaction {
        drop(account.id)
        val lines = account.digits.orEmpty().split(',').filter { it.isNotBlank() }.map { "${account.bank.orEmpty()}|${it.trim()}" }
        settingsStore.update { s -> s.copy(leftOut = (s.leftOut.lines().filter { it.isNotBlank() } + lines).distinct().joinToString("\n")) }
    }

    suspend fun undo(log: SyncLog) = db.withTransaction {
        dao.deleteBatch(log.id)
        dao.save(log.copy(undone = true))
        Unit
    }

    suspend fun save(tx: Tx, always: Boolean = false) = db.withTransaction {
        dao.save(tx)
        if (always && tx.merchant.isNotBlank() && tx.categoryId != null) {
            dao.rulesNow().filter { it.text.equals(tx.merchant, true) }.forEach { dao.delete(it) }
            dao.save(Rule(text = tx.merchant, categoryId = tx.categoryId))
            val key = Merchants.key(tx.merchant)
            dao.txsNow().filter { it.type == tx.type && it.id != tx.id && Merchants.key(it.merchant) == key }.forEach { dao.save(it.copy(categoryId = tx.categoryId)) }
        }
    }

    suspend fun delete(tx: Tx) = db.withTransaction {
        dao.delete(tx)
        tx.fingerprint?.let { dao.mark(Mark("skip:$it")) }
        Unit
    }

    suspend fun delete(account: Account) = db.withTransaction { dao.clearAccount(account.id); dao.clearToAccount(account.id); dao.delete(account) }

    suspend fun delete(category: Category) = db.withTransaction {
        val other = dao.categoriesNow().firstOrNull { it.key == (if (category.type == TxType.EXPENSE) "other" else "income") && it.id != category.id }
        dao.moveCategory(category.id, other?.id)
        dao.deleteRulesFor(category.id)
        dao.budgetsNow().filter { it.categoryIds?.contains(category.id) == true }.forEach { b ->
            val rest = b.categoryIds!! - category.id
            // An empty list means "all spending", which is not what this budget was for.
            if (rest.isEmpty()) dao.delete(b) else dao.save(b.copy(categories = rest.joinToString(",")))
        }
        dao.delete(category)
    }

    /** Gives every built-in category its original colour back. */
    suspend fun resetColors() = db.withTransaction {
        dao.categoriesNow().forEach { c -> Categories.seeds.firstOrNull { it.key == c.key }?.let { dao.save(c.copy(color = it.color)) } }
    }

    /** Records a bill as paid and moves it on to its next date. */
    suspend fun payBill(bill: Bill) = db.withTransaction {
        dao.save(Tx(type = TxType.EXPENSE, amount = bill.amount, date = System.currentTimeMillis(), merchant = bill.name, categoryId = bill.categoryId, accountId = bill.accountId, source = Source.BILL))
        moveOn(bill)
    }

    suspend fun moveOn(bill: Bill) {
        val next = Reminders.next(LocalDate.ofEpochDay(bill.dueDay), bill.repeats, bill.anchorDay)
        if (next == null) dao.delete(bill) else dao.save(bill.copy(dueDay = next.toEpochDay()))
    }

    /** Read from the phone's inbox, as opposed to pasted in by hand. */
    private fun fromMessages(t: Tx) = t.source == Source.SMS && t.fingerprint?.startsWith("sms:") == true

    companion object { private val GENERIC = setOf("Payment", "Money received") }
}
