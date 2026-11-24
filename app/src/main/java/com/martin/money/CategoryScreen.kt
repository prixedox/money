@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth

/** One top-level category in one month: its subcategories and every transaction, opened from Stats. */
@Composable
fun CategoryScreen(dao: MoneyDao, rootId: Long, month: YearMonth, onMonth: (YearMonth) -> Unit, open: (Long) -> Unit, close: () -> Unit) {
    val range = monthRange(month)
    val monthTxns by remember(month) { dao.txnsBetween(range.first, range.last + 1) }.collectAsState(initial = emptyList())
    val categories by remember { dao.categories() }.collectAsState(initial = emptyList())
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val byId = categories.associateBy { it.id }
    val root = byId[rootId]
    val (icon, color) = categoryStyle(root)
    val txns = monthTxns.filter { it.type != TxnType.TRANSFER && rootCategory(it.categoryId, byId)?.id == rootId }
    val total = txns.sumOf { it.amount }
    val subs = txns.groupBy { t -> byId[t.categoryId]?.takeIf { it.parentId != null }?.name ?: "No subcategory" }
        .map { (name, list) -> name to list.sumOf { it.amount } }.sortedByDescending { it.second }
    val accountName = accounts.associate { it.id to it.name }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(root?.name ?: "Category", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        MonthBar(month, onMonth)
                        IconBubble(icon, color, 56.dp)
                        Text(formatAmount(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        Text("${txns.size} transactions", color = Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (subs.size > 1 || subs.firstOrNull()?.first != "No subcategory") item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        subs.forEach { (name, sum) ->
                            Column {
                                Row {
                                    Text(name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                    Text(formatAmount(sum), fontWeight = FontWeight.SemiBold)
                                }
                                LinearProgressIndicator(progress = { sum.toFloat() / total }, color = color,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth().height(6.dp).padding(top = 2.dp))
                            }
                        }
                    }
                }
            }
            if (txns.isEmpty()) item { Text("Nothing in ${formatMonth(month)}.", Modifier.padding(24.dp), color = Muted) }
            else item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column {
                        txns.sortedByDescending { it.date }.forEachIndexed { i, t ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.surfaceVariant)
                            TxnRow(t, accountName, byId, showDate = true) { open(t.id) }
                        }
                    }
                }
            }
        }
    }
}
