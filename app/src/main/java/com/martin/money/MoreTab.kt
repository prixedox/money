package com.martin.money

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private const val DEFAULT_SHEET = "https://docs.google.com/spreadsheets/d/1Ovpe51wyBEQTcMjwtOsr-I0RM6D9wscRgCx6aafNwC0/edit"

private sealed interface Pending {
    data class Ledger(val plan: ImportPlan, val summary: String) : Pending
    data class Snapshots(val list: List<Snapshot>) : Pending
    data class Restore(val backup: Backup) : Pending
}

@Composable
fun MoreTab(dao: MoneyDao, secrets: SecretStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pending?>(null) }
    var busy by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(DEFAULT_SHEET) }

    /** Runs [block] off the main thread; any failure is shown to the user with its message. */
    fun work(label: String, block: suspend () -> Unit) = scope.launch {
        busy = true
        runCatching { withContext(Dispatchers.IO) { block() } }.onFailure { toast(context, "$label failed: ${it.message}") }
        busy = false
    }

    val mmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Money Manager import") {
            val bytes = readBytes(context, uri)
            val rows = if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) readXlsx(bytes)
                else if (bytes.size > 2 && bytes[0] == 0xD0.toByte()) readXlsx(bytes) // throws the .xls hint
                else parseCsv(bytes.decodeToString().removePrefix("﻿"))
            val parsed = parseMoneyManagerRows(rows)
            require(parsed.txns.isNotEmpty()) { "No transactions found. Skipped: ${parsed.skipped}" }
            val plan = buildImportPlan(parsed.txns) { it.atZone(zone).toInstant().toEpochMilli() }
            val dates = parsed.txns.map { it.dateTime }
            val t = totals(plan.txns)
            val summary = buildString {
                appendLine("${plan.txns.size} transactions, ${dates.min().toLocalDate()} – ${dates.max().toLocalDate()}")
                appendLine("${plan.accounts.size} accounts, ${plan.categories.size} categories")
                appendLine("Income ${formatAmount(t.income)}, expenses ${formatAmount(t.expense)}")
                parsed.skipped.forEach { (reason, n) -> appendLine("Skipped $n: $reason") }
                append("\nThis REPLACES all current transactions, accounts and categories. Investing data is kept.")
            }
            pending = Pending.Ledger(plan, summary)
        }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("CSV import") { pending = Pending.Snapshots(parseInvestingCsv(readBytes(context, uri).decodeToString())) }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work("Export") {
            val b = Backup(dao.allAccountsOnce(), dao.allCategoriesOnce(), dao.allTxnsOnce(), dao.allSnapshotsOnce())
            writeText(context, uri, b.toJson())
            withContext(Dispatchers.Main) { toast(context, "Exported ${b.txns.size} transactions and ${b.snapshots.size} snapshots") }
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Restore") { pending = Pending.Restore(parseBackup(readBytes(context, uri).decodeToString())) }
    }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

        Section("Money Manager import")
        Text("In Money Manager: More → Backup → Export to Excel. Then pick the .xlsx (or a CSV) here.", color = Muted, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { mmLauncher.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Import Money Manager export") }

        Section("Investing sheet import")
        OutlinedTextField(sheet, { sheet = it }, Modifier.fillMaxWidth(), label = { Text("Google Sheet link (shared by link)") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { work("Sheet import") { pending = Pending.Snapshots(parseInvestingCsv(fetchSheetCsv(sheet))) } }) { Text("Import from sheet") }
            OutlinedButton(onClick = { csvLauncher.launch(arrayOf("*/*")) }) { Text("From CSV file") }
        }

        Section("Connectors")
        ConnectorsCard(secrets) { label, block -> work(label, block) }

        Section("Backup")
        Text("Everything except connector keys. Keep a copy before reinstalling the app.", color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { exportLauncher.launch("money-backup-${LocalDate.now()}.json") }) { Text("Export") }
            OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }) { Text("Restore") }
        }
    }

    when (val p = pending) {
        is Pending.Ledger -> ConfirmDialog("Import Money Manager data?", p.summary, "Replace", {
            pending = null
            work("Import") { dao.replaceLedger(p.plan); withContext(Dispatchers.Main) { toast(context, "Imported ${p.plan.txns.size} transactions") } }
        }) { pending = null }
        is Pending.Snapshots -> ConfirmDialog(
            "Replace investing history?",
            "${p.list.size} snapshots, ${p.list.firstOrNull()?.let { formatDay(LocalDate.ofEpochDay(it.epochDay)) }} – " +
                "${p.list.lastOrNull()?.let { formatDay(LocalDate.ofEpochDay(it.epochDay)) }}. Current snapshots are deleted.",
            "Replace", {
                pending = null
                work("Import") { dao.replaceSnapshots(p.list); withContext(Dispatchers.Main) { toast(context, "Imported ${p.list.size} snapshots") } }
            }) { pending = null }
        is Pending.Restore -> ConfirmDialog(
            "Restore backup?",
            "${p.backup.txns.size} transactions, ${p.backup.accounts.size} accounts, ${p.backup.snapshots.size} snapshots. ALL current data is replaced.",
            "Restore", {
                pending = null
                work("Restore") { dao.replaceAll(p.backup); withContext(Dispatchers.Main) { toast(context, "Backup restored") } }
            }) { pending = null }
        null -> {}
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider()
    Text(title, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun ConnectorsCard(secrets: SecretStore, work: (String, suspend () -> Unit) -> Unit) {
    val context = LocalContext.current
    var t212Key by remember { mutableStateOf(secrets.get(SecretStore.T212_KEY)) }
    var t212Secret by remember { mutableStateOf(secrets.get(SecretStore.T212_SECRET)) }
    var cbName by remember { mutableStateOf(secrets.get(SecretStore.COINBASE_KEY_NAME)) }
    var cbKey by remember { mutableStateOf(secrets.get(SecretStore.COINBASE_PRIVATE_KEY)) }
    var result by remember { mutableStateOf("") }
    val hidden = PasswordVisualTransformation()

    fun save() {
        secrets.put(SecretStore.T212_KEY, t212Key.trim())
        secrets.put(SecretStore.T212_SECRET, t212Secret.trim())
        secrets.put(SecretStore.COINBASE_KEY_NAME, cbName.trim())
        secrets.put(SecretStore.COINBASE_PRIVATE_KEY, cbKey.trim())
    }

    Text("ČNB exchange rate needs no setup. Degiro has no official API, so its value stays manual.", color = Muted, style = MaterialTheme.typography.bodySmall)
    Text("Trading 212: Settings → API (Beta) → Generate key with only the 'Account data' permission.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(t212Key, { t212Key = it }, Modifier.fillMaxWidth(), label = { Text("T212 API key") }, singleLine = true)
    OutlinedTextField(t212Secret, { t212Secret = it }, Modifier.fillMaxWidth(), label = { Text("T212 API secret") }, singleLine = true, visualTransformation = hidden)
    Text("Coinbase: portal.cdp.coinbase.com → API keys → Secret API key, signature ECDSA, permission View only.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(cbName, { cbName = it }, Modifier.fillMaxWidth(), label = { Text("Coinbase key name (organizations/…/apiKeys/…)") })
    OutlinedTextField(cbKey, { cbKey = it }, Modifier.fillMaxWidth(), label = { Text("Coinbase private key (-----BEGIN EC PRIVATE KEY-----…)") },
        minLines = 2, maxLines = 4, visualTransformation = hidden)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { save(); toast(context, "Saved (encrypted on this phone)") }, colors = ButtonDefaults.buttonColors(containerColor = Coral)) { Text("Save") }
        OutlinedButton(onClick = {
            save()
            result = "Testing…"
            work("Test") {
                val lines = mutableListOf<String>()
                runCatching { fetchCnbEurCzk() }.onSuccess { lines += "ČNB ✓ EUR/CZK ${formatNumber(it.eurCzk, 3)}" }.onFailure { lines += "ČNB ✗ ${it.message}" }
                if (t212Key.isNotBlank()) runCatching { fetchT212(t212Key.trim(), t212Secret.trim()) }
                    .onSuccess { lines += "Trading 212 ✓ ${formatNumber(it.totalValue, 0)} ${it.currency}" }.onFailure { lines += "Trading 212 ✗ ${it.message}" }
                if (cbName.isNotBlank()) runCatching { fetchCoinbase(cbName.trim(), cbKey) }
                    .onSuccess { lines += "Coinbase ✓ € ${formatNumber(it.totalEur, 0)}" }.onFailure { lines += "Coinbase ✗ ${it.message}" }
                result = lines.joinToString("\n")
            }
        }) { Text("Save & test") }
    }
    if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall)
}

