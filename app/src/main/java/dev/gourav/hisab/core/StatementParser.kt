package dev.gourav.hisab.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object Dates {
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val ISO = Regex("^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})")
    private val NUMERIC = Regex("^(\\d{1,2})[-/.](\\d{1,2})[-/.](\\d{4}|\\d{2})(?!\\d)")
    private val NAMED = Regex("(?i)^(\\d{1,2})(?:st|nd|rd|th)?[-/ .,]*(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[-/ .,']*(\\d{4}|\\d{2})(?!\\d)")
    private val NAMED_US = Regex("(?i)^(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[ .\\-]*(\\d{1,2})(?:st|nd|rd|th)?[, \\-]+(\\d{4})")

    fun parse(text: String, monthFirst: Boolean = false): LocalDate? {
        val s = text.trim()
        return runCatching {
            ISO.find(s)?.destructured?.let { (y, m, d) -> return LocalDate.of(y.toInt(), m.toInt(), d.toInt()) }
            NUMERIC.find(s)?.destructured?.let { (a, b, y) ->
                val (d, m) = if (monthFirst) b.toInt() to a.toInt() else a.toInt() to b.toInt()
                return LocalDate.of(year(y), m, d)
            }
            NAMED.find(s)?.destructured?.let { (d, m, y) -> return LocalDate.of(year(y), MONTHS.indexOf(m.lowercase()) + 1, d.toInt()) }
            NAMED_US.find(s)?.destructured?.let { (m, d, y) -> return LocalDate.of(year(y), MONTHS.indexOf(m.lowercase()) + 1, d.toInt()) }
            null
        }.getOrNull()
    }

    private fun year(y: String) = if (y.length == 2) 2000 + y.toInt() else y.toInt()

    fun time(text: String): LocalTime? = Regex("(?i)\\b(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*(am|pm)?").find(text)?.let { m ->
        var h = m.groupValues[1].toInt()
        if (m.groupValues[4].equals("pm", true) && h < 12) h += 12
        if (m.groupValues[4].equals("am", true) && h == 12) h = 0
        runCatching { LocalTime.of(h, m.groupValues[2].toInt()) }.getOrNull()
    }

    /** Rows with no time are placed at midday so they stay on the right day everywhere. */
    fun millis(date: LocalDate, time: LocalTime? = null, zone: ZoneId = ZoneId.systemDefault()): Long =
        LocalDateTime.of(date, time ?: LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()

    /** True when the column can only make sense with the month written first. */
    fun looksMonthFirst(values: List<String>): Boolean {
        val pairs = values.mapNotNull { NUMERIC.find(it.trim())?.destructured?.let { (a, b, _) -> a.toInt() to b.toInt() } }
        return pairs.any { it.second > 12 } && pairs.none { it.first > 12 }
    }
}

/** Which column of a sheet holds what. -1 means the sheet doesn't have it. */
data class ColumnMap(
    val headerRow: Int = -1,
    val date: Int = -1,
    val description: Int = -1,
    val debit: Int = -1,
    val credit: Int = -1,
    val amount: Int = -1,
    val direction: Int = -1,
    val balance: Int = -1,
    val ref: Int = -1,
    val category: Int = -1,
) {
    val usable get() = date >= 0 && (amount >= 0 || debit >= 0 || credit >= 0)
}

data class StatementRow(val candidate: Candidate, val categoryName: String? = null)
data class ParsedStatement(val rows: List<StatementRow>, val skipped: Int, val accountHint: String?)

object StatementParser {
    fun detect(table: Table): ColumnMap {
        val found = table.take(80).mapIndexedNotNull { i, row -> score(i, row)?.takeIf { it.usable } }.firstOrNull()
        if (found != null) return found
        // No headings: find the first column of dates and the first column of amounts after it.
        val body = table.filter { r -> r.any { Dates.parse(it) != null } }
        if (body.isEmpty()) return ColumnMap()
        val width = body.maxOf { it.size }
        fun share(col: Int, test: (String) -> Boolean) = body.count { r -> r.getOrNull(col)?.let(test) == true } / body.size.toDouble()
        val date = (0 until width).firstOrNull { c -> share(c) { Dates.parse(it) != null } > 0.7 } ?: return ColumnMap()
        val amounts = (0 until width).filter { c -> c != date && share(c) { it.any(Char::isDigit) && Dates.parse(it) == null && Amounts.parse(it) != null } > 0.7 }
        val description = (0 until width).filter { it != date && it !in amounts }.maxByOrNull { c -> body.sumOf { it.getOrNull(c)?.length ?: 0 } } ?: -1
        return ColumnMap(-1, date, description, amount = amounts.firstOrNull() ?: -1, balance = amounts.getOrNull(1) ?: -1)
    }

    private fun score(index: Int, row: List<String>): ColumnMap? {
        val h = row.map { it.lowercase().replace(Regex("[^a-z/ ]"), " ").replace(Regex("\\s+"), " ").trim() }
        fun col(vararg patterns: String): Int {
            for (p in patterns) { val i = h.indexOfFirst { it.length < 48 && Regex(p).containsMatchIn(it) }; if (i >= 0) return i }
            return -1
        }
        val date = col("^(txn|tran|transaction|trans|posting|post) ?date", "^date\\b", "\\bdate\\b", "^timestamp")
        if (date < 0) return null
        val debit = col("withdraw", "\\bdebit\\b(?!.*credit)", "\\bdr\\b(?!.*cr)", "money out", "paid out", "^spent", "^expense")
        val credit = col("deposit", "(?<!debit[ /])\\bcredit\\b(?!.*(card|limit))", "(?<!dr[ /])\\bcr\\b", "money in", "paid in", "^income")
        val direction = col("debit ?/ ?credit", "credit ?/ ?debit", "\\bdr ?/ ?cr\\b", "\\bcr ?/ ?dr\\b", "^type$", "transaction type", "txn type")
        val amount = col("^(transaction |txn )?amount", "\\bamount\\b(?!.*(balance))", "^amt", "^value$")
        val balance = col("balance", "\\bbal\\b")
        val sameColumn = direction >= 0 && (direction == debit || direction == credit)
        val d = if (sameColumn || debit == credit) -1 else debit
        val c = if (sameColumn || debit == credit) -1 else credit
        val split = d >= 0 && c >= 0
        return ColumnMap(
            headerRow = index, date = date,
            description = col("narration", "description", "particular", "remark", "details", "merchant", "payee", "transaction$", "^note", "^title", "^name"),
            debit = if (split) d else -1, credit = if (split) c else -1,
            amount = if (split) -1 else if (amount >= 0 && amount != balance) amount else maxOf(d, c),
            direction = if (split) -1 else direction,
            balance = balance, ref = col("ref", "chq", "cheque", "utr", "transaction id", "txn id"),
            category = col("^category"),
        )
    }

    fun parse(table: Table, map: ColumnMap, monthFirst: Boolean? = null): ParsedStatement {
        val body = table.drop(map.headerRow + 1)
        val dates = body.mapNotNull { it.getOrNull(map.date) }
        val us = monthFirst ?: Dates.looksMonthFirst(dates)
        val hint = table.take(maxOf(map.headerRow, 0)).flatten().firstNotNullOfOrNull(::accountIn)
        val bank = SmsParser.bankInText(table.take(maxOf(map.headerRow, 0)).flatten().joinToString(" "))
        val seen = HashMap<String, Int>()
        var skipped = 0
        val rows = ArrayList<StatementRow>()
        for (row in body) {
            fun cell(i: Int) = if (i >= 0) row.getOrNull(i).orEmpty() else ""
            val date = Dates.parse(cell(map.date), us)
            if (date == null) { if (row.count { it.isNotEmpty() } > 2) skipped++; continue }
            val signed: Long? = if (map.amount < 0) {
                val out = Amounts.parse(cell(map.debit))?.let { kotlin.math.abs(it) } ?: 0
                val inn = Amounts.parse(cell(map.credit))?.let { kotlin.math.abs(it) } ?: 0
                (inn - out).takeIf { it != 0L }
            } else {
                val a = Amounts.parse(cell(map.amount))
                val word = (cell(map.direction) + " " + cell(map.amount).filter { !it.isDigit() }).lowercase()
                when {
                    a == null || a == 0L -> null
                    Regex("\\b(dr|debit|expense|withdrawal|spent|out|d)\\b").containsMatchIn(word) -> -kotlin.math.abs(a)
                    Regex("\\b(cr|credit|income|deposit|received|in|c)\\b").containsMatchIn(word) -> kotlin.math.abs(a)
                    // With no other clue, a plain list of amounts is a list of spending, unless some are negative.
                    else -> if (body.any { (Amounts.parse(it.getOrNull(map.amount).orEmpty()) ?: 0) < 0 }) a else -a
                }
            }
            if (signed == null) { skipped++; continue }
            val time = Dates.time(cell(map.date))
            rows.add(StatementRow(build(date, time, signed, cell(map.description), cell(map.ref), Amounts.parse(cell(map.balance)), hint, seen, bank), cell(map.category).ifBlank { null }))
        }
        return ParsedStatement(oldestFirst(rows), skipped, hint)
    }

    /** Puts rows in the order they happened and keeps that order within a day, so the last balance really is the last. */
    fun oldestFirst(rows: List<StatementRow>): List<StatementRow> {
        val sorted = if (rows.size > 1 && rows.first().candidate.date > rows.last().candidate.date) rows.reversed() else rows
        return sorted.mapIndexed { i, r -> r.copy(candidate = r.candidate.copy(date = r.candidate.date + i % 1000)) }
    }

    fun accountIn(text: String): String? =
        Regex("(?i)(?:account|a/c|acct|card)\\s*(?:no|number|num)?\\s*\\.?\\s*[:\\-]?\\s*[xX*0-9 ]*?([0-9]{4})(?![0-9 ]*[0-9])").find(text)?.groupValues?.get(1)

    fun build(date: LocalDate, time: LocalTime?, signed: Long, narration: String, refCell: String, balance: Long?, hint: String?, seen: HashMap<String, Int>, bank: String? = null): Candidate {
        val note = narration.replace(Regex("\\s+"), " ").trim()
        val base = "$date|$signed|${note.lowercase()}|${balance ?: ""}"
        val nth = seen.merge(base, 1, Int::plus)!!
        val ref = Regex("[0-9]{9,22}").find(refCell)?.value?.trimStart('0')?.takeIf { it.length >= 8 } ?: Regex("(?<![0-9])[0-9]{12}(?![0-9])").find(note)?.value
        val deposit = Regex("(?i)\\b(?:FD|RD|TD|fixed deposit|term deposit|recurring deposit|FD through|FD booked|FD premat|FD mat)\\b").containsMatchIn(note) && !Regex("(?i)\\b(?:int|interest|tds)\\b").containsMatchIn(note)
        val cardBill = deposit || Regex("(?i)(credit ?card|\\bcc\\b|cred club|\\bcred\\b).{0,20}(payment|bill|pymt)|payment received|autopay thank").containsMatchIn(note)
        val merchant = merchantFrom(note).ifBlank { if (signed < 0) "Payment" else "Money received" }
        return Candidate(
            type = if (cardBill) TxType.TRANSFER else if (signed < 0) TxType.EXPENSE else TxType.INCOME,
            amount = kotlin.math.abs(signed), date = Dates.millis(date, time), merchant = merchant, accountHint = hint, bank = bank, ref = ref,
            balance = balance, inward = signed > 0, source = Source.FILE, fingerprint = "file:" + SmsParser.hash("$base|$nth"), raw = note,
        )
    }

    /** Pulls the shop or person out of a bank narration such as "UPI-SWIGGY-SWIGGY@YBL-HDFC0001-5345...". */
    fun merchantFrom(note: String): String {
        val s = note.trim()
        if (Regex("(?i)\\b(ATM|ATW|NWD|CASH WDL|CASH WITHDRAWAL)\\b").containsMatchIn(s)) return "ATM withdrawal"
        val parts = s.split(Regex("[/|]|-(?=\\S)|(?<=\\S)-|\\s-\\s")).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size >= 3 || Regex("(?i)^(upi|neft|imps|rtgs|pos|ach|nach)\\b").containsMatchIn(s)) {
            // "UPI/<number>/<remark>/<shop@bank>" puts a note where other banks put the name.
            if (parts.size >= 4 && parts[0].equals("upi", true) && parts[1].all { it.isDigit() }) {
                val shop = parts.drop(2).firstOrNull { '@' in it }?.substringBefore('@').orEmpty()
                if (shop.count(Char::isLetter) >= 3 && shop.count(Char::isDigit) < 4 && !shop.startsWith("paytmqr", true)) return Merchants.tidy(shop.replace('.', ' ')).take(48)
            }
            val skip = Regex("(?i)(upi|neft|imps|rtgs|pos|ach|nach|p2a|p2m|p2v|dr|cr|d|c|to|by|transfer|tfr|trf|mmt|bil|billpay|inb|ib|onl|payment|payment from ph(one)?|pay|na|ok|collect|to transfer|by transfer|ecom|pur|purchase|wdl|dep|mandate|sent using.*|upi intent|inft)")
            val lead = Regex("(?i)^(upi|neft|imps|rtgs|pos|ach|to transfer|by transfer|transfer to|transfer from)\\b[\\s:*]*")
            val name = parts.map { it.replace(lead, "") }.firstOrNull { p -> !skip.matches(p) && p.count(Char::isLetter) >= 3 && !Regex("(?i)[a-z]{4}0[a-z0-9]{6}|[a-z]*[0-9]{6,}[a-z0-9]*").matches(p) }
            if (name != null) return Merchants.tidy(name.replace(Regex("\\b[0-9X*]{6,}\\b"), "")).take(48)
        }
        return Merchants.tidy(s.replace(Regex("(?i)^(pos|ecom|to|by|paid to|received from|purchase at)\\s+"), "").replace(Regex("\\b[0-9X*]{6,}\\b"), "")).take(48)
    }
}

/** Reads transactions from the text of a PDF statement, one printed line at a time. */
object PdfStatement {
    private val AMOUNT = Regex("(?i)(?<![0-9A-Z.,/\\-])([(+\\-]?(?:₹|rs\\.?|inr)?\\s?[0-9][0-9,]*\\.[0-9]{2}\\)?)(?:\\s*\\(?(cr|dr|c|d)\\b\\.?\\)?)?(?![0-9%])")
    private val LEAD = Regex("^\\s*(?:[0-9]{1,5}\\s+(?=[0-9]{1,2}[-/ .]))?")
    private val DATE = Regex("(?i)^(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[-/.]\\d{1,2}[-/.](?:\\d{4}|\\d{2})|\\d{1,2}[-/ ](?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*[-/ ,']+(?:\\d{4}|\\d{2})|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]* \\d{1,2},? \\d{4})(?!\\d)")
    private val FURNITURE = Regex("(?i)page (no|\\d)|statement of|opening balance|closing balance|brought forward|carried forward|\\btotal\\b|generated on|customer care|registered office|^\\s*(date|txn date)\\b|computer generated|branch|ifsc|this is a")

    private class Line(val date: LocalDate, val time: LocalTime?, var text: String, val amounts: List<Pair<Long, String>>)

    fun parse(text: String): ParsedStatement {
        val lines = ArrayList<Line>()
        var hint: String? = null
        var opening: Long? = null
        var pending: Pair<LocalDate, String>? = null
        var skipped = 0
        var tail = 0
        for (raw in text.lines()) {
            val line = raw.replace('\u00A0', ' ').trim()
            if (line.isEmpty()) continue
            if (hint == null) hint = StatementParser.accountIn(line)
            if (Regex("(?i)opening balance|brought forward|\\bb/f\\b").containsMatchIn(line)) {
                if (opening == null) opening = AMOUNT.findAll(line).lastOrNull()?.let { Amounts.parse(it.groupValues[1]) }
                pending = null
                continue
            }
            val stripped = LEAD.replaceFirst(line, "")
            val m = DATE.find(stripped)
            val date = m?.let { Dates.parse(it.value) }
            if (date != null) {
                var rest = stripped.substring(m.value.length).trim()
                val time = Dates.time(rest.take(12))
                DATE.find(rest)?.let { v -> rest = rest.substring(v.value.length).trim() }
                val amounts = amountsIn(rest)
                if (amounts.isEmpty()) { pending = date to rest; tail = 0; continue }
                lines.add(Line(date, time, describe(rest), amounts)); pending = null; tail = 0
                continue
            }
            val amounts = amountsIn(line)
            val waiting = pending
            if (waiting != null && amounts.isNotEmpty()) {
                lines.add(Line(waiting.first, null, (waiting.second + " " + describe(line)).trim(), amounts)); pending = null; tail = 0
            } else if (waiting != null) {
                if (tail++ < 4) pending = waiting.first to waiting.second + " " + line else pending = null
            } else if (FURNITURE.containsMatchIn(line)) {
                tail = 99
            } else if (amounts.isEmpty() && lines.isNotEmpty() && tail++ < 3) {
                lines.last().text += " $line"
            }
        }
        if (lines.isEmpty()) return ParsedStatement(emptyList(), 0, hint)

        // The running balance says which way money moved, whichever order the bank printed the rows in.
        fun amountOf(l: Line) = l.amounts.let { a -> if (a.size >= 3) a.dropLast(1).map { it.first }.firstOrNull { it != 0L } ?: 0 else a[0].first }
        fun balanceOf(l: Line) = if (l.amounts.size >= 2) l.amounts.last().first else null
        fun sign(prev: Long?, now: Long?, amount: Long): Int {
            if (prev == null || now == null) return 0
            val a = kotlin.math.abs(amount)
            return if (prev + a == now) 1 else if (prev - a == now) -1 else 0
        }
        var up = 0
        var down = 0
        for (i in 1 until lines.size) {
            if (sign(balanceOf(lines[i - 1]), balanceOf(lines[i]), amountOf(lines[i])) != 0) up++
            if (sign(balanceOf(lines[i]), balanceOf(lines[i - 1]), amountOf(lines[i - 1])) != 0) down++
        }
        val newestFirst = down > up
        val bank = SmsParser.bankInText(text.lineSequence().take(12).joinToString(" "))
        val seen = HashMap<String, Int>()
        val rows = ArrayList<StatementRow>()
        lines.forEachIndexed { i, l ->
            val amount = amountOf(l)
            if (amount == 0L) { skipped++; return@forEachIndexed }
            val before = if (newestFirst) lines.getOrNull(i + 1)?.let(::balanceOf) else if (i == 0) opening else balanceOf(lines[i - 1])
            val mark = l.amounts.firstOrNull { it.first == amount }?.second.orEmpty()
            val threeColumns = l.amounts.size >= 3 && l.amounts.dropLast(1).any { it.first == 0L }
            val direction = when {
                amount < 0 || mark.startsWith("d") -> -1
                mark.startsWith("c") -> 1
                sign(before, balanceOf(l), amount) != 0 -> sign(before, balanceOf(l), amount)
                threeColumns -> if (l.amounts[0].first != 0L) -1 else 1
                Regex("(?i)\\b(salary|credit|deposit|refund|interest|by transfer|received|neft cr|cashback)\\b").containsMatchIn(l.text) -> 1
                else -> -1
            }
            rows.add(StatementRow(StatementParser.build(l.date, l.time, kotlin.math.abs(amount) * direction, l.text, "", balanceOf(l), hint, seen, bank)))
        }
        return ParsedStatement(StatementParser.oldestFirst(rows), skipped, hint)
    }

    private fun amountsIn(s: String) = AMOUNT.findAll(s).mapNotNull { m -> Amounts.parse(m.groupValues[1])?.let { it to m.groupValues[2].lowercase() } }.toList()
    private fun describe(s: String) = AMOUNT.replace(s, " ").replace(Regex("\\s+"), " ").trim()
}
