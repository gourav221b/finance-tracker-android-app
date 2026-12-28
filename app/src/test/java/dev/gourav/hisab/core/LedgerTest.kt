package dev.gourav.hisab.core

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTest {
    private data class M(
        override val id: Long, override val amount: Long, val day: LocalDate, override val merchant: String = "Shop", override val type: TxType = TxType.EXPENSE,
        override val categoryId: Long? = 1, override val accountId: Long? = 1, override val ref: String? = null, override val source: Source = Source.SMS, override val fingerprint: String? = "x$id",
    ) : Movement { override val date get() = Dates.millis(day) }

    private val dec10 = LocalDate.of(2025, 12, 10)
    private fun c(amount: Long, day: LocalDate, print: String, source: Source = Source.FILE, ref: String? = null, hint: String? = "1234", type: TxType = TxType.EXPENSE) =
        Candidate(type, amount, Dates.millis(day), "Shop", hint, null, ref, null, source, print)
    private fun check(c: List<Candidate>, saved: List<Movement>) = Matcher.check(c, saved, { if (it == 1L) "1234" else null }).map { it.match }

    @Test fun readingTheSameThingTwiceAddsNothing() {
        assertEquals(listOf(Match.SAVED), check(listOf(c(100, dec10, "x1")), listOf(M(1, 100, dec10))))
        assertEquals(listOf(Match.NEW, Match.SAVED), check(listOf(c(100, dec10, "a"), c(100, dec10, "a")), emptyList()))
    }

    @Test fun statementRowMatchesItsMessage() {
        val saved = listOf(M(1, 2000, dec10))
        assertEquals(listOf(Match.LIKELY_SAME, Match.NEW), check(listOf(c(2000, dec10, "a"), c(2000, dec10, "b")), saved))
        assertEquals(listOf(Match.LIKELY_SAME), check(listOf(c(2000, dec10.plusDays(2), "a")), saved))
        assertEquals(listOf(Match.NEW), check(listOf(c(2000, dec10.plusDays(5), "a")), saved))
        assertEquals("different account", listOf(Match.NEW), check(listOf(c(2000, dec10, "a", hint = "9999")), saved))
    }

    @Test fun referencesDecide() {
        assertEquals(listOf(Match.NEW), check(listOf(c(2000, dec10, "a", ref = "222")), listOf(M(1, 2000, dec10, ref = "111"))))
        assertEquals(listOf(Match.LIKELY_SAME), check(listOf(c(2000, dec10, "a", Source.SMS, "111", null)), listOf(M(1, 2000, dec10, ref = "111"))))
        assertEquals("money moved between own accounts", listOf(Match.NEW), check(listOf(c(2000, dec10, "a", Source.SMS, "111", type = TxType.INCOME)), listOf(M(1, 2000, dec10, ref = "111"))))
    }

    @Test fun twoTeasStayTwoTeas() = assertEquals(listOf(Match.NEW, Match.NEW), check(listOf(c(2000, dec10, "a", Source.SMS), c(2000, dec10, "b", Source.SMS)), emptyList()))

    @Test fun anAccountCanHaveACardToo() {
        assertTrue(Matcher.sameHint("1234,4321", "4321"))
        assertTrue(Matcher.sameHint("123", "5123"))
        assertTrue(!Matcher.sameHint("1234,4321", "9999"))
    }

    @Test fun salaryMonths() {
        val cal = Calendar(monthStartDay = 25)
        assertEquals(LocalDate.of(2025, 11, 25), cal.period(Span.MONTH, dec10).start)
        assertEquals(LocalDate.of(2025, 12, 25), cal.period(Span.MONTH, LocalDate.of(2025, 12, 25)).start)
        assertEquals(LocalDate.of(2025, 4, 1), Calendar(yearStartMonth = 4).period(Span.YEAR, LocalDate.of(2026, 2, 1)).start)
        assertEquals(LocalDate.of(2025, 12, 7), Calendar(weekStart = DayOfWeek.SUNDAY).period(Span.WEEK, dec10).start)
    }

    @Test fun budgetCountsDaysAndLevels() {
        val s = Budgets.status(listOf(M(1, 60_000, dec10), M(2, 10_000, dec10, type = TxType.INCOME)), 100_000, null, Span.MONTH, false, Calendar(), dec10)
        assertEquals(40_000L, s.left)
        assertEquals(60, s.percent)
        assertEquals(40_000L / 22, s.perDay)
        assertEquals(50, s.reached(listOf(50, 80, 100)))
        assertNull(s.reached(listOf(80)))
    }

    @Test fun rolloverNeedsATrackedPeriod() {
        val nov = LocalDate.of(2025, 11, 5)
        assertEquals(0L, Budgets.status(emptyList(), 1000, null, Span.MONTH, true, Calendar(), dec10).carried)
        assertEquals(400L, Budgets.status(listOf(M(1, 600, nov)), 1000, null, Span.MONTH, true, Calendar(), dec10).carried)
        assertEquals(0L, Budgets.status(listOf(M(1, 1600, nov)), 1000, null, Span.MONTH, true, Calendar(), dec10).carried)
    }

    @Test fun findsSubscriptions() {
        val list = (0..4L).map { M(it, 64900, LocalDate.of(2025, 8, 4).plusMonths(it), "Netflix") } + (0..20L).map { M(100 + it, 25000 + it * 900, dec10.minusDays(it * 2), "Swiggy") }
        val r = Insights.regulars(list, dec10)
        assertEquals(listOf("Netflix"), r.map { it.name })
        assertEquals(Cadence.MONTHLY, r[0].span)
        assertEquals(64900L * 12, r[0].perYear)
        assertTrue("cancelled ones drop off", Insights.regulars(list, dec10.plusMonths(3)).none { it.name == "Netflix" })
    }

    @Test fun comparesTheSamePointInTheMonth() {
        val all = listOf(M(1, 500, LocalDate.of(2025, 11, 5)), M(2, 900, LocalDate.of(2025, 11, 20)), M(3, 700, dec10))
        val cal = Calendar()
        assertEquals(500L, Insights.spent(Insights.samePointBefore(all, cal.period(Span.MONTH, dec10), cal, dec10)))
    }

    @Test fun rentDoesNotInflateTheForecast() {
        val daily = (2L..10L).map { M(it, 30_000, LocalDate.of(2025, 12, it.toInt())) }
        val month = Calendar().period(Span.MONTH, dec10)
        val everyday = Insights.projection(daily, month, dec10)!!
        assertEquals(270_000L + 270_000L * 21 / 10, everyday)
        val withRent = daily + M(1, 1_800_000, LocalDate.of(2025, 12, 1))
        assertEquals(everyday + 1_800_000, Insights.projection(withRent, month, dec10))
        assertNull(Insights.projection(daily, month, LocalDate.of(2025, 12, 3)))
    }

    @Test fun billsKeepTheirDay() {
        val feb = Reminders.next(LocalDate.of(2026, 1, 31), Repeats.MONTHLY, 31)!!
        assertEquals(LocalDate.of(2026, 2, 28), feb)
        assertEquals(LocalDate.of(2026, 3, 31), Reminders.next(feb, Repeats.MONTHLY, 31))
    }

    @Test fun syncReminders() {
        fun due(ago: Long) = Reminders.syncDue(dec10.minusDays(ago), dec10, dec10, after = 3, every = 2)
        assertEquals(listOf(null, 3, null, 5), listOf(due(2), due(3), due(4), due(5)))
        assertEquals("never synced counts from install", 4, Reminders.syncDue(null, dec10.minusDays(4), dec10, 3, 1))
    }

    @Test fun rupeesTheIndianWay() {
        assertEquals("₹12,34,567", MoneyStyle().format(123456700))
        assertEquals("₹1,234,567.50", MoneyStyle(lakhGrouping = false, showPaise = true).format(123456750))
        assertEquals("−₹500", MoneyStyle().format(-50000))
        assertEquals("₹1.2L", MoneyStyle().compact(12000000))
        assertEquals("₹ ••••", MoneyStyle(hidden = true).format(1))
    }

    @Test fun everySpendingCategoryStartsWithItsOwnColour() {
        val colors = Categories.seeds.filter { it.type == TxType.EXPENSE }.map { it.color }
        assertEquals(colors.size, colors.toSet().size)
    }

    @Test fun guessesCategories() {
        assertEquals("food", Categories.guess("SWIGGY BANGALORE", TxType.EXPENSE))
        assertEquals("groceries", Categories.guess("Swiggy Instamart", TxType.EXPENSE))
        assertEquals("transport", Categories.guess("Ola", TxType.EXPENSE))
        assertEquals("other", Categories.guess("Rahul Sharma", TxType.EXPENSE))
        assertEquals("salary", Categories.guess("Salary Acme", TxType.INCOME))
    }
}
