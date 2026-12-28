package dev.gourav.hisab.core

/** Money is always held as a whole number of paise, never as a floating point value. */
enum class TxType { EXPENSE, INCOME, TRANSFER }

enum class Source { MANUAL, SMS, FILE, BILL }

/** A transaction read from a message or a statement, before it is saved. */
data class Candidate(
    val type: TxType,
    val amount: Long,
    val date: Long,
    val merchant: String,
    val accountHint: String? = null,
    val bank: String? = null,
    val ref: String? = null,
    val balance: Long? = null,
    val source: Source,
    /** Identifies this exact message or statement row, so reading it twice never adds it twice. */
    val fingerprint: String,
    val raw: String = "",
    /** Why this probably isn't everyday money, in words for the person. Null for an ordinary payment. */
    val aside: String? = null,
    /** For a transfer: true when the money arrived in [accountHint] rather than left it. */
    val inward: Boolean = false,
    /** For a transfer between the person's own accounts: where it arrived. */
    val toHint: String? = null,
    val toBank: String? = null,
)

object Amounts {
    /** Reads "1,23,456.70", "₹ 500", "(250.00)", "-99" or "500.00 Cr" into paise. Null when it isn't an amount. */
    fun parse(text: String): Long? {
        var s = text.trim().replace('\u00A0', ' ')
        if (s.isEmpty()) return null
        var negative = false
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true
            s = s.substring(1, s.length - 1)
        }
        s = s.replace(Regex("(?i)(rs\\.?|inr|₹|\\$|€|£|usd|cr\\.?|dr\\.?)"), "").replace(",", "").replace(" ", "")
        if (s.startsWith("-") || s.endsWith("-")) {
            negative = true
            s = s.trim('-')
        }
        s = s.removePrefix("+").removeSuffix("+")
        if (!Regex("\\d*\\.?\\d+|\\d+\\.").matches(s) || s.count(Char::isDigit) > 15) return null
        val value = s.toBigDecimalOrNull() ?: return null
        val paise = value.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
        return if (negative) -paise else paise
    }
}

data class MoneyStyle(
    val symbol: String = "₹",
    /** 12,34,567 when true and 1,234,567 when false. */
    val lakhGrouping: Boolean = true,
    val showPaise: Boolean = false,
    val hidden: Boolean = false,
) {
    fun format(paise: Long, signed: Boolean = false): String {
        if (hidden) return "$symbol ••••"
        val negative = paise < 0
        val abs = kotlin.math.abs(paise)
        val rounded = if (showPaise) abs else (abs + 50) / 100 * 100
        val whole = group(rounded / 100)
        val text = if (showPaise) whole + "." + (rounded % 100).toString().padStart(2, '0') else whole
        val sign = if (negative) "−" else if (signed && paise > 0) "+" else ""
        return sign + symbol + text
    }

    /** Short form for tight spaces such as chart labels: 1.2L, 45k. */
    fun compact(paise: Long): String {
        if (hidden) return "••"
        val value = kotlin.math.abs(paise) / 100.0
        val sign = if (paise < 0) "−" else ""
        fun short(v: Double, unit: String): String {
            val t = if (v >= 100) Math.round(v).toString() else (Math.round(v * 10) / 10.0).toString().removeSuffix(".0")
            return sign + symbol + t + unit
        }
        return if (lakhGrouping) when {
            value >= 1e7 -> short(value / 1e7, "Cr")
            value >= 1e5 -> short(value / 1e5, "L")
            value >= 1e3 -> short(value / 1e3, "k")
            else -> short(value, "")
        } else when {
            value >= 1e9 -> short(value / 1e9, "B")
            value >= 1e6 -> short(value / 1e6, "M")
            value >= 1e3 -> short(value / 1e3, "k")
            else -> short(value, "")
        }
    }

    private fun group(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val tail = s.takeLast(3)
        val size = if (lakhGrouping) 2 else 3
        val head = s.dropLast(3).reversed().chunked(size).joinToString(",").reversed()
        return "$head,$tail"
    }
}
