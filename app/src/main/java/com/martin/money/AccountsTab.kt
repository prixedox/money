package com.martin.money

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun AccountsTab(dao: MoneyDao) {
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val txns by remember { dao.allTxns() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<Account?>(null) }
    val balance = balances(accounts, txns)
    val values = accounts.map { balance.getValue(it.id) }

    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Stat("Assets", values.filter { it > 0 }.sum(), IncomeBlue, Modifier.weight(1f))
            Stat("Liabilities", values.filter { it < 0 }.sum(), ExpenseRed, Modifier.weight(1f))
            Stat("Total", values.sum(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
        }
        HorizontalDivider()
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            accounts.groupBy { it.groupName }.forEach { (group, list) ->
                item(key = "g-$group") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(group, Modifier.weight(1f), color = Muted, fontWeight = FontWeight.SemiBold)
                        Text(formatAmount(list.sumOf { balance.getValue(it.id) }), color = Muted)
                    }
                }
                items(list, key = { it.id }) { a ->
                    val b = balance.getValue(a.id)
                    Row(Modifier.fillMaxWidth().clickable { editing = a }.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(a.name, Modifier.weight(1f))
                        Text(formatAmount(b), color = if (b < 0) ExpenseRed else IncomeBlue)
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
            item {
                TextButton(onClick = { editing = Account(name = "", groupName = "Accounts") }, Modifier.padding(8.dp)) { Text("+ Add account") }
            }
        }
    }
    editing?.let { AccountDialog(dao, it) { editing = null } }
}

@Composable
private fun Stat(label: String, value: Long, color: Color, modifier: Modifier) {
    Column(modifier.padding(horizontal = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        Text(formatAmount(value), color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AccountDialog(dao: MoneyDao, account: Account, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(account.name) }
    var group by remember { mutableStateOf(account.groupName) }
    var initial by remember { mutableStateOf(formatAmountInput(kotlin.math.abs(account.initialBalance))) }
    var negative by remember { mutableStateOf(account.initialBalance < 0) }
    val initialValue = parseAmount(initial)
    val valid = name.isNotBlank() && group.isNotBlank() && initialValue != null

    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (account.id == 0L) "New account" else "Edit account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, isError = name.isBlank())
                OutlinedTextField(group, { group = it }, label = { Text("Group (Cash, Accounts, Card, Savings…)") }, singleLine = true)
                OutlinedTextField(
                    initial, { initial = it }, label = { Text("Starting balance (Kč)") }, singleLine = true, isError = initialValue == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(negative, { negative = it }); Text("Negative (debt / credit card)")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                scope.launch {
                    runCatching {
                        dao.upsertAccount(account.copy(name = name.trim(), groupName = group.trim(),
                            initialBalance = initialValue!! * if (negative) -1 else 1))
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
