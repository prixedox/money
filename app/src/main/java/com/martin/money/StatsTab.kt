@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth

@Composable
fun StatsTab(dao: MoneyDao, month: YearMonth, onMonth: (YearMonth) -> Unit, openCategory: (Long) -> Unit) {
    var type by remember { mutableStateOf(TxnType.EXPENSE) }
    val range = monthRange(month)
    val txns by remember(month) { dao.txnsBetween(range.first, range.last + 1) }.collectAsState(initial = emptyList())
    val categories by remember { dao.categories() }.collectAsState(initial = emptyList())
    val byId = categories.associateBy { it.id }
    val rows = categoryTotals(txns, categories, type)
    val total = rows.sumOf { it.total }
    val styles = rows.map { categoryStyle(it.categoryId?.let { id -> byId[id] }) }
    val t = totals(txns)

    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(bottom = 16.dp)) {
                    MonthBar(month, onMonth)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        SegmentedButton(type == TxnType.INCOME, { type = TxnType.INCOME }, SegmentedButtonDefaults.itemShape(0, 2),
                            colors = SegmentedButtonDefaults.colors(activeContainerColor = IncomeBlue.copy(alpha = 0.15f), activeContentColor = IncomeBlue)) {
                            Text("Income")
                        }
                        SegmentedButton(type == TxnType.EXPENSE, { type = TxnType.EXPENSE }, SegmentedButtonDefaults.itemShape(1, 2),
                            colors = SegmentedButtonDefaults.colors(activeContainerColor = ExpenseRed.copy(alpha = 0.15f), activeContentColor = ExpenseRed)) {
                            Text("Expenses")
                        }
                    }
                    if (rows.isEmpty()) {
                        Text("Nothing this month.", Modifier.padding(32.dp).align(Alignment.CenterHorizontally), color = Muted)
                    } else {
                        Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.Center) {
                            Donut(rows.map { it.total }, styles.map { it.second }, size = 220.dp)
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(if (type == TxnType.EXPENSE) "Spent" else "Earned", color = Muted, style = MaterialTheme.typography.labelMedium)
                                Text(formatAmount(if (type == TxnType.EXPENSE) t.expense else t.income), fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
            }
        }
        if (rows.isNotEmpty()) item {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    rows.forEachIndexed { i, r ->
                        val (icon, color) = styles[i]
                        val id = r.categoryId
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = id != null) { id?.let(openCategory) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconBubble(icon, color, 36.dp)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Row {
                                    Text(r.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                    Text(formatAmount(r.total), fontWeight = FontWeight.SemiBold)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LinearProgressIndicator(
                                        progress = { r.total.toFloat() / total }, color = color,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.weight(1f).height(6.dp),
                                    )
                                    Text("  ${r.total * 100 / total} %", style = MaterialTheme.typography.labelSmall, color = Muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
