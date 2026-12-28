package dev.gourav.hisab.sync

import android.content.Context
import dev.gourav.hisab.core.Budgets
import dev.gourav.hisab.core.Insights
import dev.gourav.hisab.core.Reminders
import dev.gourav.hisab.core.Span
import dev.gourav.hisab.core.TxType
import dev.gourav.hisab.core.toDay
import dev.gourav.hisab.data.AppState
import dev.gourav.hisab.data.Mark
import dev.gourav.hisab.data.Repository
import dev.gourav.hisab.data.Tx
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first

/** Decides which alerts are worth showing. Each one is shown once. */
class Alerts(private val context: Context, private val repo: Repository) {
    private suspend fun once(key: String, show: () -> Boolean) {
        val full = "alert:$key"
        if (full !in repo.dao.marks() && show()) repo.dao.mark(Mark(full))
    }

    suspend fun afterChange(added: List<Tx> = emptyList(), today: LocalDate = LocalDate.now()) {
        val state = repo.state.first()
        val s = state.settings
        if (s.budgetAlerts) budgets(state, today)
        if (s.dailyLimit > 0) {
            val spent = Insights.spent(state.counted.filter { it.date.toDay() == today })
            if (spent > s.dailyLimit) once("day:$today") {
                Notifier.show(context, Channel.BUDGET, 200, "Past today's limit", "${s.money.format(spent)} spent today. Your limit is ${s.money.format(s.dailyLimit)}.", "transactions")
            }
        }
        if (s.largeAmount > 0) {
            val big = added.filter { it.type == TxType.EXPENSE && it.amount >= s.largeAmount && ChronoUnit.DAYS.between(it.date.toDay(), today) <= 3 }
            if (big.size == 1) Notifier.show(context, Channel.BUDGET, 201, "Large payment", "${s.money.format(big[0].amount)} to ${big[0].merchant}.", "transactions")
            else if (big.size > 1) Notifier.show(context, Channel.BUDGET, 201, "${big.size} large payments", "They add up to ${s.money.format(big.sumOf { it.amount })}.", "transactions")
        }
    }

    private suspend fun budgets(state: AppState, today: LocalDate) {
        val s = state.settings
        for (b in state.budgets) {
            val st = Budgets.status(state.counted, b.amount, b.categoryIds, b.span, b.rollover, s.calendar, today)
            val level = st.reached(Budgets.levels(b.levels))
            // The limit is part of the key, so raising a budget lets its alerts work again.
            val key = "budget:${b.id}:${b.amount}:${st.period.start}"
            if (level != null) {
                val lower = Budgets.levels(b.levels).filter { it < level }
                once("$key:$level") {
                    val days = st.period.daysLeft(today)
                    if (st.left < 0) Notifier.show(context, Channel.BUDGET, 300 + b.id.toInt(), "${b.name} is over budget", "${s.money.format(-st.left)} past the limit, with ${days(days)} to go.", "plan")
                    else Notifier.show(context, Channel.BUDGET, 300 + b.id.toInt(), "${b.name}: ${st.percent}% used", if (days <= 1) "${s.money.format(st.left)} left for today, the last day." else "${s.money.format(st.left)} left for ${days(days)}. That's ${s.money.format(st.perDay)} a day.", "plan")
                }
                // Jumping straight to 100% makes the 80% alert pointless.
                lower.forEach { repo.dao.mark(Mark("alert:$key:$it")) }
            } else if (s.paceAlerts && b.span == Span.MONTH && st.percent < 100) {
                val projected = st.projected ?: continue
                if (st.period.daysGone(today) >= 7 && projected > st.total * 115 / 100) once("$key:pace") {
                    Notifier.show(context, Channel.BUDGET, 300 + b.id.toInt(), "${b.name} may run over", "At this pace you'd spend about ${s.money.format(projected)} against a limit of ${s.money.format(st.total)}.", "plan")
                }
            }
        }
    }

    /** Runs once a day at the time the person picked. */
    suspend fun daily(today: LocalDate = LocalDate.now()) {
        val state = repo.state.first()
        val s = state.settings
        if (s.remindSync) {
            val overdue = Reminders.syncDue(s.lastSync.takeIf { it > 0 }?.toDay(), s.installedAt.takeIf { it > 0 }?.toDay() ?: today, today, s.remindAfter, s.remindEvery)
            if (overdue != null) {
                val waiting = if (SmsInbox.allowed(context)) repo.review(repo.keep(SmsInbox.read(context, SmsInbox.resumeFrom(s), s), s)).count { it.include } else 0
                val text = if (waiting > 0) "$waiting new ${if (waiting == 1) "transaction is" else "transactions are"} waiting in your messages." else "Sync your messages or import a statement to bring Hisab up to date."
                Notifier.show(context, Channel.SYNC, 100, if (s.lastSync == 0L) "You haven't synced yet" else "Not synced for ${days(overdue)}", text, "sync")
            }
        }
        if (s.billAlerts) for (b in state.bills) {
            val left = b.dueDay - today.toEpochDay()
            if (left <= b.remindBefore) once("bill:${b.id}:${b.dueDay}:${if (left < 0) "late" else "soon"}") {
                val whenText = when { left < 0 -> "was due ${days(-left.toInt())} ago"; left == 0L -> "is due today"; left == 1L -> "is due tomorrow"; else -> "is due in ${days(left.toInt())}" }
                Notifier.show(context, Channel.BILLS, 500 + b.id.toInt(), "${b.name} $whenText", s.money.format(b.amount), "plan")
            }
        }
        if (s.weeklySummary && today.dayOfWeek.value == s.weekStart) {
            val week = s.calendar.shift(s.calendar.period(Span.WEEK, today), -1)
            val list = Insights.inside(state.counted, week)
            val spent = Insights.spent(list)
            val top = Insights.byCategory(list).firstOrNull()?.let { state.categoryById[it.key]?.name }
            if (spent > 0) once("week:${week.start}") {
                Notifier.show(context, Channel.SUMMARY, 600, "Last week: ${s.money.format(spent)}", if (top != null) "$top took the most." else "Open Hisab to see where it went.", "insights")
            }
        }
        afterChange(today = today)
        repo.dao.forgetAlerts(System.currentTimeMillis() - 400L * SmsInbox.DAY)
    }

    private fun days(n: Int) = if (n == 1) "1 day" else "$n days"
}
