package dev.gourav.hisab.data

import androidx.room.withTransaction
import dev.gourav.hisab.core.ImportException
import dev.gourav.hisab.core.Repeats
import dev.gourav.hisab.core.Source
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.core.toDay
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/** Saves everything to one readable file, and brings it back. */
class Backup(private val repo: Repository) {
    private fun obj(vararg p: Pair<String, Any?>) = JSONObject().apply { p.forEach { (k, v) -> if (v != null) put(k, if (v is Enum<*>) v.name else v) } }
    private fun <T> List<T>.json(f: (T) -> JSONObject) = JSONArray().also { a -> forEach { a.put(f(it)) } }
    private fun JSONObject.str(k: String) = if (isNull(k)) null else getString(k)
    private fun JSONObject.lng(k: String) = if (isNull(k)) null else getLong(k)
    private fun <T> JSONObject.rows(k: String, f: (JSONObject) -> T): List<T> = optJSONArray(k)?.let { a -> List(a.length()) { f(a.getJSONObject(it)) } } ?: emptyList()

    suspend fun export(): String {
        val d = repo.dao
        val settings = JSONObject().apply { SettingsStore.write(repo.settings()).forEach { (k, v) -> put(k, v) } }
        return obj(
            "app" to "hisab", "format" to 1, "settings" to settings,
            "accounts" to d.accountsNow().json { obj("id" to it.id, "name" to it.name, "kind" to it.kind, "digits" to it.digits, "bank" to it.bank, "balance" to it.balance, "balanceAt" to it.balanceAt, "color" to it.color, "inTotal" to it.inTotal, "archived" to it.archived) },
            "categories" to d.categoriesNow().json { obj("id" to it.id, "key" to it.key, "name" to it.name, "icon" to it.icon, "color" to it.color, "type" to it.type, "counts" to it.counts, "archived" to it.archived, "position" to it.position) },
            "transactions" to d.txsNow().json { obj("id" to it.id, "type" to it.type, "amount" to it.amount, "date" to it.date, "merchant" to it.merchant, "note" to it.note, "category" to it.categoryId, "account" to it.accountId, "toAccount" to it.toAccountId, "ref" to it.ref, "source" to it.source, "fingerprint" to it.fingerprint, "raw" to it.raw, "batch" to it.batchId) },
            "budgets" to d.budgetsNow().json { obj("id" to it.id, "name" to it.name, "categories" to it.categories, "amount" to it.amount, "span" to it.span, "levels" to it.levels, "rollover" to it.rollover) },
            "rules" to d.rulesNow().json { obj("id" to it.id, "text" to it.text, "category" to it.categoryId, "rename" to it.rename, "skip" to it.skip) },
            "bills" to d.billsNow().json { obj("id" to it.id, "name" to it.name, "amount" to it.amount, "category" to it.categoryId, "account" to it.accountId, "due" to it.dueDay, "anchor" to it.anchorDay, "repeats" to it.repeats, "remind" to it.remindBefore) },
            "syncs" to d.logsNow().json { obj("id" to it.id, "at" to it.at, "label" to it.label, "source" to it.source, "found" to it.found, "added" to it.added, "undone" to it.undone) },
            "skipped" to JSONArray(d.marks().filter { it.startsWith("skip:") }),
        ).toString()
    }

    /** Replaces everything on the phone. The file is read in full first, so a bad file changes nothing. */
    suspend fun restore(text: String) {
        val o = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.optString("app") == "hisab" } ?: throw ImportException("This isn't a Hisab backup.")
        if (o.optInt("format") > 1) throw ImportException("This backup is from a newer version of Hisab. Update the app first.")
        try {
            val accounts = o.rows("accounts") { Account(it.getLong("id"), it.getString("name"), AccountKind.valueOf(it.getString("kind")), it.str("digits"), it.str("bank"), it.getLong("balance"), it.getLong("balanceAt"), it.getInt("color"), it.getBoolean("inTotal"), it.getBoolean("archived")) }
            val categories = o.rows("categories") { Category(it.getLong("id"), it.str("key"), it.getString("name"), it.getString("icon"), it.getInt("color"), TxType.valueOf(it.getString("type")), it.getBoolean("counts"), it.getBoolean("archived"), it.getInt("position")) }
            val txs = o.rows("transactions") { Tx(it.getLong("id"), TxType.valueOf(it.getString("type")), it.getLong("amount"), it.getLong("date"), it.getString("merchant"), it.optString("note"), it.lng("category"), it.lng("account"), it.lng("toAccount"), it.str("ref"), Source.valueOf(it.getString("source")), it.str("fingerprint"), it.optString("raw"), it.lng("batch")) }
            val budgets = o.rows("budgets") { Budget(it.getLong("id"), it.getString("name"), it.getString("categories"), it.getLong("amount"), Span.valueOf(it.getString("span")), it.getString("levels"), it.getBoolean("rollover")) }
            val rules = o.rows("rules") { Rule(it.getLong("id"), it.getString("text"), it.lng("category"), it.str("rename"), it.getBoolean("skip")) }
            val bills = o.rows("bills") { Bill(it.getLong("id"), it.getString("name"), it.getLong("amount"), it.lng("category"), it.lng("account"), it.getLong("due"), it.getInt("anchor"), Repeats.valueOf(it.getString("repeats")), it.getInt("remind")) }
            val logs = o.rows("syncs") { SyncLog(it.getLong("id"), it.getLong("at"), it.getString("label"), Source.valueOf(it.getString("source")), it.getInt("found"), it.getInt("added"), it.getBoolean("undone")) }
            val skipped = o.optJSONArray("skipped")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList()
            val settings = SettingsStore.fromJson(o.getJSONObject("settings"))
            val d = repo.dao
            repo.db.withTransaction {
                d.wipeTx(); d.wipeAccount(); d.wipeCategory(); d.wipeBudget(); d.wipeRule(); d.wipeBill(); d.wipeLog(); d.wipeMark()
                accounts.forEach { d.save(it) }; categories.forEach { d.save(it) }; d.insert(txs); budgets.forEach { d.save(it) }
                rules.forEach { d.save(it) }; bills.forEach { d.save(it) }; logs.forEach { d.save(it) }; skipped.forEach { d.mark(Mark(it)) }
            }
            // A lock set on another phone shouldn't shut the person out of this one.
            repo.settingsStore.update { settings.copy(onboarded = true, lock = it.lock) }
        } catch (e: ImportException) { throw e } catch (e: Exception) { throw ImportException("This backup is damaged, so nothing was changed.") }
    }

    suspend fun csv(): String {
        val s = repo.state.first()
        fun cell(v: String): String {
            // Stop a spreadsheet from treating a shop name as a formula.
            val safe = if (v.firstOrNull() in setOf('=', '+', '-', '@', '\t')) "'$v" else v
            return "\"" + safe.replace("\"", "\"\"") + "\""
        }
        fun amount(p: Long) = "${p / 100}.${(p % 100).toString().padStart(2, '0')}"
        return "Date,Description,Category,Account,Type,Amount,Reference,Note\n" + s.txs.joinToString("\n") { t ->
            listOf(
                t.date.toDay().toString(), cell(t.merchant), cell(s.categoryById[t.categoryId]?.name.orEmpty()), cell(s.accountById[t.accountId]?.name.orEmpty()),
                t.type.name.lowercase().replaceFirstChar { it.uppercase() }, amount(t.amount), cell(t.ref.orEmpty()), cell(t.note),
            ).joinToString(",")
        }
    }
}
