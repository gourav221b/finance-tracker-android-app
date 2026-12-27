package dev.gourav.hisab.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/$name")!!.readBytes()
    private fun rows(t: Table) = StatementParser.parse(t, StatementParser.detect(t)).rows.map { it.candidate }

    @Test fun oldExcelStatement() {
        val sheets = SheetReaders.read(file("hdfc.xls"))
        val parsed = StatementParser.parse(sheets[0], StatementParser.detect(sheets[0]))
        val r = parsed.rows.map { it.candidate }
        assertEquals("1234", parsed.accountHint)
        assertEquals(listOf(45000L, 8500000L, 200000L, 2000L, 2000L), r.map { it.amount })
        assertEquals(listOf(TxType.EXPENSE, TxType.INCOME, TxType.EXPENSE, TxType.EXPENSE, TxType.EXPENSE), r.map { it.type })
        assertEquals(listOf("Swiggy", "Acme Payroll", "ATM withdrawal", "Chai Stall", "Chai Stall"), r.map { it.merchant })
        assertEquals("533512345678", r[0].ref)
        assertEquals("HDFC Bank", r[0].bank)
        assertEquals(LocalDate.of(2025, 12, 1), r[0].date.toDay())
    }

    @Test fun longStringTablesSurviveRecordBreaks() {
        val big = SheetReaders.read(file("hdfc.xls"))[1]
        assertEquals(3000, big.size)
        big.forEachIndexed { i, r ->
            assertEquals("Row $i ₹ long unique text to force string table continuation ${"x".repeat(i % 50)}".trim(), r[0])
            assertEquals(java.math.BigDecimal(i * 1.25).stripTrailingZeros().toPlainString(), r[1])
        }
    }

    @Test fun modernExcelAndItsOldFormatCopyAgree() {
        for (name in listOf("sheet.xlsx", "sheet-libreoffice.xls")) {
            val t = SheetReaders.read(file(name))[0]
            val parsed = StatementParser.parse(t, StatementParser.detect(t))
            assertEquals(name, listOf(TxType.EXPENSE to 20000L, TxType.INCOME to 1250050L), parsed.rows.map { it.candidate.type to it.candidate.amount })
            assertEquals(name, LocalDate.of(2025, 12, 5), parsed.rows[0].candidate.date.toDay())
            assertEquals(name, "Freelance & design", parsed.rows[1].candidate.merchant)
            assertEquals(name, "Getting around", parsed.rows[0].categoryName)
        }
    }

    @Test fun csvWithDebitCreditFlag() {
        val r = rows(SheetReaders.csv("Txn Date,Description,Amount,Dr / Cr,Balance\n05-Dec-2025,\"UPI/533712345678/Payment, tea/teastall@ybl\",\"1,020.50\",DR,100\n06-Dec-2025,Interest paid,12.00,CR,112"))
        assertEquals(listOf(TxType.EXPENSE to 102050L, TxType.INCOME to 1200L), r.map { it.type to it.amount })
        assertEquals("533712345678", r[0].ref)
    }

    @Test fun sbiStyleTabSeparatedFileNamedXls() {
        val text = "Account Number\t:\t_00000011111234\nTxn Date\tValue Date\tDescription\tRef No./Cheque No.\t        Debit\tCredit\tBalance\n1 Dec 2025\t1 Dec 2025\tTO TRANSFER-UPI/DR/533512345678/RAHUL SH/YESB/rahul@ybl/Payment--\t \t450.00\t \t9,550.00\n2 Dec 2025\t2 Dec 2025\tBY TRANSFER-NEFT*CITI0000001*N336*ACME--\t \t \t85,000.00\t94,550.00\n"
        assertEquals(FileKind.TEXT, SheetReaders.kind(text.toByteArray()))
        val r = rows(SheetReaders.csv(text))
        assertEquals(listOf(TxType.EXPENSE to 45000L, TxType.INCOME to 8500000L), r.map { it.type to it.amount })
        assertEquals("Rahul SH", r[0].merchant)
    }

    @Test fun htmlPretendingToBeExcel() {
        val r = rows(SheetReaders.read("<html><table><tr><th>Date</th><th>Particulars</th><th>Debit</th><th>Credit</th></tr><tr><td>01/12/2025</td><td>POS&nbsp;DMART</td><td>999.00</td><td></td></tr></table></html>".toByteArray())[0])
        assertEquals(99900L, r.single().amount)
    }

    @Test fun signedAmountsAndAmericanDates() {
        val r = rows(SheetReaders.csv("Date,Payee,Amount\n12/25/2025,Gift shop,-20\n12/26/2025,Refund,5"))
        assertEquals(listOf(TxType.EXPENSE, TxType.INCOME), r.map { it.type })
        assertEquals(LocalDate.of(2025, 12, 25), r[0].date.toDay())
    }

    @Test fun plainListOfSpending() {
        val r = rows(SheetReaders.csv("2025-12-01,Milk,60\n2025-12-02,Bus,20"))
        assertEquals(listOf(TxType.EXPENSE to 6000L, TxType.EXPENSE to 2000L), r.map { it.type to it.amount })
        assertEquals("Milk", r[0].merchant)
    }

    @Test fun pdfUsesTheRunningBalance() {
        val text = """
            Statement of account  Account No : 50100012341234
            Date Narration Chq./Ref.No. Value Dt Withdrawal Amt. Deposit Amt. Closing Balance
            Opening Balance 10,000.00
            01/12/25 UPI-SWIGGY-SWIGGY@YBL-YESB0000001 0000533512345678 01/12/25 450.00 9,550.00
            533512345678-ORDER
            02/12/25 NEFT CR-CITI0000001-ACME CORP 02/12/25 85,000.00 94,550.00
            03/12/25 UPI-CHAI STALL-PAYTMQR@PAYTM 03/12/25 20.00 94,530.00
            Page No .: 1
        """.trimIndent()
        val p = PdfStatement.parse(text)
        assertEquals("1234", p.accountHint)
        assertEquals(listOf(TxType.EXPENSE to 45000L, TxType.INCOME to 8500000L, TxType.EXPENSE to 2000L), p.rows.map { it.candidate.type to it.candidate.amount })
        assertEquals("Swiggy", p.rows[0].candidate.merchant)
        assertEquals("533512345678", p.rows[0].candidate.ref)
    }

    @Test fun pdfPrintedNewestFirst() {
        val p = PdfStatement.parse("03-12-2025 UPI/CHAI/x 20.00 94,530.00\n02-12-2025 NEFT/ACME 85,000.00 94,550.00\n01-12-2025 UPI/SWIGGY/x 450.00 9,550.00")
        assertEquals(listOf(TxType.EXPENSE, TxType.INCOME, TxType.EXPENSE), p.rows.map { it.candidate.type })
    }

    @Test fun pdfCreditCardStatement() {
        val p = PdfStatement.parse("Card Number: 4111 XXXX XXXX 1234\n05 Dec 2025 AMAZON PAY INDIA 1,299.00\n06 Dec 2025 PAYMENT RECEIVED, THANK YOU 5,000.00 Cr\n07 Dec 2025 REFUND MYNTRA 700.00 CR")
        assertEquals(listOf(TxType.EXPENSE, TxType.TRANSFER, TxType.INCOME), p.rows.map { it.candidate.type })
    }

    @Test fun narrations() {
        mapOf(
            "UPI/922222222222/Dinner/zomato@paytm/Paytm" to "Zomato",
            "UPI/922222222222/Tea and samosa/paytmqr28100@paytm/Paytm" to "Tea and samosa",
            "UPI-SWIGGY-SWIGGY@YBL-YESB0000001-533512345678-ORDER" to "Swiggy",
            "TO TRANSFER-UPI/DR/533512345678/ANITA RO/YESB/anita@ybl/Payment--" to "Anita Ro",
            "BIL/ONL/933333333333/CESC LIMITED" to "CESC",
            "POS 512967XXXXXX1234 CROMA KOLKATA" to "Croma Kolkata",
            "NWD-512967XXXXXX1234-S1ANKL01-KOLKATA" to "ATM withdrawal",
            "Milk" to "Milk",
        ).forEach { (note, name) -> assertEquals(note, name, StatementParser.merchantFrom(note)) }
    }

    @Test fun amounts() {
        assertEquals(12345670L, Amounts.parse("1,23,456.70"))
        assertEquals(-25000L, Amounts.parse("(250.00)"))
        assertEquals(50000L, Amounts.parse("500.00 Cr"))
        assertEquals(50000L, Amounts.parse("₹ 500"))
        assertNull(Amounts.parse("abc"))
        assertNull(Amounts.parse("-"))
        assertNull(Amounts.parse(""))
    }

    @Test fun damagedFilesFailCleanly() {
        val broken = file("hdfc.xls").copyOf(3000)
        val e = runCatching { SheetReaders.read(broken) }.exceptionOrNull()
        assertTrue("$e", e is ImportException)
    }
}
