package dev.gourav.hisab.core

import kotlin.math.abs

/** One account number seen in the messages, with enough about it for a person to recognise it. */
data class FoundAccount(
    val bank: String?,
    val digits: String,
    val payments: Int,
    /** Messages about this number that aren't everyday money, such as deposit interest. */
    val asides: Int,
    val latest: Long,
    val card: Boolean,
    val debitCard: Boolean,
    val sample: String,
) {
    val key get() = "${bank.orEmpty()}|$digits"
    val name get() = "${bank ?: if (card) "Card" else "Account"} $digits"
}

object Found {
    /** Groups messages by the account they name. "XX123" and "XX5123" from one bank are the same account. */
    fun accounts(list: List<Candidate>): List<FoundAccount> {
        class Group(var bank: String?, var digits: String) { val items = ArrayList<Candidate>() }
        val groups = ArrayList<Group>()
        // Longer numbers first, so that a shorter one joins the fuller name.
        for (c in list.filter { it.accountHint != null }.sortedByDescending { it.accountHint!!.length * 2 + if (it.bank != null) 1 else 0 }) {
            val g = groups.firstOrNull { Matcher.sameHint(it.digits, c.accountHint!!) && (it.bank == null || c.bank == null || it.bank == c.bank) }
                ?: Group(c.bank, c.accountHint!!).also(groups::add)
            if (g.bank == null) g.bank = c.bank
            g.items.add(c)
        }
        return groups.map { g ->
            val real = g.items.filter { it.aside == null }
            fun share(p: String) = g.items.count { Regex("(?i)$p").containsMatchIn(it.raw) } * 2 > g.items.size
            val debit = share("debit ?card")
            FoundAccount(g.bank, g.digits, real.size, g.items.size - real.size, g.items.maxOf { it.date }, share("\\bcard\\b") && !share("\\ba/?c\\b|\\bacct\\b|withdrawn"), debit, (real.ifEmpty { g.items }).maxBy { it.date }.raw)
        }.sortedWith(compareByDescending<FoundAccount> { it.payments }.thenByDescending { it.latest })
    }

    /**
     * Finds money moved between two of the person's own accounts. Banks report it twice, once as
     * money out and once as money in, and counting both would inflate spending and income alike.
     * Returns the index of the arriving half for each leaving half.
     */
    fun ownTransfers(list: List<Candidate>, accountOf: (Candidate) -> Long?): Map<Int, Int> {
        val used = HashSet<Int>()
        val out = LinkedHashMap<Int, Int>()
        val arrivals = list.indices.filter { list[it].type == TxType.INCOME && list[it].aside == null }.groupBy { list[it].amount }
        for (i in list.indices) {
            val e = list[i]
            if (e.type != TxType.EXPENSE || e.aside != null) continue
            val from = accountOf(e) ?: continue
            val j = arrivals[e.amount].orEmpty().filter { k ->
                val a = list[k]
                val to = accountOf(a)
                k !in used && to != null && to != from && if (e.ref != null && a.ref != null) e.ref == a.ref else abs(e.date - a.date) <= 15 * 60_000L
            }.minByOrNull { abs(list[it].date - e.date) } ?: continue
            used.add(j); out[i] = j
        }
        return out
    }
}
