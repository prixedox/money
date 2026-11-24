package com.martin.money

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val Palette = listOf(
    Color(0xFFF2545B), Color(0xFFF7944D), Color(0xFFF5C542), Color(0xFF7BC67B), Color(0xFF3FB8AF),
    Color(0xFF3A7BD5), Color(0xFF8E6CD8), Color(0xFFD86CB5), Color(0xFF9E9E9E), Color(0xFF6D4C41),
)

@Composable
fun Donut(values: List<Long>, colors: List<Color>, modifier: Modifier = Modifier, size: Dp = 200.dp) {
    val total = values.sum().toFloat()
    Canvas(modifier.height(size).fillMaxWidth()) {
        if (total <= 0f) return@Canvas
        val d = this.size.height * 0.9f
        val topLeft = Offset((this.size.width - d) / 2, (this.size.height - d) / 2)
        val stroke = d * 0.22f
        var start = -90f
        values.forEachIndexed { i, v ->
            val sweep = v / total * 360f
            drawArc(colors[i], start, sweep, false, topLeft + Offset(stroke / 2, stroke / 2),
                Size(d - stroke, d - stroke), style = Stroke(stroke))
            start += sweep
        }
    }
}

/** Lines over a shared x axis (e.g. epoch days); each series is drawn in its color, scaled to the common min/max. */
@Composable
fun LineChart(xs: List<Long>, series: List<Pair<Color, List<Double>>>, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(180.dp)) {
        if (xs.size < 2) return@Canvas
        val all = series.flatMap { it.second }
        val minY = all.min()
        val spanY = (all.max() - minY).takeIf { it > 0 } ?: 1.0
        val minX = xs.first()
        val spanX = (xs.last() - minX).coerceAtLeast(1).toFloat()
        for ((color, ys) in series) {
            val path = Path()
            ys.forEachIndexed { i, y ->
                val px = (xs[i] - minX) / spanX * size.width
                val py = (size.height * (1 - (y - minY) / spanY)).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, color, style = Stroke(2.dp.toPx()))
        }
    }
}
