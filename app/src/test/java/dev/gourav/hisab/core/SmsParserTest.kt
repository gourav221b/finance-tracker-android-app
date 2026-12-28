package dev.gourav.hisab.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The messages follow the wording Indian banks use. Every name, number and amount is made up. */
class SmsParserTest {
    private fun read(sender: String, body: String) = SmsParser.parse(sender, body, 1_765_500_000_000)

    private fun expect(sender: String, body: String, type: TxType, amount: Long, merchant: String?, account: String?, ref: String? = null, balance: Long? = null) {
        val c = read(sender, body)
        assertNotNull("Not read: $body", c)
        c!!
        assertEquals(body, type, c.type)
        assertEquals(body, amount, c.amount)
        if (merchant != null) assertEquals(body, merchant, c.merchant)
        assertEquals(body, account, c.accountHint)
        if (ref != null) assertEquals(body, ref, c.ref)
        assertEquals(body, balance, c.balance)
        assertNull("$body: ${c.aside}", c.aside)
    }

    private fun expectAside(sender: String, body: String, why: String) {
        val c = read(sender, body) ?: return // Not reading it at all is just as good.
        assertEquals(body, why, c.aside)
    }

    private fun message(minute: Int, body: String) = SmsParser.parse("VM-HDFCBK", body, 1_765_500_000_000 + minute * 60_000L)!!

    @Test fun debits() {
        expect("VM-HDFCBK", "Sent Rs.120.00\nFrom HDFC Bank A/C *1234\nTo SWIGGY\nOn 12/12/25\nRef 534612345678\nNot You?\nCall 18002586161/SMS BLOCK UPI to 7308080808", TxType.EXPENSE, 12000, "Swiggy", "1234", "534612345678")
        expect("AD-HDFCBK", "Spent Rs.450 On HDFC Bank Card 1234 At AMAZON PAY On 2025-12-12:10:11:12.Not You? To Block+Reissue Call 18002586161", TxType.EXPENSE, 45000, "Amazon Pay", "1234")
        expect("JD-SBIUPI", "Dear UPI user A/C X1234 debited by 120.0 on date 12Dec25 trf to RAHUL SHARMA Refno 534612345679. If not u? call 1800111109. -SBI", TxType.EXPENSE, 12000, "Rahul Sharma", "1234", "534612345679")
        expect("VK-ICICIT", "ICICI Bank Acct XX123 debited for Rs 240.00 on 12-Dec-25; ZOMATO credited. UPI:534612345670. Call 18002662 for dispute. SMS BLOCK 123 to 9215676766.", TxType.EXPENSE, 24000, "Zomato", "123", "534612345670")
        expect("AX-AXISBK", "INR 500.00 debited\nA/c no. XX1234\n12-12-25, 14:30:10\nUPI/P2M/534612345671/BLINKIT\nNot you? SMS BLOCKUPI Cust ID to 919951860002\nAxis Bank", TxType.EXPENSE, 50000, "Blinkit", "1234", "534612345671")
        expect("VM-KOTAKB", "Sent Rs.50.00 from Kotak Bank AC X1234 to paytmqr281005@paytm on 12-12-25.UPI Ref 534612345672. Not you, https://kotak.com/KBANKT/Fraud", TxType.EXPENSE, 5000, null, "1234", "534612345672")
        expect("VM-SBICRD", "Rs.1,250.00 spent on your SBI Credit Card ending 1234 at FLIPKART on 12/12/25. Trxn. not done by you? Report at https://sbicard.com/Dispute", TxType.EXPENSE, 125000, "Flipkart", "1234")
        expect("BP-PNBSMS", "A/c XX1234 debited INR 500.00 Dt 12-12-25 14:30 thru UPI:534612345673.Bal INR 1000.50 Not u?Fwd this SMS to 9264092640 to block UPI.-PNB", TxType.EXPENSE, 50000, null, "1234", "534612345673", 100050)
        expect("AD-BOBTXN", "Rs.200.00 Dr. from A/C XXXXXX1234 and Cr. to teastall@ybl. Ref:534612345674. AvlBal:Rs1200.50(2025:12:12 10:00:00). Not you? Call 18005700-BOB", TxType.EXPENSE, 20000, "Teastall", "1234", "534612345674", 120050)
        expect("CP-IDFCFB", "Your A/C XXXXXXX1234 is debited by INR 299.00 on 12/12/25 10:20. New Bal :INR 1,000.00. Team IDFC FIRST Bank", TxType.EXPENSE, 29900, null, "1234", null, 100000)
        expect("VM-HDFCBK", "Rs.2000 withdrawn from HDFC Bank Card x1234 at SBI ATM KOLKATA on 2025-12-12:18:01:02. Avl bal: Rs.45,000.00", TxType.EXPENSE, 200000, "ATM withdrawal", "1234", null, 4500000)
        expect("JX-CANBNK", "An amount of INR 1,00,500.00 has been DEBITED to your account XXXX1234 on 12/12/2025. Total Avail.bal INR 2,500.00. - Canara Bank", TxType.EXPENSE, 10050000, null, "1234", null, 250000)
        expect("VM-ICICIB", "INR 899.00 spent using ICICI Bank Card XX1234 on 12-Dec-25 on NETFLIX. Avl Limit: INR 95,000.00. If not you, call 1800 2662", TxType.EXPENSE, 89900, null, "1234")
    }

    @Test fun credits() {
        expect("VM-HDFCBK", "Credit Alert!\nRs.500.00 credited to HDFC Bank A/c XX1234 on 12-12-25 from VPA rahul.s@okaxis (UPI 534612345675)", TxType.INCOME, 50000, "Rahul S", "1234", "534612345675")
        expect("JD-SBIINB", "Dear SBI User, your A/c X1234-credited by Rs.500 on 12Dec25 transfer from RAHUL SHARMA Ref No 534612345676 -SBI", TxType.INCOME, 50000, "Rahul Sharma", "1234", "534612345676")
        expect("VM-KOTAKB", "Received Rs.500.00 in your Kotak Bank AC X1234 from rahul@okaxis on 12-12-25.UPI Ref:534612345677.", TxType.INCOME, 50000, "Rahul", "1234", "534612345677")
        expect("VM-HDFCBK", "Update! INR 85,000.00 deposited in HDFC Bank A/c XX1234 on 01-DEC-25 for SALARY ACME CORP.Avl bal INR 94,550.00. Cheque deposits in A/C are subject to clearing", TxType.INCOME, 8500000, "Salary Acme Corp", "1234", null, 9455000)
        expect("VK-ICICIT", "Dear Customer, Acct XX123 is credited with Rs 750.00 on 12-Dec-25 from ANITA ROY. UPI:534612345678-ICICI Bank.", TxType.INCOME, 75000, "Anita Roy", "123", "534612345678")
        expect("VM-HDFCBK", "You have received a payment of Rs.700.00 from RAHUL SHARMA in your A/c XX1234 on 12-12-25.", TxType.INCOME, 70000, "Rahul Sharma", "1234")
        expect("VK-ICICIT", "Interest of Rs 512.00 on FD XX5566 credited to your Acct XX123 on 31-Dec-25.", TxType.INCOME, 51200, "Interest", "123")
    }

    @Test fun cardBillIsNotIncomeOrSpending() {
        expect("VM-SBICRD", "Payment of Rs.12,000.00 has been received on your SBI Credit Card ending 1234 on 12/12/25.", TxType.TRANSFER, 1200000, "Card bill payment", "1234")
    }

    @Test fun depositsAreTransfersNotSpending() {
        expect("VM-HDFCBK", "Rs.50000.00 debited from A/c XX1234 on 12-12-25 for opening of FD XX9988. Avl bal Rs.12000.00", TxType.TRANSFER, 5000000, "Into a deposit", "1234", null, 1200000)
        expect("VM-HDFCBK", "Your FD XX9988 has matured. Rs.53,250.00 credited to A/c XX1234 on 12-12-25.", TxType.TRANSFER, 5325000, "From a deposit", "1234")
        assertTrue(read("VM-HDFCBK", "Your FD XX9988 has matured. Rs.53,250.00 credited to A/c XX1234 on 12-12-25.")!!.inward)
    }

    @Test fun messagesThatAreNotEverydayMoney() {
        val tax = "Tax taken from a deposit or income"
        expectAside("VM-HDFCBK", "TDS of Rs.450.00 deducted on interest paid for your Fixed Deposit A/c XX9988 on 30-DEC-25.", tax)
        expectAside("AD-SBIINB", "Dear Customer, Rs.500.00 debited towards TDS from TD A/c XXXX7711 on 30Dec25 -SBI", tax)
        expectAside("VM-AXISBK", "INR 312.00 debited from A/c no. XX1234 on 31-12-25 towards TDS for FY 2025-26", tax)
        expectAside("VK-ICICIT", "Interest of Rs 512.00 credited to your FD A/c XX5566 on 31-Dec-25.", "Inside a deposit, not your everyday account")
        expectAside("JD-SBIINB", "Rs 1000 credited to your Recurring Deposit account XXXXX8812 on 05Dec25 -SBI", "Inside a deposit, not your everyday account")
        expectAside("VM-HDFCBK", "Dear Customer, INR 5,000.00 has been credited to the beneficiary a/c XX4455 via NEFT on 12-12-25. Ref N123456789", "Confirms a transfer you already made")
        expectAside("AX-AIRTEL", "Hi, we have received your payment of Rs 499 for Airtel mobile 98XXXXXX10. Thank you.", "A company confirming your payment")
        expectAside("VM-LICIND", "Premium of Rs.12,000 received for policy XX3344. Thank you for the payment.", "A company confirming your payment")
        expectAside("VM-HDFCBK", "Payment of Rs 8,500 received towards Loan A/c XX6677 on 05-12-25.", "Inside a loan account")
        expectAside("VM-EPFOHO", "Dear XXXX1122, your passbook balance against KN/BNG is Rs. 1,20,000. Contribution of Rs. 3,600 for due month Nov-25 has been received.", "A retirement fund update")
        expectAside("VM-CAMSMF", "Your purchase of Rs.5,000 in Axis Bluechip Fund, folio 9911 processed. Units 98.1, NAV 50.9", "An investment update")
        expectAside("VM-HDFCBK", "Rs.15000 blocked in A/c XX1234 towards IPO ASBA application debited on allotment.", "Money on hold, not spent")
        expectAside("AX-AMAZON", "Refund of Rs 349.00 for your order has been credited to your account XX1234.", "A shop's refund notice. Your bank tells you when it arrives")
        expectAside("VM-SWIGGY", "Rs 250 paid for your order. Enjoy your meal!", "Not from a bank")
    }

    @Test fun depositsAndLoansNeverBecomeTheAccount() {
        assertNull(read("VK-ICICIT", "Interest of Rs 512.00 credited to your FD A/c XX5566 on 31-Dec-25.")!!.accountHint)
        assertNull(read("VM-HDFCBK", "Payment of Rs 8,500 received towards Loan A/c XX6677 on 05-12-25.")!!.accountHint)
        assertEquals("1234", read("VM-HDFCBK", "Rs.8500 debited from A/c XX1234 for EMI of Loan A/c XX6677 on 05-12-25")!!.accountHint)
    }

    @Test fun groupsAccountsSoAPersonCanChoose() {
        val list = listOf(
            message(1, "Sent Rs.120.00 From HDFC Bank A/C *1234 To SWIGGY On 12/12/25 Ref 534612345601"),
            message(2, "Sent Rs.80.00 From HDFC Bank A/C *1234 To ZOMATO On 12/12/25 Ref 534612345602"),
            message(3, "Spent Rs.450 On HDFC Bank Debit Card 4321 At DMART On 2025-12-12:10:11:12."),
            read("VK-ICICIT", "ICICI Bank Acct XX123 debited for Rs 240.00 on 12-Dec-25; ZOMATO credited. UPI:534612345670.")!!,
        )
        val found = Found.accounts(list)
        assertEquals(listOf("HDFC Bank|1234" to 2, "HDFC Bank|4321" to 1, "ICICI Bank|123" to 1).toSet(), found.map { it.key to it.payments }.toSet())
        assertTrue(found.first { it.digits == "4321" }.debitCard)
        assertFalse(found.first { it.digits == "1234" }.card)
    }

    @Test fun movingMoneyBetweenOwnAccountsIsFoundOnce() {
        val out = read("VM-HDFCBK", "Rs.5000.00 debited from A/c XX1234 on 12-12-25 to GOURAV Ref 534612345603")!!
        val into = read("VK-ICICIT", "Dear Customer, Acct XX123 is credited with Rs 5000.00 on 12-Dec-25 from GOURAV. UPI:534612345603-ICICI Bank.")!!
        val salary = read("VK-ICICIT", "Dear Customer, Acct XX123 is credited with Rs 5000.00 on 12-Dec-25 from ACME. UPI:534612345699-ICICI Bank.")!!
        val ids = mapOf("1234" to 1L, "123" to 2L)
        assertEquals(mapOf(1 to 2), Found.ownTransfers(listOf(salary, out, into)) { ids[it.accountHint] })
        assertEquals("one account under two numbers", emptyMap<Int, Int>(), Found.ownTransfers(listOf(out, into)) { 1L })
    }

    @Test fun messagesThatMovedNoMoney() {
        listOf(
            "123456 is your OTP for Rs.500.00 at AMAZON on HDFC Bank card ending 1234. Do not share it with anyone.",
            "Rs.499 will be debited from your HDFC Bank A/c XX1234 on 15-12-25 for NETFLIX mandate.",
            "Your SBI Credit Card statement is ready. Total due Rs.12,000. Minimum due Rs.600. Due date 25-12-25.",
            "RAHUL has requested Rs.500 on Google Pay. On approval, Rs.500 will be debited from your account.",
            "Your payment of Rs.500 to SWIGGY failed. Any amount debited will be reversed in 3 days.",
            "Get up to Rs.500 cashback on your next recharge! Pay with Paytm now.",
            "You are eligible for a pre-approved loan of Rs.5,00,000. Apply now.",
            "Txn of Rs.900 on card XX1234 declined due to insufficient balance.",
            "Your available balance in A/c XX1234 is Rs.5,000.00 as on 12-12-25.",
            "Hi, are we meeting at 5 today? I paid already",
        ).forEach { assertNull(it, read("VM-HDFCBK", it)) }
    }

    @Test fun onlyBusinessesCountAsBanks() {
        assertTrue(SmsParser.isBusinessSender("VM-HDFCBK"))
        assertTrue(SmsParser.isBusinessSender("JD-SBIUPI-S"))
        assertFalse(SmsParser.isBusinessSender("+919812345678"))
        assertFalse(SmsParser.isBusinessSender("98123 45678"))
    }

    @Test fun sameMessageHasSameFingerprint() {
        val body = "Sent Rs.120.00 From HDFC Bank A/C *1234 To SWIGGY On 12/12/25 Ref 534612345678"
        assertEquals(read("VM-HDFCBK", body)!!.fingerprint, read("AD-HDFCBK", body)!!.fingerprint)
    }
}
