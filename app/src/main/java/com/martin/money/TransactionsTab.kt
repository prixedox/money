package com.martin.money

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !monthly, onClick = { monthly = false }, label = { Text("Daily") })
            FilterChip(selected = monthly, onClick = { monthly = true }, label = { Text("Monthly") })
        }
        if (monthly) MonthlyView(dao, month) { onMonth(it); monthly = false }
        else DailyView(dao, month, onMonth, open)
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

    MonthBar(month, onMonth)
    SummaryRow(totals(txns))
    HorizontalDivider()
    LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
        if (txns.isEmpty()) item { Text("No transactions this month. Tap + to add one.", Modifier.padding(16.dp), color = Muted) }
        txns.groupBy { localDate(it.date) }.forEach { (day, list) ->
            item(key = "day-$day") { DayHeader(day, totals(list)) }
            items(list, key = { it.id }) { t -> TxnRow(t, accountName, categoryById) { open(t.id) } }
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate, t: Totals) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${day.dayOfMonth}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "  " + day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + "  ${day.monthValue}.${day.year}",
            style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.weight(1f),
        )
        if (t.income > 0) Text(formatAmount(t.income), color = IncomeBlue, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(12.dp))
        if (t.expense > 0) Text(formatAmount(t.expense), color = ExpenseRed, style = MaterialTheme.typography.bodySmall)
    }
}

fun categoryLabel(id: Long?, byId: Map<Long, Category>): String {
    val c = id?.let { byId[it] } ?: return "Uncategorized"
    return c.parentId?.let { byId[it] }?.let { "${it.name} / ${c.name}" } ?: c.name
}

@Composable
private fun TxnRow(t: Txn, accountName: Map<Long, String>, categoryById: Map<Long, Category>, onClick: () -> Unit) {
    val isTransfer = t.type == TxnType.TRANSFER
    val category = if (isTransfer) "Transfer" else categoryLabel(t.categoryId, categoryById)
    val account = if (isTransfer) "${accountName[t.accountId]} → ${accountName[t.toAccountId]}" else accountName[t.accountId].orEmpty()
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(category, Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Column(Modifier.weight(1f)) {
            Text(t.note.ifBlank { category }, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(account, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1)
        }
        Text(formatAmount(t.amount), color = typeColor(t.type), fontWeight = FontWeight.Medium)
    }
    HorizontalDivider(thickness = 0.5.dp)
}

@Composable
private fun MonthlyView(dao: MoneyDao, month: YearMonth, pick: (YearMonth) -> Unit) {
    var year by remember { mutableIntStateOf(month.year) }
    val range = remember(year) { YearMonth.of(year, 1).let { monthRange(it).first } until monthRange(YearMonth.of(year, 12)).last + 1 }
    val txns by remember(year) { dao.txnsBetween(range.first, range.last + 1) }.collectAsState(initial = emptyList())
    MonthBar(YearMonth.of(year, 1), { year = it.year }, label = "$year", step = 12)
    SummaryRow(totals(txns))
    HorizontalDivider()
    val byMonth = txns.groupBy { YearMonth.from(localDate(it.date)) }
    LazyColumn {
        items((12 downTo 1).map { YearMonth.of(year, it) }) { m ->
            val t = totals(byMonth[m].orEmpty())
            Row(Modifier.fillMaxWidth().clickable { pick(m) }.padding(16.dp)) {
                Text(formatMonth(m), Modifier.weight(1f))
                Text(formatAmount(t.income), color = IncomeBlue, modifier = Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall)
                Text(formatAmount(t.expense), color = ExpenseRed, modifier = Modifier.width(110.dp), style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider(thickness = 0.5.dp)
        }
    }
}
