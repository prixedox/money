package com.martin.money

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

/** "1 234,50", "1234.5", "1 234" → hellers. Null for empty, negative or non-numeric input. */
fun parseAmount(text: String): Long? {
    val cleaned = text.trim().replace(" ", "").replace(" ", "").replace(',', '.')
    val value = cleaned.toBigDecimalOrNull() ?: return null
    if (value.signum() < 0) return null
    return value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
}

/** Czech-formatted sheet numbers: "1 016 250", "24,71", "-29 022", "42,76%". */
fun parseCzechNumber(text: String): Double? =
    text.trim().removeSuffix("%").replace(" ", "").replace(" ", "").replace(',', '.').toDoubleOrNull()

fun groupThousands(n: Long): String = n.toString().reversed().chunked(3).joinToString(" ").reversed()

fun formatAmount(hellers: Long): String {
    val a = abs(hellers)
    val whole = groupThousands(a / 100)
    val text = if (a % 100 == 0L) whole else "$whole,${(a % 100).toString().padStart(2, '0')}"
    return (if (hellers < 0) "-" else "") + text + " Kč"
}

fun formatAmountInput(hellers: Long): String =
    if (hellers % 100 == 0L) (hellers / 100).toString() else BigDecimal(hellers).movePointLeft(2).toPlainString().replace('.', ',')

/** Whole crowns, for investment values that are tracked without hellers. */
fun formatCzk(value: Double): String = formatAmount(value.roundToLong() * 100)

fun formatNumber(value: Double, decimals: Int = 2): String =
    String.format(java.util.Locale.ROOT, "%.${decimals}f", value).replace('.', ',')

fun formatPercent(fraction: Double): String = formatNumber(fraction * 100) + " %"

val zone: ZoneId get() = ZoneId.systemDefault()

fun monthRange(month: YearMonth): LongRange {
    val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    return start until end
}

fun localDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

private val dayFormat = DateTimeFormatter.ofPattern("d.M.yyyy")
private val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy")

fun formatDay(date: LocalDate): String = date.format(dayFormat)
fun formatMonth(month: YearMonth): String = month.format(monthFormat).replaceFirstChar { it.uppercase() }
