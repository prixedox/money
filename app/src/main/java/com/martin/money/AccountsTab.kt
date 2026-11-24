package com.martin.money

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private fun groupIcon(group: String) = when (group.lowercase()) {
    "cash", "hotovost" -> Icons.Default.Payments
    "card", "cards", "karta" -> Icons.Default.CreditCard
    "savings", "spoření" -> Icons.Default.Savings
    else -> Icons.Default.AccountBalance
}

@Composable
fun AccountsTab(dao: MoneyDao) {
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val txns by remember { dao.allTxns() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Account?>(null) }
    val balance = balances(accounts, txns)
    val values = accounts.map { balance.getValue(it.id) }

    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            GradientCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text("NET WORTH", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(formatAmount(values.sum()), color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("Assets", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                            Text(formatAmount(values.filter { it > 0 }.sum()), color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Liabilities", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelMedium)
                            Text(formatAmount(values.filter { it < 0 }.sum()), color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        accounts.groupBy { it.groupName }.forEach { (group, list) ->
            item(key = "g-$group") {
                AppCard(Modifier.fillMaxWidth()) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
                            Text(group.uppercase(), Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(formatAmount(list.sumOf { balance.getValue(it.id) }), color = Muted, style = MaterialTheme.typography.labelMedium)
                        }
                        list.forEach { a ->
                            val b = balance.getValue(a.id)
                            Row(Modifier.fillMaxWidth().clickable { editing = a }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconBubble(groupIcon(a.groupName), if (b < 0) ExpenseRed else IncomeBlue, 36.dp)
                                Text(a.name, Modifier.weight(1f).padding(start = 12.dp), fontWeight = FontWeight.Medium)
                                Text(formatAmount(b), color = if (b < 0) ExpenseRed else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = { editing = Account(name = "", groupName = "Accounts") }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, null); Text("  Add account")
            }
        }
    }
    editing?.let { AccountDialog(dao, it, balance[it.id] ?: 0L) { editing = null } }
}

@Composable
private fun AccountDialog(dao: MoneyDao, account: Account, balanceNow: Long, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(account.name) }
    var group by remember { mutableStateOf(account.groupName) }
    var current by remember { mutableStateOf(formatAmountInput(kotlin.math.abs(balanceNow))) }
    var negative by remember { mutableStateOf(balanceNow < 0) }
    val currentValue = parseAmount(current)?.let { if (negative) -it else it }
    val valid = name.isNotBlank() && group.isNotBlank() && currentValue != null

    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (account.id == 0L) "New account" else "Edit account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, isError = name.isBlank())
                Text("Group", style = MaterialTheme.typography.labelMedium, color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Cash", "Accounts", "Card", "Savings").forEach { g -> FilterChip(group == g, { group = g }, { Text(g) }) }
                }
                OutlinedTextField(
                    current, { current = it }, label = { Text("Current balance (Kč)") }, singleLine = true, isError = currentValue == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visualTransformation = ThousandsTransformation,
                    supportingText = {
                        val start = currentValue?.let { initialBalanceFor(account, balanceNow, it) }
                        Text(if (start == null) "Enter a number" else "Starting balance before all transactions: ${formatAmount(start)}")
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(negative, { negative = it }); Text("Debt (negative balance)")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                scope.launch {
                    runCatching {
                        dao.upsertAccount(account.copy(name = name.trim(), groupName = group.trim(),
                            initialBalance = initialBalanceFor(account, balanceNow, currentValue!!)))
                    }.onSuccess { close() }.onFailure { toast(context, "Could not save: an account named '${name.trim()}' probably exists already.") }
                }
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (account.id != 0L) TextButton(onClick = {
                    scope.launch {
                        val used = dao.txnCountForAccount(account.id)
                        if (used > 0) toast(context, "'${account.name}' has $used transactions; delete or move them first.")
                        else { dao.deleteAccount(account); close() }
                    }
                }) { Text("Delete") }
                TextButton(onClick = close) { Text("Cancel") }
            }
        },
    )
}
