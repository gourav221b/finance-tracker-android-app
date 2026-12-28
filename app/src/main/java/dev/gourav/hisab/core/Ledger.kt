package dev.gourav.hisab.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

/** The parts of a saved transaction that the sums below need. */
interface Movement {
    val id: Long
    val type: TxType
    val amount: Long
    val date: Long
    val merchant: String
    val categoryId: Long?
    val accountId: Long?
    val ref: String?
    val source: Source
    val fingerprint: String?
}

fun Long.toDay(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

enum class Span { WEEK, MONTH, YEAR }

/** From [start] up to, but not including, [end]. */
data class Period(val span: Span, val start: LocalDate, val end: LocalDate) {
    val days: Int get() = ChronoUnit.DAYS.between(start, end).toInt()
    operator fun contains(d: LocalDate) = d >= start && d < end
    fun daysLeft(today: LocalDate): Int = when {
        today >= end -> 0
        today < start -> days
        else -> ChronoUnit.DAYS.between(today, end).toInt()
    }
    fun daysGone(today: LocalDate): Int = (days - daysLeft(today) + if (today in this) 1 else 0).coerceIn(0, days)
}

/** When the person's weeks, months and years begin. Someone paid on the 25th can have months that start on the 25th. */
data class Calendar(val monthStartDay: Int = 1, val weekStart: DayOfWeek = DayOfWeek.MONDAY, val yearStartMonth: Int = 1) {
    fun period(span: Span, on: LocalDate): Period = when (span) {
        Span.WEEK -> on.with(TemporalAdjusters.previousOrSame(weekStart)).let { Period(span, it, it.plusDays(7)) }
        Span.MONTH -> {
            val start = if (on.dayOfMonth >= monthStartDay) on.withDayOfMonth(monthStartDay) else on.minusMonths(1).withDayOfMonth(monthStartDay)
            Period(span, start, start.plusMonths(1))
        }
        Span.YEAR -> {
            val base = LocalDate.of(on.year, yearStartMonth, monthStartDay)
            val start = if (on >= base) base else base.minusYears(1)
            Period(span, start, start.plusYears(1))
        }
    }

    fun shift(p: Period, by: Int): Period = when (p.span) {
        Span.WEEK -> Period(p.span, p.start.plusWeeks(by.toLong()), p.end.plusWeeks(by.toLong()))
        Span.MONTH -> p.start.plusMonths(by.toLong()).let { Period(p.span, it, it.plusMonths(1)) }
        Span.YEAR -> p.start.plusYears(by.toLong()).let { Period(p.span, it, it.plusYears(1)) }
    }
}

// ---- Matching what was just read against what is already saved ----

enum class Match { NEW, SAVED, LIKELY_SAME }

data class Verdict(val candidate: Candidate, val match: Match, val existingId: Long? = null)

object Matcher {
    private const val MINUTES_10 = 10 * 60_000L

    private class Known(val id: Long?, val type: TxType, val amount: Long, val date: Long, val ref: String?, val source: Source, val hint: String?, val bank: String?) { var used = false }

    /**
     * Marks each candidate as new, already saved, or probably the same payment seen another way
     * (a bank message and the statement row for it, or the message from the bank and the one from the wallet).
     *
     * One saved payment can only explain one candidate, so two real ₹20 teas stay two teas.
     */
    fun check(candidates: List<Candidate>, saved: List<Movement>, hintOf: (Long?) -> String?, zone: ZoneId = ZoneId.systemDefault()): List<Verdict> {
        val prints = saved.mapNotNull { m -> m.fingerprint?.let { it to m.id } }.toMap(HashMap())
        val pool = HashMap<Pair<TxType, Long>, ArrayList<Known>>()
        fun add(k: Known) = pool.getOrPut(k.type to k.amount) { ArrayList() }.add(k)
        saved.forEach { add(Known(it.id, it.type, it.amount, it.date, it.ref, it.source, hintOf(it.accountId), null)) }

        return candidates.sortedBy { it.date }.map { c ->
            if (c.fingerprint in prints) return@map Verdict(c, Match.SAVED, prints[c.fingerprint]?.takeIf { it > 0 })
            prints[c.fingerprint] = 0
            val near = pool[c.type to c.amount].orEmpty()
            val same = near.firstOrNull { it.ref != null && it.ref == c.ref }
                ?: near.filter { !it.used && samePayment(it, c, zone) }.minByOrNull { abs(it.date - c.date) }
            if (same != null) {
                same.used = true
                Verdict(c, Match.LIKELY_SAME, same.id)
            } else {
                add(Known(null, c.type, c.amount, c.date, c.ref, c.source, c.accountHint, c.bank))
                Verdict(c, Match.NEW)
            }
        }
    }

    private fun samePayment(k: Known, c: Candidate, zone: ZoneId): Boolean {
        if (k.ref != null && c.ref != null) return false
        val hintsClash = k.hint != null && c.accountHint != null && !sameHint(k.hint, c.accountHint)
        if (k.source == c.source) {
            // Two rows of one statement are always two payments. Two messages can be one payment told twice.
            if (c.source != Source.SMS || abs(k.date - c.date) > MINUTES_10) return false
            return k.hint == null || c.accountHint == null
        }
        return !hintsClash && abs(ChronoUnit.DAYS.between(k.date.toDay(zone), c.date.toDay(zone))) <= 3
    }

    /** Banks print three to six closing digits, so compare the ones both sides have. */
    private fun sameDigits(a: String, b: String): Boolean = minOf(a.length, b.length).let { it >= 3 && a.takeLast(it) == b.takeLast(it) }

    /** Either side can list several numbers, such as an account and its debit card: "1234,4321". */
    fun sameHint(a: String, b: String): Boolean = a.split(',').any { x -> b.split(',').any { y -> sameDigits(x.trim(), y.trim()) } }
}

// ---- Sums ----

data class Slice(val key: Long?, val amount: Long, val count: Int)
data class MerchantTotal(val name: String, val amount: Long, val count: Int)
data class Change(val categoryId: Long?, val now: Long, val before: Long) { val difference get() = now - before }
data class Regular(val name: String, val amount: Long, val span: Cadence, val lastSeen: LocalDate, val next: LocalDate) { val perYear get() = amount * span.perYear }
enum class Cadence(val days: Int, val perYear: Int) { WEEKLY(7, 52), MONTHLY(30, 12), QUARTERLY(91, 4), YEARLY(365, 1) }

object Insights {
    fun <T : Movement> inside(all: List<T>, p: Period, zone: ZoneId = ZoneId.systemDefault()): List<T> {
        val from = p.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = p.end.atStartOfDay(zone).toInstant().toEpochMilli()
        return all.filter { it.date in from until to }
    }

    fun spent(list: List<Movement>) = list.sumOf { if (it.type == TxType.EXPENSE) it.amount else 0L }
    fun earned(list: List<Movement>) = list.sumOf { if (it.type == TxType.INCOME) it.amount else 0L }

    fun byCategory(list: List<Movement>): List<Slice> = list.filter { it.type == TxType.EXPENSE }.groupBy { it.categoryId }
        .map { (k, v) -> Slice(k, v.sumOf { it.amount }, v.size) }.sortedByDescending { it.amount }

    fun byDay(list: List<Movement>, p: Period, zone: ZoneId = ZoneId.systemDefault()): LongArray {
        val out = LongArray(p.days)
        for (m in list) if (m.type == TxType.EXPENSE) {
            val i = ChronoUnit.DAYS.between(p.start, m.date.toDay(zone)).toInt()
            if (i in out.indices) out[i] += m.amount
        }
        return out
    }

    fun merchants(list: List<Movement>): List<MerchantTotal> = list.filter { it.type == TxType.EXPENSE && it.merchant.isNotBlank() }
        .groupBy { Merchants.key(it.merchant).ifEmpty { it.merchant } }
        .map { (_, v) -> MerchantTotal(v.groupingBy { it.merchant }.eachCount().maxByOrNull { it.value }!!.key, v.sumOf { it.amount }, v.size) }
        .sortedByDescending { it.amount }

    /** Average spend on each weekday, counting the days on which nothing was spent. */
    fun byWeekday(list: List<Movement>, p: Period, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Map<DayOfWeek, Long> {
        val totals = LongArray(8)
        for (m in list) if (m.type == TxType.EXPENSE) totals[m.date.toDay(zone).dayOfWeek.value] += m.amount
        val occurrences = IntArray(8)
        var d = p.start
        while (d < p.end && d <= today) { occurrences[d.dayOfWeek.value]++; d = d.plusDays(1) }
        return DayOfWeek.entries.associateWith { if (occurrences[it.value] == 0) 0L else totals[it.value] / occurrences[it.value] }
    }

    /** Compares like with like: 10 days into this month is held against the first 10 days of the last one. */
    fun samePointBefore(all: List<Movement>, p: Period, cal: Calendar, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Movement> {
        val before = cal.shift(p, -1)
        val end = if (today in p) minOf(before.start.plusDays(p.daysGone(today).toLong()), before.end) else before.end
        return inside(all, before.copy(end = end), zone)
    }

    fun changes(now: List<Movement>, before: List<Movement>): List<Change> {
        val a = byCategory(now).associate { it.key to it.amount }
        val b = byCategory(before).associate { it.key to it.amount }
        return (a.keys + b.keys).map { Change(it, a[it] ?: 0, b[it] ?: 0) }.filter { it.difference != 0L }.sortedByDescending { abs(it.difference) }
    }

    /**
     * Where spending will land by the end of the period. Only everyday payments are carried forward:
     * rent on the 2nd happened once and won't happen again every week. Null in the first three days.
     */
    fun projection(list: List<Movement>, p: Period, today: LocalDate): Long? {
        val gone = p.daysGone(today)
        val amounts = list.filter { it.type == TxType.EXPENSE }.map { it.amount }.sorted()
        if (today !in p || gone < 4 || amounts.isEmpty()) return null
        val usual = amounts[amounts.size / 2]
        val everyday = amounts.filter { it <= usual * 8 }.sum()
        return amounts.sum() + everyday * (p.days - gone) / gone
    }

    /** Payments that keep coming back at a steady interval for about the same amount. */
    fun regulars(all: List<Movement>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Regular> =
        all.filter { it.type == TxType.EXPENSE && it.merchant.isNotBlank() && it.merchant !in setOf("Payment", "ATM withdrawal") }
            .groupBy { Merchants.key(it.merchant) }.mapNotNull { (key, v) ->
                if (key.isEmpty() || v.size < 2) return@mapNotNull null
                val s = v.sortedBy { it.date }
                val days = s.map { it.date.toDay(zone) }
                val gaps = days.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toInt() }
                val gap = gaps.sorted()[gaps.size / 2]
                val cadence = when (gap) { in 6..8 -> Cadence.WEEKLY; in 26..35 -> Cadence.MONTHLY; in 84..98 -> Cadence.QUARTERLY; in 350..380 -> Cadence.YEARLY; else -> return@mapNotNull null }
                if (v.size < 3 && cadence != Cadence.YEARLY) return@mapNotNull null
                val slack = maxOf(2, cadence.days / 6)
                if (gaps.count { abs(it - gap) <= slack } < gaps.size * 0.75) return@mapNotNull null
                val middle = s.map { it.amount }.sorted()[s.size / 2]
                if (s.count { abs(it.amount - middle) * 4 <= middle } < s.size * 0.75) return@mapNotNull null
                val last = days.last()
                if (ChronoUnit.DAYS.between(last, today) > cadence.days * 3 / 2 + 5) return@mapNotNull null
                val next = when (cadence) { Cadence.WEEKLY -> last.plusWeeks(1); Cadence.MONTHLY -> last.plusMonths(1); Cadence.QUARTERLY -> last.plusMonths(3); Cadence.YEARLY -> last.plusYears(1) }
                Regular(s.last().merchant, s.last().amount, cadence, last, next)
            }.sortedByDescending { it.perYear }
}

// ---- Budgets ----

data class BudgetStatus(val limit: Long, val carried: Long, val spent: Long, val period: Period, val today: LocalDate, val projected: Long? = null) {
    val total get() = limit + carried
    val left get() = total - spent
    val percent get() = if (total <= 0) (if (spent > 0) 100 else 0) else (spent * 100 / total).toInt()
    /** What can be spent each remaining day, today included, without going over. */
    val perDay get() = period.daysLeft(today).let { if (it == 0) 0 else left.coerceAtLeast(0) / it }

    /** The highest alert level reached, or null when none has been. */
    fun reached(levels: List<Int>): Int? = levels.filter { it in 1..percent }.maxOrNull()
}

object Budgets {
    fun status(all: List<Movement>, limit: Long, categoryIds: Set<Long>?, span: Span, rollover: Boolean, cal: Calendar, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): BudgetStatus {
        val p = cal.period(span, today)
        fun listIn(q: Period) = Insights.inside(all, q, zone).filter { categoryIds == null || it.categoryId in categoryIds }
        fun spentIn(q: Period) = Insights.spent(listIn(q))
        val before = if (rollover) cal.shift(p, -1) else null
        // Only carry money over from a period in which something was actually tracked.
        val carried = before?.let { spentIn(it) }?.takeIf { it > 0 }?.let { (limit - it).coerceAtLeast(0) } ?: 0
        val now = listIn(p)
        return BudgetStatus(limit, carried, Insights.spent(now), p, today, Insights.projection(now, p, today))
    }

    fun levels(text: String): List<Int> = text.split(',', ' ').mapNotNull { it.trim().removeSuffix("%").toIntOrNull() }.filter { it in 1..200 }.distinct().sorted()
}

// ---- Bills and sync reminders ----

enum class Repeats { ONCE, WEEKLY, MONTHLY, QUARTERLY, YEARLY }

object Reminders {
    /** The due date after [due]. [anchorDay] keeps a bill on the 31st from drifting to the 28th after February. */
    fun next(due: LocalDate, repeats: Repeats, anchorDay: Int): LocalDate? {
        fun months(n: Long) = due.plusMonths(n).let { it.withDayOfMonth(minOf(anchorDay, it.lengthOfMonth())) }
        return when (repeats) {
            Repeats.ONCE -> null
            Repeats.WEEKLY -> due.plusWeeks(1)
            Repeats.MONTHLY -> months(1)
            Repeats.QUARTERLY -> months(3)
            Repeats.YEARLY -> months(12)
        }
    }

    /** Whether today is a day to say that a sync is overdue: first after [after] days, and then every [every] days. */
    fun syncDue(lastSync: LocalDate?, installed: LocalDate, today: LocalDate, after: Int, every: Int): Int? {
        val days = ChronoUnit.DAYS.between(lastSync ?: installed, today).toInt()
        if (days < after) return null
        return days.takeIf { (days - after) % every.coerceAtLeast(1) == 0 }
    }
}
