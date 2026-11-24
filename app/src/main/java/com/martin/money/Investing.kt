package com.martin.money

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.pow

/** The derived columns of the investing sheet, computed the same way as its formulas. */
data class SnapshotStats(
    val stocksCzk: Double,
    val cryptoCzk: Double,
    val totalCzk: Double,
    val totalEur: Double,
    val stocksPrincipal: Double,
    val totalPrincipal: Double,
    val profit: Double,
    val profitPct: Double,
    val stocksWeight: Double,
    val cryptoWeight: Double,
    val stocksProfit: Double,
    val cryptoProfit: Double,
)

fun Snapshot.stats(): SnapshotStats {
    val stocksCzk = degiroEur * eurCzk + t212Czk
    val cryptoCzk = coinbaseEur * eurCzk
    val totalCzk = stocksCzk + cryptoCzk
    val stocksPrincipal = t212Principal + degiroPrincipal
    val totalPrincipal = stocksPrincipal + cryptoPrincipal
    val profit = totalCzk - totalPrincipal
    return SnapshotStats(
        stocksCzk = stocksCzk,
        cryptoCzk = cryptoCzk,
        totalCzk = totalCzk,
        totalEur = if (eurCzk > 0) totalCzk / eurCzk else 0.0,
        stocksPrincipal = stocksPrincipal,
        totalPrincipal = totalPrincipal,
        profit = profit,
        profitPct = if (totalPrincipal > 0) profit / totalPrincipal else 0.0,
        stocksWeight = if (totalCzk > 0) stocksCzk / totalCzk else 0.0,
        cryptoWeight = if (totalCzk > 0) cryptoCzk / totalCzk else 0.0,
        stocksProfit = stocksCzk - stocksPrincipal,
        cryptoProfit = cryptoCzk - cryptoPrincipal,
    )
}

private val sheetDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Parses the investingData sheet exported as CSV. Derived columns are ignored and recomputed. */
fun parseInvestingCsv(text: String): List<Snapshot> {
    val rows = parseCsv(text)
    require(rows.isNotEmpty()) { "The investing CSV is empty." }
    val header = rows.first().map { it.trim().lowercase() }
    fun col(name: String): Int = header.indexOf(name).also {
        require(it >= 0) { "Investing CSV has no '$name' column. Found: ${header.joinToString()}" }
    }
    val date = col("date")
    val degiro = col("degiro")
    val coinbase = col("coinbase")
    val t212 = col("t212 czk")
    val rate = col("exchange rate")
    val t212P = col("t212 principal")
    val degiroP = col("degiro principal")
    val cryptoP = col("crypto principal")

    return rows.drop(1).filter { it.getOrNull(date).orEmpty().isNotBlank() }.mapIndexed { i, row ->
        val line = i + 2
        fun num(c: Int): Double = parseCzechNumber(row.getOrElse(c) { "" })
            ?: throw IllegalArgumentException("Row $line, column '${header[c]}': '${row.getOrNull(c)}' is not a number.")
        val day = runCatching { LocalDate.parse(row[date].trim(), sheetDate) }
            .getOrElse { throw IllegalArgumentException("Row $line: date '${row[date]}' is not dd.MM.yyyy.") }
        Snapshot(
            epochDay = day.toEpochDay(),
            degiroEur = num(degiro),
            coinbaseEur = num(coinbase),
            t212Czk = num(t212),
            eurCzk = num(rate),
            t212Principal = num(t212P),
            degiroPrincipal = num(degiroP),
            cryptoPrincipal = num(cryptoP),
            synced = true,
        )
    }.associateBy { it.epochDay }.values.sortedBy { it.epochDay }
}

/** Capital whose [withdrawalRate] per year pays [monthlyGoal] every month (the 4 % rule). */
fun requiredCapital(monthlyGoal: Double, withdrawalRate: Double): Double = monthlyGoal * 12 / withdrawalRate

/** Monthly investment needed to grow [current] into [target] within [years] at [annualReturn], compounded monthly. */
fun requiredMonthlyContribution(target: Double, current: Double, years: Int, annualReturn: Double): Double {
    val n = years * 12
    val r = annualReturn / 12
    val currentGrown = current * (1 + r).pow(n)
    if (currentGrown >= target) return 0.0
    return if (r == 0.0) (target - currentGrown) / n else (target - currentGrown) * r / ((1 + r).pow(n) - 1)
}

/** What the investing chart shows: the whole portfolio, one asset class, or one broker. */
enum class Holding(val label: String) { ALL("All"), STOCKS("Stocks"), CRYPTO("Crypto"), DEGIRO("Degiro"), T212("T212") }

/** Value and invested principal in CZK of [holding]. Coinbase is the only crypto broker, so Crypto covers it. */
fun Snapshot.valueAndPrincipal(holding: Holding): Pair<Double, Double> = when (holding) {
    Holding.ALL -> stats().let { it.totalCzk to it.totalPrincipal }
    Holding.STOCKS -> stats().let { it.stocksCzk to it.stocksPrincipal }
    Holding.CRYPTO -> coinbaseEur * eurCzk to cryptoPrincipal
    Holding.DEGIRO -> degiroEur * eurCzk to degiroPrincipal
    Holding.T212 -> t212Czk to t212Principal
}

/** Time ranges of the portfolio card. [LAST] compares with the previous snapshot. */
enum class Range(val label: String, val days: Long?) { LAST("Last", 0), W1("1W", 7), M1("1M", 30), M3("3M", 91), Y1("1Y", 365), ALL("All", null) }

/**
 * Snapshots shown for [range]: the baseline (latest snapshot on or before the range start) through the newest,
 * so the first point is what the change is measured against. Always at least two points when there are two.
 */
fun rangeWindow(sorted: List<Snapshot>, range: Range): List<Snapshot> {
    if (sorted.size < 2) return sorted
    val days = range.days ?: return sorted
    val start = sorted.last().epochDay - days
    val baseline = sorted.indexOfLast { it.epochDay <= start }.coerceAtLeast(0).coerceAtMost(sorted.size - 2)
    return sorted.subList(baseline, sorted.size)
}

/** Value change between two (value, principal) points, split into new money put in and market movement. */
data class Change(val value: Double, val deposits: Double, val market: Double, val marketPct: Double)

fun change(from: Pair<Double, Double>, to: Pair<Double, Double>): Change {
    val value = to.first - from.first
    val deposits = to.second - from.second
    val market = value - deposits
    // Measured on what was invested at the start plus what was added, so a big deposit doesn't look like a gain.
    val base = from.first + deposits.coerceAtLeast(0.0)
    return Change(value, deposits, market, if (base > 0) market / base else 0.0)
}
