package com.martin.money

import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

/** One transaction read from a Money Manager (Realbyte) "Export to Excel" file. */
data class ImportedTxn(
    val dateTime: LocalDateTime,
    val type: TxnType,
    val account: String,
    val toAccount: String?,
    val category: String?,
    val subcategory: String?,
    val amount: Long,
    val note: String,
    val description: String,
)

data class MmParseResult(val txns: List<ImportedTxn>, val skipped: Map<String, Int>)

private val dateFormats = listOf(
    "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd",
    "dd.MM.yyyy HH:mm:ss", "dd.MM.yyyy HH:mm", "dd.MM.yyyy", "d.M.yyyy H:mm", "d.M.yyyy",
    "M/d/yyyy H:mm:ss", "M/d/yyyy H:mm", "M/d/yyyy",
).map { DateTimeFormatter.ofPattern(it) }

private val transferIn = Regex("transfer[-_ ]?in\\b", RegexOption.IGNORE_CASE)

fun parseMmDate(raw: String): LocalDateTime? {
    val text = raw.trim()
    text.toDoubleOrNull()?.let { serial ->
        // Excel serial date: days since 1899-12-30, fraction = time of day.
        return LocalDate.of(1899, 12, 30).atStartOfDay().plusSeconds((serial * 86_400).roundToLong())
    }
    for (f in dateFormats) {
        runCatching { return LocalDateTime.parse(text, f) }
        runCatching { return LocalDate.parse(text, f).atStartOfDay() }
    }
    return null
}

/** Columns are found by header name, so column order and extra columns don't matter. */
fun parseMoneyManagerRows(rows: List<List<String>>): MmParseResult {
    val headerIndex = rows.indexOfFirst { row -> row.any { it.trim().equals("Income/Expense", ignoreCase = true) } }
    require(headerIndex >= 0) {
        "No 'Income/Expense' header found. Expected a Money Manager 'Export to Excel' file; first row was: ${rows.firstOrNull()?.joinToString()}"
    }
    val header = rows[headerIndex].map { it.trim() }
    fun find(vararg names: String): Int? = names.firstNotNullOfOrNull { n ->
        header.indexOfFirst { it.equals(n, ignoreCase = true) }.takeIf { it >= 0 }
    }
    val missing = mutableListOf<String>()
    fun need(label: String, vararg names: String): Int = find(*names) ?: -1.also { missing += label }

    val date = need("Period/Date", "Period", "Date")
    val account = need("Accounts", "Accounts", "Account")
    val type = need("Income/Expense", "Income/Expense")
    // The main-currency column is headed by its code (e.g. "CZK"); "Amount" is in the transaction's own currency.
    val amount = header.indexOfFirst { it.matches(Regex("[A-Z]{3}")) }.takeIf { it >= 0 } ?: need("Amount", "Amount")
    require(missing.isEmpty()) { "Missing columns: ${missing.joinToString()}. Found: ${header.joinToString()}" }
    val category = find("Category")
    val subcategory = find("Subcategory")
    val note = find("Note")
    val description = find("Description")

    val txns = mutableListOf<ImportedTxn>()
    val skipped = linkedMapOf<String, Int>()
    fun skip(reason: String) = skipped.merge(reason, 1, Int::plus)

    for (row in rows.drop(headerIndex + 1)) {
        fun cell(i: Int?): String = i?.let { row.getOrNull(it) }.orEmpty().trim()
        if (row.all { it.isBlank() }) continue
        val dt = parseMmDate(cell(date)) ?: run { skip("unreadable date"); null } ?: continue
        val raw = cell(amount).replace(" ", "").replace(" ", "").replace(',', '.').removePrefix("-")
        val hellers = raw.toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
            ?: run { skip("unreadable amount"); null } ?: continue
        val typeText = cell(type)
        val lower = typeText.lowercase()
        val parsedType = when {
            lower.startsWith("inc") -> TxnType.INCOME
            lower.startsWith("exp") -> TxnType.EXPENSE
            transferIn.containsMatchIn(typeText) -> { skip("transfer-in (paired with its transfer-out)"); continue }
            lower.contains("transfer") -> TxnType.TRANSFER
            else -> { skip("unknown type '$typeText'"); continue }
        }
        val acc = cell(account)
        if (acc.isEmpty()) { skip("no account"); continue }
        val isTransfer = parsedType == TxnType.TRANSFER
        val target = if (isTransfer) cell(category) else null
        if (target != null && target.isEmpty()) { skip("transfer without target account"); continue }
        txns += ImportedTxn(
            dateTime = dt,
            type = parsedType,
            account = acc,
            toAccount = target,
            category = if (isTransfer) null else cell(category).ifEmpty { null },
            subcategory = if (isTransfer) null else cell(subcategory).ifEmpty { null },
            amount = hellers,
            note = cell(note),
            description = cell(description),
        )
    }
    return MmParseResult(txns, skipped)
}

data class ImportPlan(val accounts: List<Account>, val categories: List<Category>, val txns: List<Txn>)

/** Turns imported rows into rows with fixed ids, ready to replace the database contents. */
fun buildImportPlan(imported: List<ImportedTxn>, toEpochMillis: (LocalDateTime) -> Long): ImportPlan {
    val accountNames = imported.flatMap { listOfNotNull(it.account, it.toAccount) }.distinct()
    val accounts = accountNames.mapIndexed { i, name -> Account(id = i + 1L, name = name, groupName = "Accounts") }
    val accountId = accounts.associate { it.name to it.id }

    val categories = mutableListOf<Category>()
    val categoryId = mutableMapOf<Triple<TxnType, String, String?>, Long>()
    fun categoryFor(type: TxnType, name: String, sub: String?): Long {
        val parent = categoryId.getOrPut(Triple(type, name, null)) {
            (categories.size + 1L).also { categories += Category(it, type, name, null) }
        }
        if (sub == null) return parent
        return categoryId.getOrPut(Triple(type, name, sub)) {
            (categories.size + 1L).also { categories += Category(it, type, sub, parent) }
        }
    }

    val txns = imported.mapIndexed { i, t ->
        Txn(
            id = i + 1L,
            type = t.type,
            date = toEpochMillis(t.dateTime),
            accountId = accountId.getValue(t.account),
            toAccountId = t.toAccount?.let { accountId.getValue(it) },
            categoryId = t.category?.let { categoryFor(t.type, it, t.subcategory) },
            amount = t.amount,
            note = t.note,
            description = t.description,
        )
    }
    return ImportPlan(accounts, categories, txns)
}
