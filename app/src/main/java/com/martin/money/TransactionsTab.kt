@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun TransactionsTab(dao: MoneyDao, month: YearMonth, onMonth: (YearMonth) -> Unit, open: (Long) -> Unit) {
    var monthly by remember { mutableStateOf(false) }
    Column {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            SegmentedButton(!monthly, { monthly = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Daily") }
            SegmentedButton(monthly, { monthly = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Monthly") }
        }
        if (monthly) MonthlyView(dao, month) { onMonth(it); monthly = false }
        else DailyView(dao, month, onMonth, open)
    }
}

@Composable
private fun TotalsCard(header: @Composable () -> Unit, t: Totals) {
    AppCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(vertical = 4.dp)) {
            header()
            SummaryRow(t)
        }
    }
}

@Composable
private fun DailyView(dao: MoneyDao, month: YearMonth, onMonth: (YearMonth) -> Unit, open: (Long) -> Unit) {
    val range = monthRange(month)
    val txns by remember(month) { dao.txnsBetween(range.first, range.last + 1) }.collectAsState(initial = emptyList())
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val categories by remember { dao.categories() }.collectAsState(initial = emptyList())
    val accountName = accounts.associate { it.id to it.name }
    val categoryById = categories.associateBy { it.id }

    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        item { TotalsCard({ MonthBar(month, onMonth) }, totals(txns)) }
        if (txns.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.ReceiptLong, null, tint = Muted, modifier = Modifier.size(48.dp))
                Text("No transactions this month", color = Muted, modifier = Modifier.padding(top = 8.dp))
                Text("Tap + to add one", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        txns.groupBy { localDate(it.date) }.forEach { (day, list) ->
            item(key = "day-$day") {
                AppCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Column {
                        DayHeader(day, totals(list))
                        list.forEachIndexed { i, t ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                            TxnRow(t, accountName, categoryById) { open(t.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate, t: Totals) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${day.dayOfMonth}", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Text("${day.monthValue}.${day.year}", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        if (t.income > 0) Text("+" + formatAmount(t.income), color = IncomeBlue, style = MaterialTheme.typography.labelLarge)
        if (t.expense > 0) Text("  −" + formatAmount(t.expense), color = ExpenseRed, style = MaterialTheme.typography.labelLarge)
    }
}

fun categoryLabel(id: Long?, byId: Map<Long, Category>): String {
    val c = id?.let { byId[it] } ?: return "Uncategorized"
    return c.parentId?.let { byId[it] }?.let { "${it.name} · ${c.name}" } ?: c.name
}

/** Top-level category name, used for the icon and color. */
fun rootCategory(id: Long?, byId: Map<Long, Category>): Category? = id?.let { byId[it] }?.let { c -> c.parentId?.let { byId[it] } ?: c }

// The last two palette entries are gray and brown, which read as "disabled"; categories use the vivid ones.
fun categoryColor(root: Category?) = root?.let { Palette[(it.id % 8).toInt()] } ?: Muted

@Composable
private fun TxnRow(t: Txn, accountName: Map<Long, String>, categoryById: Map<Long, Category>, onClick: () -> Unit) {
    val isTransfer = t.type == TxnType.TRANSFER
    val root = rootCategory(t.categoryId, categoryById)
    val title = if (isTransfer) "Transfer" else categoryLabel(t.categoryId, categoryById)
    val sub = if (isTransfer) "${accountName[t.accountId]} → ${accountName[t.toAccountId]}" else listOf(t.note, accountName[t.accountId].orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBubble(categoryIcon(if (isTransfer) null else root?.name), if (isTransfer) Muted else categoryColor(root))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            (when (t.type) { TxnType.INCOME -> "+"; TxnType.EXPENSE -> "−"; TxnType.TRANSFER -> "" }) + formatAmount(t.amount),
            color = typeColor(t.type), fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun MonthlyView(dao: MoneyDao, month: YearMonth, pick: (YearMonth) -> Unit) {
    var year by remember { mutableIntStateOf(month.year) }
    val start = monthRange(YearMonth.of(year, 1)).first
    val end = monthRange(YearMonth.of(year, 12)).last + 1
    val txns by remember(year) { dao.txnsBetween(start, end) }.collectAsState(initial = emptyList())
    val byMonth = txns.groupBy { YearMonth.from(localDate(it.date)) }
    val maxExpense = (1..12).maxOf { totals(byMonth[YearMonth.of(year, it)].orEmpty()).expense }.coerceAtLeast(1)

    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        item { TotalsCard({ MonthBar(YearMonth.of(year, 1), { year = it.year }, label = "$year", step = 12) }, totals(txns)) }
        item {
            AppCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Column {
                    (12 downTo 1).map { YearMonth.of(year, it) }.forEachIndexed { i, m ->
                        val t = totals(byMonth[m].orEmpty())
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        Column(Modifier.fillMaxWidth().clickable { pick(m) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row {
                                Text(formatMonth(m), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                Text(formatAmount(t.net), color = if (t.net >= 0) IncomeBlue else ExpenseRed, fontWeight = FontWeight.SemiBold)
                            }
                            LinearProgressIndicator(
                                progress = { t.expense.toFloat() / maxExpense },
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp),
                                color = ExpenseRed, trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                            Text("in ${formatAmount(t.income)} · out ${formatAmount(t.expense)}", style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                    }
                }
            }
        }
    }
}
