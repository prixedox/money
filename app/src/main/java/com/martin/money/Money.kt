package com.martin.money

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

/** "1 234,50", "1234.5", "11000+2000" → hellers. Null for empty, negative or non-numeric input. */
fun parseAmount(text: String): Long? {
    val value = sumExpression(text) ?: return null
    if (value.signum() < 0) return null
    return value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
}

private val SUM = Regex("[+-]?\\d+(\\.\\d*)?([+-]\\d+(\\.\\d*)?)*")

/** Numbers joined by + and -, so two accounts can be typed as "11 000+2 000,50" instead of added up by hand. */
fun sumExpression(text: String): BigDecimal? {
    val t = text.replace(" ", "").replace("\u00A0", "").replace(',', '.')
    if (!SUM.matches(t)) return null
    return Regex("[+-]?[\\d.]+").findAll(t).fold(BigDecimal.ZERO) { acc, m -> acc + BigDecimal(m.value.removeSuffix(".").removePrefix("+")) }
}

/** True when [text] is a sum, not a single number, so the field can show the result. */
fun isSum(text: String): Boolean = text.trim().drop(1).any { it == '+' || it == '-' }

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

/** Czech style for display: "78 800,50". */
fun formatNumber(value: Double, decimals: Int = 2): String {
    val plain = formatNumberInput(value, decimals)
    val sign = if (plain.startsWith("-")) "-" else ""
    val whole = plain.removePrefix("-").substringBefore(',')
    val fraction = plain.substringAfter(',', "")
    return sign + groupThousands(whole.toLong()) + if (fraction.isEmpty()) "" else ",$fraction"
}

/** Without thousands spaces, for text fields; [ThousandsTransformation] adds them on screen. */
fun formatNumberInput(value: Double, decimals: Int = 2): String =
    String.format(java.util.Locale.ROOT, "%.${decimals}f", value).replace('.', ',')

/** Shows "78800,5+12000" as "78 800,5+12 000" while typing; the field value itself stays without spaces. */
object ThousandsTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        if (' ' in raw) return TransformedText(text, OffsetMapping.Identity)
        val out = StringBuilder()
        // toShown[i] = position of raw[i] on screen; monotonic, so the reverse mapping is a search.
        val toShown = IntArray(raw.length + 1)
        var i = 0
        while (i < raw.length) {
            if (!raw[i].isDigit()) { toShown[i] = out.length; out.append(raw[i]); i++; continue }
            var end = i
            while (end < raw.length && raw[end].isDigit()) end++
            val fraction = i > 0 && (raw[i - 1] == ',' || raw[i - 1] == '.')
            for (k in i until end) {
                if (!fraction && k > i && (end - k) % 3 == 0) out.append(' ')
                toShown[k] = out.length
                out.append(raw[k])
            }
            i = end
        }
        toShown[raw.length] = out.length
        if (out.length == raw.length) return TransformedText(text, OffsetMapping.Identity)
        return TransformedText(AnnotatedString(out.toString()), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = toShown[offset]
            override fun transformedToOriginal(offset: Int) = toShown.indexOfFirst { it >= offset }
        })
    }
}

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
