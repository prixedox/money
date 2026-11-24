package com.martin.money

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs

private val Up = Color(0xFF4ADE80)
private val Down = Color(0xFFF87171)
private val InvestedLine = Color(0xFF93C5FD)
private val Dim = Color.White.copy(alpha = 0.65f)

/**
 * The dark portfolio card: holding and range chips drive both the numbers and the chart.
 * Dragging across the chart shows that day's numbers; letting go returns to the latest snapshot.
 */
@Composable
fun PortfolioCard(all: List<Snapshot>) {
    var holding by remember { mutableStateOf(Holding.ALL) }
    var range by remember { mutableStateOf(Range.M1) }
    var scrub by remember { mutableStateOf<Int?>(null) }
    val window = rangeWindow(all, range)
    val points = window.map { it.valueAndPrincipal(holding) }
    val index = scrub?.coerceIn(window.indices) ?: window.lastIndex
    val shown = window[index]
    val (value, principal) = points[index]
    val delta = if (index > 0) change(points.first(), points[index]) else null
    val lineColor = if ((delta?.market ?: 0.0) >= 0) Up else Down

    GradientCard(Modifier.fillMaxWidth(), colors = listOf(Color(0xFF0F172A), Color(0xFF1E293B))) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                Holding.entries.forEach { h -> DarkChip(h.label, holding == h) { holding = h } }
            }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(
                    (if (holding == Holding.ALL) "PORTFOLIO" else holding.label.uppercase()) + " · " + formatDay(LocalDate.ofEpochDay(shown.epochDay)),
                    color = Dim, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                )
                Text(formatCzk(value), color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                if (delta != null) {
                    val since = if (range == Range.ALL) "since start" else "since ${formatDay(LocalDate.ofEpochDay(window.first().epochDay))}"
                    Text(
                        (if (delta.value >= 0) "▲ " else "▼ ") + formatCzk(abs(delta.value)) + "  $since",
                        color = if (delta.value >= 0) Up else Down, fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Market " + signed(delta.market) + " (" + signedPct(delta.marketPct) + ")  ·  Deposits " + signed(delta.deposits),
                        color = Dim, style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            PortfolioChart(points, lineColor, index.takeIf { scrub != null }) { scrub = it }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Range.entries.forEach { r -> DarkChip(r.label, range == r) { range = r; scrub = null } }
            }
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val profit = value - principal
                Pill("Profit ${signed(profit)}" + if (principal > 0) " · ${signedPct(profit / principal)}" else "", if (profit >= 0) Up else Down)
                Pill("Invested ${formatCzk(principal)}", InvestedLine)
            }
            if (holding == Holding.ALL) {
                val st = shown.stats()
                Column(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp)) {
                    Row(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)) {
                        Box(Modifier.weight(st.stocksWeight.toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(Color(0xFF60A5FA)))
                        Box(Modifier.weight(st.cryptoWeight.toFloat().coerceAtLeast(0.001f)).fillMaxHeight().background(Color(0xFFFBBF24)))
                    }
                    Row(Modifier.padding(top = 6.dp)) {
                        Allocation("Stocks", st.stocksWeight, st.stocksCzk, st.stocksProfit, Color(0xFF60A5FA), Modifier.weight(1f))
                        Allocation("Crypto", st.cryptoWeight, st.cryptoCzk, st.cryptoProfit, Color(0xFFFBBF24), Modifier.weight(1f))
                    }
                    Text("€ ${groupThousands(kotlin.math.round(st.totalEur).toLong())}  ·  EUR/CZK ${formatNumber(shown.eurCzk, 3)}",
                        color = Dim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

private fun signed(v: Double) = (if (v >= 0) "+" else "−") + formatCzk(abs(v))
private fun signedPct(v: Double) = (if (v >= 0) "+" else "−") + formatPercent(abs(v))

@Composable
private fun DarkChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier.padding(horizontal = 3.dp).clip(CircleShape)
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        color = if (selected) Color(0xFF0F172A) else Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun Pill(text: String, color: Color) {
    Text(text, Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 4.dp),
        color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun Allocation(name: String, weight: Double, value: Double, profit: Double, dot: Color, modifier: Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Text("  $name ${formatPercent(weight)}", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
        Text(formatCzk(value), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
        Text(signed(profit), color = if (profit >= 0) Up else Down, style = MaterialTheme.typography.bodySmall)
    }
}

/** Value line with a fill and the invested amount dashed; touching selects the nearest snapshot. */
@Composable
private fun PortfolioChart(points: List<Pair<Double, Double>>, color: Color, selected: Int?, onSelect: (Int?) -> Unit) {
    val n = points.size
    Canvas(
        Modifier.fillMaxWidth().height(190.dp).padding(horizontal = 12.dp).pointerInput(n) {
            fun indexAt(x: Float) = if (n < 2) 0 else (x / size.width * (n - 1)).let { Math.round(it) }.coerceIn(0, n - 1)
            awaitEachGesture {
                val down = awaitFirstDown()
                // Consumed so the list doesn't scroll while reading the chart.
                down.consume()
                onSelect(indexAt(down.position.x))
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) break
                    change.consume()
                    onSelect(indexAt(change.position.x))
                }
                onSelect(null)
            }
        },
    ) {
        if (n < 2) return@Canvas
        val all = points.flatMap { listOf(it.first, it.second) }
        val minY = all.min()
        val spanY = (all.max() - minY).takeIf { it > 0 } ?: 1.0
        fun x(i: Int) = i.toFloat() / (n - 1) * size.width
        fun y(v: Double) = (size.height * 0.95f * (1 - (v - minY) / spanY)).toFloat() + size.height * 0.025f

        val invested = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(x(i), y(p.second)) else lineTo(x(i), y(p.second)) } }
        drawPath(invested, InvestedLine.copy(alpha = 0.7f), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))

        val line = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(x(i), y(p.first)) else lineTo(x(i), y(p.first)) } }
        val fill = Path().apply { addPath(line); lineTo(x(n - 1), size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.35f), Color.Transparent)))
        drawPath(line, color, style = Stroke(2.5.dp.toPx()))

        val i = selected ?: (n - 1)
        if (selected != null) drawLine(Color.White.copy(alpha = 0.5f), Offset(x(i), 0f), Offset(x(i), size.height), 1.dp.toPx())
        drawCircle(Color.White, 5.dp.toPx(), Offset(x(i), y(points[i].first)))
        drawCircle(color, 3.dp.toPx(), Offset(x(i), y(points[i].first)))
    }
}
