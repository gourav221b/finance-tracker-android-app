package dev.gourav.hisab.core

/** The categories a new install starts with. People can rename, recolour, hide or add to all of them. */
data class CategorySeed(val key: String, val name: String, val icon: String, val color: Int, val type: TxType, val words: List<String> = emptyList(), val counts: Boolean = true)

object Categories {
    val seeds = listOf(
        CategorySeed("groceries", "Groceries", "basket", 0, TxType.EXPENSE, listOf("blinkit", "zepto", "bigbasket", "grofers", "instamart", "dmart", "spencer", "jiomart", "supermarket", "kirana", "grocery", "reliance fresh", "reliance smart", "more retail", "country delight", "milk")),
        CategorySeed("food", "Eating out", "restaurant", 1, TxType.EXPENSE, listOf("swiggy", "zomato", "eatclub", "dominos", "domino s", "pizza", "kfc", "mcdonald", "burger", "starbucks", "cafe", "coffee", "restaurant", "biryani", "bakery", "chai", "food", "dineout", "eats", "sweets", "arsalan", "wow momo")),
        CategorySeed("transport", "Getting around", "bus", 2, TxType.EXPENSE, listOf("uber", "ola", "rapido", "namma yatri", "metro", "irctc", "yatri sathi", "redbus", "parking", "fastag", "toll", "blusmart")),
        CategorySeed("fuel", "Fuel", "fuel", 3, TxType.EXPENSE, listOf("petrol", "fuel", "hpcl", "bpcl", "iocl", "indian oil", "indianoil", "bharat petroleum", "hindustan petroleum", "shell", "nayara")),
        CategorySeed("shopping", "Shopping", "bag", 4, TxType.EXPENSE, listOf("amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "tata cliq", "croma", "decathlon", "ikea", "zara", "lifestyle", "pantaloons", "westside", "zudio", "trends", "snapdeal", "lenskart")),
        CategorySeed("home", "Home and rent", "home", 5, TxType.EXPENSE, listOf("rent", "nobroker", "maintenance", "society", "urban company", "urbanclap", "furniture", "pepperfry")),
        CategorySeed("utilities", "Bills", "bolt", 6, TxType.EXPENSE, listOf("electricity", "cesc", "wbsedcl", "bescom", "tata power", "adani", "gas", "indane", "airtel", "jio", "vodafone", "bsnl", "broadband", "act fibernet", "recharge", "dth", "tata play", "billdesk", "water bill")),
        CategorySeed("subscriptions", "Subscriptions", "repeat", 7, TxType.EXPENSE, listOf("netflix", "spotify", "hotstar", "prime video", "youtube", "google play", "google one", "apple", "icloud", "sonyliv", "zee5", "anthropic", "openai", "chatgpt", "github", "cloudflare", "vercel", "adobe", "canva", "notion", "figma")),
        CategorySeed("health", "Health", "health", 8, TxType.EXPENSE, listOf("pharmacy", "apollo", "pharmeasy", "1mg", "netmeds", "medplus", "hospital", "clinic", "diagnostic", "doctor", "medical", "practo", "cult fit", "cultfit", "gym")),
        CategorySeed("fun", "Fun", "movie", 9, TxType.EXPENSE, listOf("bookmyshow", "pvr", "inox", "cinema", "steam", "playstation", "gaming", "district")),
        CategorySeed("travel", "Travel", "flight", 10, TxType.EXPENSE, listOf("makemytrip", "goibibo", "cleartrip", "ixigo", "indigo", "air india", "akasa", "vistara", "oyo", "airbnb", "booking com", "hotel", "agoda", "easemytrip")),
        CategorySeed("education", "Learning", "school", 12, TxType.EXPENSE, listOf("udemy", "coursera", "school", "college", "university", "tuition", "byju", "unacademy", "books", "kindle")),
        CategorySeed("cash", "Cash withdrawal", "cash", 22, TxType.EXPENSE, listOf("atm withdrawal", "cash withdrawal", "atw", "nwd")),
        CategorySeed("invest", "Investments", "growth", 17, TxType.EXPENSE, listOf("zerodha", "groww", "upstox", "indmoney", "mutual fund", "sip", "nps", "ppf", "kuvera", "coin", "smallcase", "bse limited", "nse clearing", "iccl"), counts = false),
        CategorySeed("loans", "Loans and EMI", "bank", 14, TxType.EXPENSE, listOf("emi", "loan", "bajaj fin", "home credit", "cred")),
        CategorySeed("fees", "Bank charges", "receipt", 23, TxType.EXPENSE, listOf("charges", "annual fee", "late fee", "gst", "penalty", "amc", "tds", "tax deducted")),
        CategorySeed("other", "Everything else", "dots", 11, TxType.EXPENSE),
        CategorySeed("salary", "Salary", "work", 2, TxType.INCOME, listOf("salary", "payroll", "sal credit", "wages")),
        CategorySeed("interest", "Interest", "growth", 6, TxType.INCOME, listOf("interest", "int pd", "dividend")),
        CategorySeed("refund", "Refunds", "undo", 4, TxType.INCOME, listOf("refund", "reversal", "cashback", "reversed")),
        CategorySeed("income", "Other income", "wallet", 0, TxType.INCOME),
    )

    fun guess(text: String, type: TxType): String? {
        if (type == TxType.TRANSFER) return null
        val hay = " " + Merchants.key(text) + " "
        return seeds.filter { it.type == type }
            .flatMap { seed -> seed.words.filter { hay.contains(" $it ") || (it.length >= 5 && hay.contains(it)) }.map { seed.key to it.length } }
            .maxByOrNull { it.second }?.first ?: if (type == TxType.EXPENSE) "other" else "income"
    }
}
