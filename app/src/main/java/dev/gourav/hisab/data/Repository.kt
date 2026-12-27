package dev.gourav.hisab.data

import android.content.Context
import androidx.room.withTransaction
import dev.gourav.hisab.core.Candidate
import dev.gourav.hisab.core.Categories
import dev.gourav.hisab.core.Dates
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
data class ReviewItem(val verdict: Verdict, val merchant: String, val categoryId: Long?, val include: Boolean) {
    val candidate: Candidate get() = verdict.candidate
}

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
                Categories.seeds.forEachIndexed { i, s -> dao.save(Category(key = s.key, name = s.name, icon = s.icon, color = s.color, type = s.type, position = i)) }
                dao.save(Account(name = "Cash", kind = AccountKind.CASH, color = 3))
            }
        }
        if (settings().installedAt == 0L) settingsStore.update { it.copy(installedAt = System.currentTimeMillis()) }
    }

    /** Works out, for everything just read, whether it is new and which category it belongs to. */
    suspend fun review(found: List<Candidate>, categoryNames: Map<String, String> = emptyMap()): List<ReviewItem> = withContext(Dispatchers.Default) {
        val txs = dao.txsNow()
        val accounts = dao.accountsNow()
        val categories = dao.categoriesNow().filter { !it.archived }
        val rules = dao.rulesNow()
        val skipped = dao.marks().filter { it.startsWith("skip:") }.mapTo(HashSet()) { it.removePrefix("skip:") }
        val digits = accounts.associate { it.id to it.digits }
        val byKey = categories.associateBy { it.key }
        val byName = categories.associateBy { it.type to it.name.lowercase() }
        // What the person last chose for the same shop is a better guess than any word list.
        val learned = HashMap<Pair<TxType, String>, Long>()
        for (t in txs) t.categoryId?.let { learned.putIfAbsent(t.type to Merchants.key(t.merchant), it) }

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
            ReviewItem(v, merchant, category, include = v.match == Match.NEW && rule?.skip != true)
        }
    }

    /** Saves the chosen items as one batch and returns how many were added. */
    suspend fun commit(items: List<ReviewItem>, label: String, source: Source, forceAccount: Long? = null): List<Tx> = withContext(Dispatchers.IO) {
        val settings = settings()
        val now = System.currentTimeMillis()
        val chosen = items.filter { it.include }
        val added = db.withTransaction {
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
                val bill = c.type == TxType.TRANSFER
                Tx(
                    type = c.type, amount = c.amount, date = c.date, merchant = item.merchant, categoryId = item.categoryId,
                    // A bill payment arrives at the card, so the card is where the money went.
                    accountId = if (bill && source == Source.SMS) null else account, toAccountId = if (bill && source == Source.SMS) account else null,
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
            // Unticked new items were seen and turned down, so don't offer them again.
            items.filter { !it.include && it.verdict.match == Match.NEW }.forEach { dao.mark(Mark("skip:" + it.candidate.fingerprint)) }
            txs
        }
        settingsStore.update { it.copy(lastSync = now, lastSmsSync = if (source == Source.SMS) now else it.lastSmsSync) }
        added
    }

    private fun known(c: Candidate, accounts: List<Account>): Account? = c.accountHint?.let { hint ->
        accounts.firstOrNull { it.digits != null && Matcher.sameHint(it.digits, hint) && (it.bank == null || c.bank == null || it.bank == c.bank) }
    }

    private suspend fun accountFor(c: Candidate, accounts: MutableList<Account>, settings: Settings): Long? {
        val hint = c.accountHint ?: return accounts.filter { it.bank != null && it.bank == c.bank && !it.archived }.singleOrNull()?.id
        known(c, accounts)?.let { return it.id }
        if (!settings.makeAccounts) return null
        val card = Regex("(?i)\\bcard\\b").containsMatchIn(c.raw) && !Regex("(?i)\\ba/c\\b|debit card|withdrawn").containsMatchIn(c.raw)
        val fresh = Account(name = "${c.bank ?: if (card) "Card" else "Account"} $hint", kind = if (card) AccountKind.CARD else AccountKind.BANK, digits = hint, bank = c.bank, color = accounts.size % 12)
        return dao.save(fresh).also { accounts.add(fresh.copy(id = it)) }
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

    /** Records a bill as paid and moves it on to its next date. */
    suspend fun payBill(bill: Bill) = db.withTransaction {
        dao.save(Tx(type = TxType.EXPENSE, amount = bill.amount, date = System.currentTimeMillis(), merchant = bill.name, categoryId = bill.categoryId, accountId = bill.accountId, source = Source.BILL))
        moveOn(bill)
    }

    suspend fun moveOn(bill: Bill) {
        val next = Reminders.next(LocalDate.ofEpochDay(bill.dueDay), bill.repeats, bill.anchorDay)
        if (next == null) dao.delete(bill) else dao.save(bill.copy(dueDay = next.toEpochDay()))
    }

    companion object { private val GENERIC = setOf("Payment", "Money received") }
}
