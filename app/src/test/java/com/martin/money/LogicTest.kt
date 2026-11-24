package com.martin.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LogicTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun amountsParseCzechFormatAndFormatBack() {
        assertEquals(123450L, parseAmount("1 234,50"))
        assertEquals(123450L, parseAmount("1234.5"))
        assertEquals(10000L, parseAmount("100"))
        assertNull(parseAmount("-5"))
        assertNull(parseAmount(""))
        assertEquals("1 234,50 Kč", formatAmount(123450))
        assertEquals("-1 000 000 Kč", formatAmount(-100000000))
        assertEquals("1234,50", formatAmountInput(123450))
        assertEquals("100", formatAmountInput(10000))
        assertEquals(1016250.0, parseCzechNumber("1 016 250")!!, 0.0)
        assertEquals(-29022.0, parseCzechNumber("-29 022")!!, 0.0)
        assertEquals(42.76, parseCzechNumber("42,76%")!!, 1e-9)
    }

    @Test
    fun balancesCountTransfersOnBothSidesAndTotalsIgnoreThem() {
        val accounts = listOf(Account(1, "Bank", "Accounts", 1000_00), Account(2, "Cash", "Cash"))
        val txns = listOf(
            Txn(1, TxnType.INCOME, 0, 1, amount = 500_00),
            Txn(2, TxnType.EXPENSE, 0, 1, amount = 200_00),
            Txn(3, TxnType.TRANSFER, 0, 1, toAccountId = 2, amount = 300_00),
            Txn(4, TxnType.EXPENSE, 0, 2, amount = 50_00),
        )
        assertEquals(mapOf(1L to 1000_00L, 2L to 250_00L), balances(accounts, txns))
        assertEquals(Totals(500_00, 250_00), totals(txns))
    }

    @Test
    fun categoryTotalsRollSubcategoriesIntoParent() {
        val cats = listOf(Category(1, TxnType.EXPENSE, "Food"), Category(2, TxnType.EXPENSE, "Lunch", 1), Category(3, TxnType.EXPENSE, "Car"))
        val txns = listOf(
            Txn(1, TxnType.EXPENSE, 0, 1, categoryId = 1, amount = 100),
            Txn(2, TxnType.EXPENSE, 0, 1, categoryId = 2, amount = 300),
            Txn(3, TxnType.EXPENSE, 0, 1, categoryId = 3, amount = 50),
            Txn(4, TxnType.EXPENSE, 0, 1, categoryId = null, amount = 7),
            Txn(5, TxnType.INCOME, 0, 1, categoryId = 1, amount = 999),
        )
        assertEquals(
            listOf(CategoryTotal(1, "Food", 400), CategoryTotal(3, "Car", 50), CategoryTotal(null, "Uncategorized", 7)),
            categoryTotals(txns, cats, TxnType.EXPENSE),
        )
    }

    @Test
    fun csvHandlesQuotedCommas() {
        assertEquals(listOf(listOf("a", "24,71", "x\"y"), listOf("b", "", "")), parseCsv("a,\"24,71\",\"x\"\"y\"\r\nb,,\n"))
    }

    @Test
    fun investingSheetImportMatchesSheetFormulas() {
        val snapshots = parseInvestingCsv(resource("investing-sample.csv"))
        assertEquals(LocalDate.of(2024, 5, 24).toEpochDay(), snapshots.first().epochDay)
        val last = snapshots.last()
        assertEquals(LocalDate.of(2026, 11, 23).toEpochDay(), last.epochDay)
        val s = last.stats()
        // Values from the sheet's own derived columns for 23.11.2026.
        assertEquals(2_790_344.0, s.stocksCzk, 1.0)
        assertEquals(380_009.0, s.cryptoCzk, 1.0)
        assertEquals(2_305_568.0, s.totalPrincipal, 0.0)
        assertEquals(3_170_353.0, s.totalCzk, 1.0)
        assertEquals(129_773.0, s.totalEur, 1.0)
        assertEquals(864_785.0, s.profit, 1.0)
        assertEquals(0.3751, s.profitPct, 0.0001)
        assertEquals(0.8801, s.stocksWeight, 0.0001)
        assertEquals(-31_259.0, s.cryptoProfit, 1.0)
    }

    @Test
    fun investingImportNamesTheBadCell() {
        val csv = "date,degiro,coinbase,t212 czk,exchange rate,t212 principal,degiro principal,crypto principal\n01.01.2025,abc,1,1,1,1,1,1\n"
        val error = runCatching { parseInvestingCsv(csv) }.exceptionOrNull()!!
        assertTrue(error.message!!, error.message!!.contains("Row 2, column 'degiro'"))
    }

    @Test
    fun planMatchesSheet() {
        assertEquals(12_000_000.0, requiredCapital(40_000.0, 0.04), 0.0)
        assertEquals(8052.0, requiredMonthlyContribution(12_000_000.0, 0.0, 30, 0.08), 1.0)
        assertEquals(0.0, requiredMonthlyContribution(1_000.0, 2_000.0, 1, 0.05), 0.0)
    }

    private fun xlsx(sharedStrings: List<String>, rowsXml: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
            zip.write(("<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                sharedStrings.joinToString("") { "<si><t>$it</t></si>" } + "</sst>").toByteArray())
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write(("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>$rowsXml</sheetData></worksheet>").toByteArray())
        }
        return out.toByteArray()
    }

    @Test
    fun moneyManagerExcelExportImports() {
        val s = listOf("Period", "Accounts", "Category", "Subcategory", "Note", "CZK", "Income/Expense", "Description", "Amount", "Currency",
            "Bank", "Food", "Lunch", "Exp.", "Income", "Salary", "Transfer-Out", "Cash", "Transfer-In", "Weird")
        fun str(ref: String, i: Int) = "<c r=\"$ref\" t=\"s\"><v>$i</v></c>"
        fun num(ref: String, v: String) = "<c r=\"$ref\"><v>$v</v></c>"
        val rows = buildString {
            append("<row r=\"1\">"); s.take(10).forEachIndexed { i, _ -> append(str("${'A' + i}1", i)) }; append("</row>")
            // 2024-05-24 12:00 as Excel serial; expense with subcategory, amount in CZK column F
            append("<row r=\"2\">${num("A2", "45436.5")}${str("B2", 10)}${str("C2", 11)}${str("D2", 12)}<c r=\"E2\" t=\"inlineStr\"><is><t>pizza</t></is></c>${num("F2", "189.5")}${str("G2", 13)}</row>")
            append("<row r=\"3\">${num("A3", "45437")}${str("B3", 10)}${str("C3", 15)}${num("F3", "50000")}${str("G3", 14)}</row>")
            append("<row r=\"4\">${num("A4", "45438")}${str("B4", 10)}${str("C4", 17)}${num("F4", "1000")}${str("G4", 16)}</row>")
            append("<row r=\"5\">${num("A5", "45438")}${str("B5", 17)}${str("C5", 10)}${num("F5", "1000")}${str("G5", 18)}</row>")
            append("<row r=\"6\">${num("A6", "45438")}${str("B6", 10)}${num("F6", "1")}${str("G6", 19)}</row>")
        }
        val parsed = parseMoneyManagerRows(readXlsx(xlsx(s, rows)))
        assertEquals(mapOf("transfer-in (paired with its transfer-out)" to 1, "unknown type 'Weird'" to 1), parsed.skipped)
        assertEquals(3, parsed.txns.size)
        val lunch = parsed.txns[0]
        assertEquals(LocalDateTime.of(2024, 5, 24, 12, 0), lunch.dateTime)
        assertEquals(TxnType.EXPENSE, lunch.type)
        assertEquals("Lunch", lunch.subcategory)
        assertEquals("pizza", lunch.note)
        assertEquals(18950L, lunch.amount)
        assertEquals("Cash", parsed.txns[2].toAccount)

        val plan = buildImportPlan(parsed.txns) { it.toInstant(ZoneOffset.UTC).toEpochMilli() }
        assertEquals(listOf("Bank", "Cash"), plan.accounts.map { it.name })
        assertEquals(listOf("Food", "Lunch", "Salary"), plan.categories.map { it.name })
        assertEquals(1L, plan.categories[1].parentId)
        assertEquals(mapOf(1L to (50000_00L - 189_50L - 1000_00L), 2L to 1000_00L), balances(plan.accounts, plan.txns))
    }

    @Test
    fun moneyManagerImportExplainsWrongFile() {
        val error = runCatching { parseMoneyManagerRows(listOf(listOf("foo", "bar"))) }.exceptionOrNull()!!
        assertTrue(error.message!!.contains("Income/Expense"))
        val xls = runCatching { readXlsx(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0)) }.exceptionOrNull()!!
        assertTrue(xls.message!!.contains(".xlsx"))
    }

    @Test
    fun mmDatesInTextForms() {
        assertEquals(LocalDateTime.of(2024, 5, 24, 10, 30), parseMmDate("2024-05-24 10:30:00"))
        assertEquals(LocalDateTime.of(2024, 5, 24, 0, 0), parseMmDate("24.05.2024"))
        assertNull(parseMmDate("yesterday"))
    }

    @Test
    fun backupRoundTripsAndRejectsDanglingReferences() {
        val b = Backup(
            accounts = listOf(Account(1, "Bank", "Accounts", 5)),
            categories = listOf(Category(1, TxnType.EXPENSE, "Food"), Category(2, TxnType.EXPENSE, "Lunch", 1)),
            txns = listOf(Txn(1, TxnType.EXPENSE, 123, 1, null, 2, 100, "n", "d")),
            snapshots = listOf(Snapshot(1, 20000, 1.5, 2.5, 3.0, 24.4, 1.0, 2.0, 3.0)),
        )
        assertEquals(b, parseBackup(b.toJson()))
        val broken = b.copy(txns = listOf(Txn(1, TxnType.EXPENSE, 123, 9, amount = 1)))
        assertTrue(runCatching { parseBackup(broken.toJson()) }.exceptionOrNull()!!.message!!.contains("missing account"))
    }

    @Test
    fun xlsxWithStreamedEntriesLikeMoneyManagerReads() {
        // Entries written to a non-seekable stream carry size 0 in the local header plus a data descriptor,
        // which is how Money Manager's real export is built.
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zip.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData><row r=\"1\"><c r=\"A1\" t=\"inlineStr\"><is><t>Date</t></is></c></row></sheetData></worksheet>".toByteArray())
        }
        val bytes = out.toByteArray()
        // Java writes sizes into the local header only for STORED entries; DEFLATED ones get the data descriptor.
        assertEquals(0x08, bytes[6].toInt() and 0x08)
        assertEquals(listOf(listOf("Date")), readXlsx(bytes))
    }

    @Test fun initialBalanceMakesAccountEndAtCurrentBalance() {
        val bank = Account(id = 1, name = "Bank", groupName = "Accounts", initialBalance = 500_00)
        val cash = Account(id = 2, name = "Cash", groupName = "Cash")
        val txns = listOf(
            Txn(type = TxnType.INCOME, date = 0, accountId = 1, amount = 20_000_00),
            Txn(type = TxnType.TRANSFER, date = 0, accountId = 1, toAccountId = 2, amount = 1_000_00),
            Txn(type = TxnType.EXPENSE, date = 0, accountId = 2, amount = 2_200_00),
        )
        val now = balances(listOf(bank, cash), txns)
        val fixedBank = bank.copy(initialBalance = initialBalanceFor(bank, now.getValue(1), 47_826_00))
        val fixedCash = cash.copy(initialBalance = initialBalanceFor(cash, now.getValue(2), 0))
        assertEquals(1_200_00L, fixedCash.initialBalance)
        assertEquals(mapOf(1L to 47_826_00L, 2L to 0L), balances(listOf(fixedBank, fixedCash), txns))
    }

    @Test fun holdingsSplitThePortfolio() {
        val s = Snapshot(epochDay = 0, degiroEur = 100.0, coinbaseEur = 10.0, t212Czk = 500.0, eurCzk = 25.0,
            t212Principal = 400.0, degiroPrincipal = 2000.0, cryptoPrincipal = 300.0)
        assertEquals(2500.0 to 2000.0, s.valueAndPrincipal(Holding.DEGIRO))
        assertEquals(500.0 to 400.0, s.valueAndPrincipal(Holding.T212))
        assertEquals(250.0 to 300.0, s.valueAndPrincipal(Holding.CRYPTO))
        assertEquals(3000.0 to 2400.0, s.valueAndPrincipal(Holding.STOCKS))
        assertEquals(3250.0 to 2700.0, s.valueAndPrincipal(Holding.ALL))
    }

    @Test fun numbersGetThousandsSpaces() {
        assertEquals("78 800", formatNumber(78800.0, 0))
        assertEquals("-1 234 567,50", formatNumber(-1234567.5))
        assertEquals("25,123", formatNumber(25.123, 3))
        assertEquals("78800,00", formatNumberInput(78800.0))
        assertEquals("78 800 Kč", formatAmount(78_800_00))
    }

    @Test fun typingShowsThousandsSpacesWithCursorMapping() {
        val t = ThousandsTransformation.filter(androidx.compose.ui.text.AnnotatedString("1234567,5"))
        assertEquals("1 234 567,5", t.text.text)
        assertEquals(0, t.offsetMapping.originalToTransformed(0))
        assertEquals(2, t.offsetMapping.originalToTransformed(1))
        assertEquals(11, t.offsetMapping.originalToTransformed(9))
        assertEquals(1, t.offsetMapping.transformedToOriginal(2))
        assertEquals(9, t.offsetMapping.transformedToOriginal(11))
        assertEquals("999", ThousandsTransformation.filter(androidx.compose.ui.text.AnnotatedString("999")).text.text)
        assertEquals("-12 000", ThousandsTransformation.filter(androidx.compose.ui.text.AnnotatedString("-12000")).text.text)
        assertEquals("12a000", ThousandsTransformation.filter(androidx.compose.ui.text.AnnotatedString("12a000")).text.text)
    }

    private fun snapOn(day: Long, t212: Double, principal: Double) = Snapshot(epochDay = day, degiroEur = 0.0, coinbaseEur = 0.0,
        t212Czk = t212, eurCzk = 25.0, t212Principal = principal, degiroPrincipal = 0.0, cryptoPrincipal = 0.0)

    @Test fun rangeStartsAtTheBaselineSnapshot() {
        val s = listOf(snapOn(0, 100.0, 100.0), snapOn(20, 110.0, 100.0), snapOn(25, 120.0, 100.0), snapOn(35, 130.0, 110.0))
        assertEquals(listOf(25L, 35L), rangeWindow(s, Range.LAST).map { it.epochDay })
        assertEquals(listOf(25L, 35L), rangeWindow(s, Range.W1).map { it.epochDay })
        assertEquals(listOf(0L, 20L, 25L, 35L), rangeWindow(s, Range.M1).map { it.epochDay })
        assertEquals(4, rangeWindow(s, Range.ALL).size)
        assertEquals(listOf(25L, 35L), rangeWindow(s.subList(2, 4), Range.Y1).map { it.epochDay })
    }

    @Test fun changeSeparatesDepositsFromMarket() {
        val c = change(100.0 to 100.0, 130.0 to 110.0)
        assertEquals(30.0, c.value, 1e-9)
        assertEquals(10.0, c.deposits, 1e-9)
        assertEquals(20.0, c.market, 1e-9)
        assertEquals(20.0 / 110.0, c.marketPct, 1e-9)
    }

    @Test fun amountsCanBeTypedAsSums() {
        assertEquals(13000.0, sumExpression("11000+2000")!!.toDouble(), 0.0)
        assertEquals(12500.5, sumExpression("11 000 + 2 000,5-500")!!.toDouble(), 1e-9)
        assertEquals(-29022.0, sumExpression("-29 022")!!.toDouble(), 0.0)
        assertNull(sumExpression("11000+"))
        assertNull(sumExpression("abc"))
        assertNull(sumExpression(""))
        assertEquals(1_300_050L, parseAmount("10000+3000,5"))
        assertNull(parseAmount("100-200"))
        assertTrue(isSum("1+2")); assertTrue(!isSum("-5")); assertTrue(!isSum("12,5"))
        assertEquals("11 000+2 000,5", ThousandsTransformation.filter(androidx.compose.ui.text.AnnotatedString("11000+2000,5")).text.text)
    }
}
