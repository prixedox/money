package com.martin.money

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.YearMonth

@Composable
fun StatsTab(dao: MoneyDao, month: YearMonth, onMonth: (YearMonth) -> Unit) {
    var type by remember { mutableStateOf(TxnType.EXPENSE) }
    val range = monthRange(month)
    val txns by remember(month) { dao.txnsBetween(range.first, range.last + 1) }.collectAsState(initial = emptyList())
    val categories by remember { dao.categories() }.collectAsState(initial = emptyList())
    val rows = categoryTotals(txns, categories, type)
    val total = rows.sumOf { it.total }

    Column {
        MonthBar(month, onMonth)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = type == TxnType.INCOME, onClick = { type = TxnType.INCOME },
                label = { Text("Income ${formatAmount(totals(txns).income)}") })
            FilterChip(selected = type == TxnType.EXPENSE, onClick = { type = TxnType.EXPENSE },
                label = { Text("Exp. ${formatAmount(totals(txns).expense)}") })
        }
        if (rows.isEmpty()) {
            Text("Nothing this month.", Modifier.padding(16.dp), color = Muted)
            return
        }
        Donut(rows.map { it.total }, Modifier.padding(vertical = 12.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
            itemsIndexed(rows) { i, r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.width(48.dp).background(Palette[i % Palette.size], RoundedCornerShape(4.dp)).padding(vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("${(r.total * 100 / total)}%", style = MaterialTheme.typography.labelMedium, color = androidx.compose.ui.graphics.Color.White) }
                    Text(r.name, Modifier.weight(1f).padding(start = 12.dp))
                    Text(formatAmount(r.total))
                }
                HorizontalDivider(thickness = 0.5.dp)
            }
        }
    }
}
