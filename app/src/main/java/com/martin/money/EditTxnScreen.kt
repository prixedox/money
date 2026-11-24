@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

@Composable
fun EditTxnScreen(dao: MoneyDao, txnId: Long?, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts by remember { dao.accounts() }.collectAsState(initial = emptyList())
    val categories by remember { dao.categories() }.collectAsState(initial = emptyList())

    var loaded by remember { mutableStateOf(txnId == null) }
    var type by remember { mutableStateOf(TxnType.EXPENSE) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var time by remember { mutableStateOf(LocalTime.now().withNano(0)) }
    var accountId by remember { mutableStateOf<Long?>(null) }
    var toAccountId by remember { mutableStateOf<Long?>(null) }
    var categoryId by remember { mutableStateOf<Long?>(null) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf<String?>(null) }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(txnId) {
        if (txnId == null) return@LaunchedEffect
        val t = dao.txn(txnId) ?: run { toast(context, "Transaction $txnId no longer exists"); close(); return@LaunchedEffect }
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(t.date), zone)
        type = t.type; date = dt.toLocalDate(); time = dt.toLocalTime(); accountId = t.accountId; toAccountId = t.toAccountId
        categoryId = t.categoryId; amount = formatAmountInput(t.amount); note = t.note; description = t.description
        loaded = true
    }
    LaunchedEffect(accounts) { if (txnId == null && accountId == null) accountId = accounts.firstOrNull()?.id }
    if (!loaded) return

    val byId = categories.associateBy { it.id }
    val amountValue = parseAmount(amount)?.takeIf { it > 0 }
    val transferOk = type != TxnType.TRANSFER || (toAccountId != null && toAccountId != accountId)
    val valid = amountValue != null && accountId != null && transferOk

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (txnId == null) "New" else "Edit") },
                navigationIcon = { TextButton(onClick = close) { Text("← Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TxnType.entries.forEach { t ->
                    val selected = type == t
                    OutlinedButton(
                        onClick = { type = t; if (byId[categoryId]?.type != t) categoryId = null },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (selected) typeColor(t) else Color.Transparent,
                            contentColor = if (selected) Color.White else typeColor(t),
                        ),
                    ) { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }
            FieldButton("Date", "${formatDay(date)}  ${time.toString().take(5)}") { picking = "date" }
            FieldButton(if (type == TxnType.TRANSFER) "From" else "Account", accounts.firstOrNull { it.id == accountId }?.name ?: "Choose", showErrors && accountId == null) { picking = "account" }
            if (type == TxnType.TRANSFER) {
                FieldButton("To", accounts.firstOrNull { it.id == toAccountId }?.name ?: "Choose", showErrors && !transferOk) { picking = "to" }
            } else {
                FieldButton("Category", if (categoryId == null) "Choose" else categoryLabel(categoryId, byId)) { picking = "category" }
            }
            OutlinedTextField(
                amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Amount (Kč)") }, singleLine = true,
                isError = showErrors && amountValue == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.headlineSmall.copy(color = typeColor(type), fontWeight = FontWeight.SemiBold),
            )
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, singleLine = true)
            OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Description") }, minLines = 2)
            Button(
                onClick = {
                    if (!valid) { showErrors = true; return@Button }
                    scope.launch {
                        dao.upsertTxn(
                            Txn(
                                id = txnId ?: 0,
                                type = type,
                                date = LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli(),
                                accountId = accountId!!,
                                toAccountId = if (type == TxnType.TRANSFER) toAccountId else null,
                                categoryId = if (type == TxnType.TRANSFER) null else categoryId,
                                amount = amountValue!!,
                                note = note.trim(),
                                description = description.trim(),
                            )
                        )
                        close()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Coral),
            ) { Text("Save") }
            if (txnId != null) OutlinedButton(onClick = { confirmDelete = true }, Modifier.fillMaxWidth()) { Text("Delete") }
        }
    }

    when (picking) {
        "date" -> {
            val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            DatePickerDialog(
                onDismissRequest = { picking = null },
                confirmButton = {
                    TextButton(onClick = {
                        state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                        picking = null
                    }) { Text("OK") }
                },
            ) { DatePicker(state) }
        }
        "account" -> ChoiceDialog("Account", accounts, { it.name }, { accountId = it.id; picking = null }) { picking = null }
        "to" -> ChoiceDialog("To account", accounts.filter { it.id != accountId }, { it.name }, { toAccountId = it.id; picking = null }) { picking = null }
        "category" -> CategoryDialog(dao, categories.filter { it.type == type }, type, { categoryId = it; picking = null }) { picking = null }
    }
    if (confirmDelete) {
        ConfirmDialog("Delete transaction?", "This cannot be undone.", "Delete", {
            scope.launch { dao.deleteTxn(txnId!!); close() }
        }) { confirmDelete = false }
    }
}

@Composable
private fun FieldButton(label: String, value: String, error: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (error) MaterialTheme.colorScheme.error else Muted)
        Text(value, style = MaterialTheme.typography.titleMedium)
        HorizontalDivider(color = if (error) MaterialTheme.colorScheme.error else DividerDefaults.color)
    }
}

@Composable
private fun CategoryDialog(dao: MoneyDao, categories: List<Category>, type: TxnType, pick: (Long) -> Unit, dismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }
    var parentForNew by remember { mutableStateOf<Category?>(null) }
    val parents = categories.filter { it.parentId == null }
    val children = categories.filter { it.parentId != null }.groupBy { it.parentId }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Category") },
        text = {
            Column {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(parents) { p ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(p.name, Modifier.weight(1f).clickable { pick(p.id) }.padding(vertical = 10.dp), fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { parentForNew = p }) { Text("+ sub") }
                        }
                        children[p.id].orEmpty().forEach { c ->
                            Text(c.name, Modifier.fillMaxWidth().clickable { pick(c.id) }.padding(start = 20.dp, top = 8.dp, bottom = 8.dp))
                        }
                    }
                }
                OutlinedTextField(
                    newName, { newName = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(parentForNew?.let { "New subcategory of ${it.name}" } ?: "New category") },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = newName.isNotBlank(), onClick = {
                scope.launch { pick(dao.insertCategory(Category(type = type, name = newName.trim(), parentId = parentForNew?.id))) }
            }) { Text("Add & choose") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}
