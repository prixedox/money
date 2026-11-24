@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.martin.money

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

private fun lastAccountPrefs(context: Context) = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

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
    var pickDate by remember { mutableStateOf(false) }
    var addCategoryUnder by remember { mutableStateOf<Category?>(null) }
    var addingCategory by remember { mutableStateOf(false) }
    var showErrors by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }

    LaunchedEffect(txnId) {
        if (txnId == null) return@LaunchedEffect
        val t = dao.txn(txnId) ?: run { toast(context, "Transaction $txnId no longer exists"); close(); return@LaunchedEffect }
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(t.date), zone)
        type = t.type; date = dt.toLocalDate(); time = dt.toLocalTime(); accountId = t.accountId; toAccountId = t.toAccountId
        categoryId = t.categoryId; amount = formatAmountInput(t.amount); note = t.note; description = t.description
        loaded = true
    }
    LaunchedEffect(accounts) {
        if (txnId == null && accountId == null && accounts.isNotEmpty()) {
            val last = lastAccountPrefs(context).getLong("lastAccountId", -1)
            accountId = accounts.firstOrNull { it.id == last }?.id ?: accounts.first().id
        }
    }
    if (!loaded) return
    LaunchedEffect(Unit) { if (txnId == null) amountFocus.requestFocus() }

    val byId = categories.associateBy { it.id }
    val amountValue = parseAmount(amount)?.takeIf { it > 0 }
    val transferOk = type != TxnType.TRANSFER || (toAccountId != null && toAccountId != accountId)
    val valid = amountValue != null && accountId != null && transferOk
    val color = typeColor(type)

    fun save() {
        if (!valid) { showErrors = true; return }
        scope.launch {
            dao.upsertTxn(
                Txn(
                    id = txnId ?: 0, type = type,
                    date = LocalDateTime.of(date, time).atZone(zone).toInstant().toEpochMilli(),
                    accountId = accountId!!,
                    toAccountId = if (type == TxnType.TRANSFER) toAccountId else null,
                    categoryId = if (type == TxnType.TRANSFER) null else categoryId,
                    amount = amountValue!!, note = note.trim(), description = description.trim(),
                )
            )
            lastAccountPrefs(context).edit().putLong("lastAccountId", accountId!!).apply()
            close()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (txnId == null) "New transaction" else "Edit transaction", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { if (txnId != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Button(
                onClick = ::save,
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp).height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = color),
            ) { Icon(Icons.Default.Check, null); Text("  Save", fontWeight = FontWeight.Bold) }
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TxnType.entries.forEachIndexed { i, t ->
                    SegmentedButton(
                        selected = type == t,
                        onClick = { type = t; if (byId[categoryId]?.type != t) categoryId = null },
                        shape = SegmentedButtonDefaults.itemShape(i, TxnType.entries.size),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = typeColor(t).copy(alpha = 0.15f), activeContentColor = typeColor(t)),
                    ) { Text(t.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }

            OutlinedTextField(
                amount, { amount = it }, Modifier.fillMaxWidth().focusRequester(amountFocus),
                placeholder = { Text("0", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.displaySmall) },
                suffix = { Text("Kč", style = MaterialTheme.typography.titleLarge, color = color) },
                singleLine = true, isError = showErrors && amountValue == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visualTransformation = ThousandsTransformation,
                textStyle = MaterialTheme.typography.displaySmall.copy(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = color, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val today = LocalDate.now()
                FilterChip(date == today, { date = today }, { Text("Today") })
                FilterChip(date == today.minusDays(1), { date = today.minusDays(1) }, { Text("Yesterday") })
                AssistChip({ pickDate = true }, { Text(formatDay(date)) }, leadingIcon = { Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp)) })
            }

            if (type != TxnType.TRANSFER) {
                Label("Category")
                val parents = categories.filter { it.type == type && it.parentId == null }
                val selectedRoot = rootCategory(categoryId, byId)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    parents.forEach { p ->
                        FilterChip(
                            selected = selectedRoot?.id == p.id,
                            onClick = { categoryId = p.id },
                            label = { Text(p.name) },
                            leadingIcon = { val (icon, color) = categoryStyle(p); Icon(icon, null, Modifier.size(18.dp), tint = color) },
                        )
                    }
                    AssistChip({ addCategoryUnder = null; addingCategory = true }, { Text("New") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(18.dp)) })
                }
                selectedRoot?.let { root ->
                    val subs = categories.filter { it.parentId == root.id }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        subs.forEach { c -> FilterChip(categoryId == c.id, { categoryId = if (categoryId == c.id) root.id else c.id }, { Text(c.name) }) }
                        AssistChip({ addCategoryUnder = root; addingCategory = true }, { Text("Sub") }, leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) })
                    }
                }
            }

            Label(if (type == TxnType.TRANSFER) "From" else "Account", showErrors && accountId == null)
            AccountChips(accounts, accountId) { accountId = it }
            if (type == TxnType.TRANSFER) {
                Label("To", showErrors && !transferOk)
                AccountChips(accounts.filter { it.id != accountId }, toAccountId) { toAccountId = it }
            }

            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.EditNote, null) }, shape = MaterialTheme.shapes.medium)
            OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Description (optional)") },
                minLines = 2, shape = MaterialTheme.shapes.medium)
            Spacer(Modifier.height(8.dp))
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text("OK") }
            },
        ) { DatePicker(state) }
    }
    if (addingCategory) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addingCategory = false },
            title = { Text(addCategoryUnder?.let { "New subcategory of ${it.name}" } ?: "New category") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    scope.launch {
                        categoryId = dao.insertCategory(Category(type = type, name = name.trim(), parentId = addCategoryUnder?.id))
                        addingCategory = false
                    }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { addingCategory = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        ConfirmDialog("Delete transaction?", "This cannot be undone.", "Delete", {
            scope.launch { dao.deleteTxn(txnId!!); close() }
        }) { confirmDelete = false }
    }
}

@Composable
private fun Label(text: String, error: Boolean = false) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        color = if (error) MaterialTheme.colorScheme.error else Muted)
}

@Composable
private fun AccountChips(accounts: List<Account>, selected: Long?, pick: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        accounts.forEach { a ->
            FilterChip(selected == a.id, { pick(a.id) }, { Text(a.name) },
                leadingIcon = { Icon(Icons.Default.AccountBalanceWallet, null, Modifier.size(18.dp)) })
        }
    }
}

