package dev.gourav.hisab.core

import java.security.MessageDigest

/**
 * Turns a bank, card or wallet message into a transaction.
 *
 * Everything happens on the phone. Messages that are not about money that has already moved
 * (codes, offers, due dates, payment requests, failed payments) return null.
 */
object SmsParser {
    private val AMOUNT = Regex("(?i)(?:\\brs\\b\\.?|\\binr\\b\\.?|₹)\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)|(?<=\\brs\\.)([0-9][0-9,]*(?:\\.[0-9]{1,2})?)|(?:\\brs|\\binr)([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")
    // SBI leaves the currency out: "debited by 120.0 on date".
    private val BARE_AMOUNT = Regex("(?i)\\b(?:debited|credited)\\s+(?:by|for|with)\\s+([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")

    private val DEBIT = Regex("(?i)\\b(debited|debit(?=\\s+(?:of|for|by|rs|inr|a/c|alert))|spent|paid|sent|withdrawn|withdrawal|purchase[d]?|deducted|charged|transferred|used (?:for|at)|dr\\.?(?=\\s+(?:from|with|by)))(?![a-z])")
    private val CREDIT = Regex("(?i)\\b(credited|received|deposited|refunded|refund(?=\\s+of)|reversed|added to|cr\\.?(?=\\s+(?:to|by|with)))(?![a-z])")

    private val NOT_A_TRANSACTION = listOf(
        "\\botp\\b", "one[- ]time pass", "verification code", "\\bcvv\\b.*\\bvalid",
        "will be (?:debited|deducted|charged|credited|auto)", "to be debited", "shall be debited", "scheduled (?:for|on)",
        "(?:has|have) requested", "requesting (?:payment|money)", "collect request", "payment request",
        "\\bdeclined\\b", "\\bfailed\\b", "\\bunsuccessful\\b", "could not be (?:processed|completed)", "not (?:been )?processed",
        "\\bis due\\b", "\\bdue (?:on|date|by)\\b", "total due", "min(?:imum)?\\.? (?:amt|amount)", "statement (?:is|for|has)", "e-?statement",
        "pre-?approved", "\\bapply (?:now|for)\\b", "\\beligible\\b", "\\bget (?:up ?to|flat|rs|₹)", "\\bwin\\b", "\\bcashback (?:up ?to|offer)", "\\boffer\\b", "\\blimit (?:increase|enhance)",
        "mandate (?:is |has been )?(?:successfully )?(?:created|registered|set)", "insufficient", "low balance", "\\brecharge now\\b",
    ).map { Regex("(?i)$it") }

    private val ACCOUNT = Regex("(?i)(?:a/c|\\bac\\b|\\bacct?\\b|\\baccount\\b|\\bcard\\b|\\bwallet\\b)\\s*(?:no\\.?|number|ending(?:\\s+(?:with|in))?|bearing)?\\s*[:.\\-]?\\s*(?:no\\.?\\s*)?[xX*.•]*\\s?-?([0-9]{3,18})\\b")
    private val MASKED = Regex("(?i)(?:[xX*]{2,}|\\bx|\\*)([0-9]{3,6})\\b")
    private val REF = Regex("(?i)(?:\\bref(?:erence)?\\b|\\brefno\\b|\\brrn\\b|\\butr\\b|\\bupi\\b|\\bimps\\b|\\bneft\\b|\\btxn\\b|\\btransaction\\b)\\s*(?:ref(?:erence)?)?\\s*(?:no|number|id|#)?[\\s.:#/\\-]*(?:p2[ma]/)?([a-z]{0,6}[0-9]{8,22})\\b")
    private val BALANCE = Regex("(?i)(avl\\.?|avbl\\.?|avail(?:able)?\\.?|new|clr|clear|total|updated|a/c|current)?\\s*\\b(bal(?:ance)?|lmt|limit|avlbal)\\b[^0-9]{0,24}?(?:rs\\.?|inr|₹)?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")

    private const val STOP = "(?=\\s+(?:on|ref|refno|upi|via|dated|dt|thru|using|avl|avbl|available|bal|if|not|info|from|by|towards|is|has|at|for|successfully|your|txn|at)\\b|\\s*[.;,]\\s|\\s*\\(|\\s*-\\s*[A-Z]{3}|[.;(]?\\s*$|\\s+[0-9]{1,2}[-/ ])"
    private val NAME = "([A-Za-z0-9][A-Za-z0-9 &'@._*/\\-]{1,48}?)"
    private val DEBIT_TO = listOf(
        Regex("(?i)\\btrf to\\s+$NAME$STOP"),
        Regex("(?i);\\s*$NAME\\s+credited"),
        Regex("(?i)\\bUPI/P2[MA]/[0-9]+/$NAME(?=/|\\s{2,}|\\n|$|\\s+(?:not|if|avl|bal)\\b)"),
        Regex("(?i)\\binfo\\s*[:\\-]\\s*(?:UPI[/\\-])?$NAME(?=[/.]\\s|\\.|;|$|\\s+(?:avl|bal|if|not)\\b)"),
        Regex("(?i)\\b(?:at|towards)\\s+$NAME$STOP"),
        Regex("(?i)\\bto\\s+(?!your\\b|a/c\\b|ac\\b|account\\b|block\\b|report\\b|know\\b|dispute\\b|stop\\b|[0-9]{6,})$NAME$STOP"),
        Regex("(?i)\\bfor\\s+(?!rs\\b|inr\\b|upi\\b|any\\b|a/c\\b)$NAME$STOP"),
    )
    private val CREDIT_FROM = listOf(
        Regex("(?i)\\b(?:transfer|trf|received|credited)?\\s*from\\s+(?!your\\b|a/c\\b|ac\\b|account\\b)$NAME$STOP"),
        Regex("(?i)\\bby\\s+(?!rs\\b|inr\\b|a/c\\b|[0-9])$NAME$STOP"),
        Regex("(?i)\\binfo\\s*[:\\-]\\s*$NAME(?=[/.]\\s|\\.|;|$)"),
        Regex("(?i)\\bUPI/P2[MA]/[0-9]+/$NAME(?=/|\\s{2,}|\\n|$)"),
        Regex("(?i)\\bfor\\s+(?!rs\\b|inr\\b|upi\\b)$NAME$STOP"),
    )

    /** Business senders look like "AD-HDFCBK" or "VM-SBIUPI-S". A phone number is a person, not a bank. */
    fun isBusinessSender(sender: String): Boolean {
        val s = sender.trim()
        if (s.isEmpty() || Regex("\\+?[0-9 \\-]{7,}").matches(s)) return false
        return s.any { it.isLetter() }
    }

    fun parse(sender: String, body: String, receivedAt: Long): Candidate? {
        val text = body.replace(Regex("[\\r\\n]+"), " \n ").replace('\u00A0', ' ').trim()
        val flat = text.replace(Regex("\\s+"), " ")
        if (flat.length < 15 || NOT_A_TRANSACTION.any { it.containsMatchIn(flat) }) return null

        // Set the balance aside first so it is never mistaken for the amount.
        val balanceMatch = BALANCE.find(flat)
        val balance = balanceMatch?.takeIf { it.groupValues[2].lowercase().startsWith("bal") || it.groupValues[2].equals("avlbal", true) }
            ?.let { Amounts.parse(it.groupValues[3]) }
        val work = BALANCE.replace(flat, " ")

        val debit = DEBIT.find(work)
        val credit = CREDIT.find(work)
        val cardBill = Regex("(?i)(payment|rs|inr|₹).{0,60}\\b(received|credited)\\b.{0,60}\\bcard\\b").containsMatchIn(work) &&
            !Regex("(?i)refund|revers").containsMatchIn(work) && !Regex("(?i)spent").containsMatchIn(work)
        if (debit == null && credit == null) return null
        val isDebit = when {
            debit == null -> false
            credit == null -> true
            else -> debit.range.first < credit.range.first
        }
        val verbAt = (if (isDebit) debit!! else credit!!).range.first

        val amounts = AMOUNT.findAll(work).mapNotNull { m ->
            val g = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: return@mapNotNull null
            Amounts.parse(g)?.let { m.range.first to it }
        }.toList()
        val amount = amounts.minByOrNull { kotlin.math.abs(it.first - verbAt) }?.second
            ?: BARE_AMOUNT.find(work)?.let { Amounts.parse(it.groupValues[1]) }
            ?: return null
        if (amount <= 0) return null

        val account = (ACCOUNT.find(work)?.groupValues?.get(1) ?: MASKED.find(work)?.groupValues?.get(1))?.takeLast(4)
        val ref = REF.find(work)?.groupValues?.get(1)?.uppercase()
        val bank = bankName(sender) ?: bankInText(flat)

        val atm = Regex("(?i)\\batm\\b|\\bcash withdraw").containsMatchIn(work) && isDebit
        val type = if (cardBill) TxType.TRANSFER else if (isDebit) TxType.EXPENSE else TxType.INCOME
        val merchant = when {
            cardBill -> "Card bill payment"
            atm -> "ATM withdrawal"
            else -> findMerchant(work, isDebit) ?: if (isDebit) "Payment" else "Money received"
        }
        return Candidate(
            type = type, amount = amount, date = receivedAt, merchant = merchant, accountHint = account, bank = bank,
            ref = ref, balance = balance, source = Source.SMS,
            fingerprint = "sms:" + hash("${senderCore(sender)}|$receivedAt|$flat"), raw = body.trim(),
        )
    }

    private fun findMerchant(text: String, isDebit: Boolean): String? {
        for (p in if (isDebit) DEBIT_TO else CREDIT_FROM) {
            val name = p.find(text)?.groupValues?.get(1)?.let(Merchants::tidy) ?: continue
            if (name.length >= 2 && name.any(Char::isLetter) && !Regex("(?i)(hdfc|icici|sbi|axis|kotak)? ?bank( card| a/?c.*)?|your.*|upi|a/?c.*|account.*").matches(name)) return name
        }
        return null
    }

    private fun senderCore(sender: String): String {
        val parts = sender.uppercase().split('-').filter { it.isNotBlank() }
        return parts.firstOrNull { it.length > 2 } ?: sender.uppercase()
    }

    private val BANKS = listOf(
        "HDFC" to "HDFC Bank", "SBICRD" to "SBI Card", "SBI" to "SBI", "ICICI" to "ICICI Bank", "AXIS" to "Axis Bank", "KOTAK" to "Kotak Bank",
        "PNB" to "PNB", "BOB" to "Bank of Baroda", "BARODA" to "Bank of Baroda", "CANBNK" to "Canara Bank", "CANARA" to "Canara Bank",
        "UNION" to "Union Bank", "IDFC" to "IDFC First Bank", "INDUS" to "IndusInd Bank", "YESB" to "Yes Bank", "FEDB" to "Federal Bank", "FEDERAL" to "Federal Bank",
        "RBLB" to "RBL Bank", "AUBANK" to "AU Bank", "BANDHN" to "Bandhan Bank", "BANDHAN" to "Bandhan Bank", "IDBI" to "IDBI Bank", "INDBNK" to "Indian Bank", "INDIANBANK" to "Indian Bank",
        "IOBCHN" to "Indian Overseas Bank", "UCOB" to "UCO Bank", "CENTBK" to "Central Bank", "MAHABK" to "Bank of Maharashtra", "BOIIND" to "Bank of India",
        "PAYTM" to "Paytm", "PYTM" to "Paytm", "AMEX" to "Amex", "CITI" to "Citi", "HSBC" to "HSBC", "SCBANK" to "Standard Chartered", "SCBNK" to "Standard Chartered", "DBS" to "DBS Bank",
        "ONECRD" to "OneCard", "AIRBNK" to "Airtel Payments Bank", "JUPITER" to "Jupiter", "SLICE" to "slice", "PHONPE" to "PhonePe", "AMZNPY" to "Amazon Pay",
    )

    fun bankName(sender: String): String? {
        val core = senderCore(sender)
        return BANKS.firstOrNull { core.contains(it.first) }?.second
    }

    private fun bankInText(text: String): String? =
        Regex("(?i)\\b(HDFC|ICICI|SBI|Axis|Kotak|IDFC First|IndusInd|Yes|Federal|Canara|Union|Bandhan|IDBI|PNB)\\b(?: Bank)?").find(text)?.let { m ->
            val key = m.groupValues[1].uppercase()
            BANKS.firstOrNull { it.second.uppercase().startsWith(key) }?.second
        }

    fun hash(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}

object Merchants {
    private val ACRONYMS = setOf("ATM", "EMI", "LIC", "SBI", "ICICI", "HDFC", "IRCTC", "IDFC", "UPI", "BSNL", "CESC")

    /** Turns "SWIGGY*ORDER", "zomato@hdfcbank" or "UPI-RAHUL SHARMA-..." into something a person would write. */
    fun tidy(raw: String): String {
        var s = raw.trim().trim('.', ',', '-', '/', '*', ':', ';', ' ')
        if (s.contains('@')) s = s.substringBefore('@').replace('.', ' ').replace('_', ' ')
        s = s.replace(Regex("(?i)^(vpa|upi|pos|ecom|m/s|mr|mrs|ms)[\\s:/\\-]+"), "")
            .replace(Regex("(?i)\\b(pvt|private|ltd|limited|india pvt|llp)\\b\\.?"), "")
            .replace('*', ' ').replace('_', ' ').replace(Regex("\\s+"), " ").trim()
        if (s.isEmpty()) return s
        val shouting = s.none { it.isLowerCase() } || s.none { it.isUpperCase() }
        return if (!shouting) s else s.split(' ').joinToString(" ") { w ->
            if (w.uppercase() in ACRONYMS || w.length <= 4 && w.none { it.isLowerCase() || it.uppercaseChar() in "AEIOUY" }) w.uppercase()
            else w.lowercase().replaceFirstChar { it.uppercase() }
        }
    }

    /** Groups the same shop together however the bank happens to spell it. */
    fun key(name: String): String = name.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\b[0-9]{3,}\\b"), " ").replace(Regex("\\s+"), " ").trim()
}
