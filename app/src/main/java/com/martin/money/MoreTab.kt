package com.martin.money

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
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
    suspend fun mainToast(text: String) = withContext(Dispatchers.Main) { toast(context, text) }

    val mmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Money Manager import") {
            val bytes = readBytes(context, uri)
            val isZipOrXls = bytes.size > 2 && ((bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) || bytes[0] == 0xD0.toByte())
            val rows = if (isZipOrXls) readXlsx(bytes) else parseCsv(bytes.decodeToString().removePrefix("﻿"))
            val parsed = parseMoneyManagerRows(rows)
            require(parsed.txns.isNotEmpty()) { "No transactions found. Skipped: ${parsed.skipped}" }
            val plan = buildImportPlan(parsed.txns) { it.atZone(zone).toInstant().toEpochMilli() }
            val dates = parsed.txns.map { it.dateTime }
            val t = totals(plan.txns)
            val summary = buildString {
                appendLine("${plan.txns.size} transactions, ${formatDay(dates.min().toLocalDate())} – ${formatDay(dates.max().toLocalDate())}")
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
            mainToast("Exported ${b.txns.size} transactions and ${b.snapshots.size} snapshots")
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Restore") { pending = Pending.Restore(parseBackup(readBytes(context, uri).decodeToString())) }
    }

    Column(Modifier.padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Coral)

        SheetSyncCard(dao, secrets) { label, block -> work(label, block) }

        SectionCard("Investing history", Icons.Default.ShowChart) {
            Text("Load all rows from the investing sheet. Replaces snapshots in the app.", color = Muted, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(sheet, { sheet = it }, Modifier.fillMaxWidth(), label = { Text("Google Sheet link") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { work("Sheet import") { pending = Pending.Snapshots(parseInvestingCsv(fetchSheetCsv(sheet))) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Coral)) { Text("Import from sheet") }
                OutlinedButton(onClick = { csvLauncher.launch(arrayOf("*/*")) }) { Text("CSV file") }
            }
        }

        SectionCard("Money Manager import", Icons.Default.Savings) {
            Text("In Money Manager: More → Backup → Export to Excel. Then pick the .xlsx (or CSV) here.", color = Muted, style = MaterialTheme.typography.bodySmall)
            Button(onClick = { mmLauncher.launch(arrayOf("*/*")) }, colors = ButtonDefaults.buttonColors(containerColor = Coral)) { Text("Choose export file") }
        }

        ConnectorsCard(secrets) { label, block -> work(label, block) }

        SectionCard("Backup", Icons.Default.Backup) {
            Text("Everything except connector keys. Keep a copy before reinstalling the app.", color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { exportLauncher.launch("money-backup-${LocalDate.now()}.json") }) { Text("Export") }
                OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }) { Text("Restore") }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    when (val p = pending) {
        is Pending.Ledger -> ConfirmDialog("Import Money Manager data?", p.summary, "Replace", {
            pending = null
            work("Import") { dao.replaceLedger(p.plan); mainToast("Imported ${p.plan.txns.size} transactions") }
        }) { pending = null }
        is Pending.Snapshots -> ConfirmDialog(
            "Replace investing history?",
            "${p.list.size} snapshots, ${p.list.firstOrNull()?.let { formatDay(LocalDate.ofEpochDay(it.epochDay)) }} – " +
                "${p.list.lastOrNull()?.let { formatDay(LocalDate.ofEpochDay(it.epochDay)) }}. Current snapshots are deleted.",
            "Replace", {
                pending = null
                work("Import") { dao.replaceSnapshots(p.list); mainToast("Imported ${p.list.size} snapshots") }
            }) { pending = null }
        is Pending.Restore -> ConfirmDialog(
            "Restore backup?",
            "${p.backup.txns.size} transactions, ${p.backup.accounts.size} accounts, ${p.backup.snapshots.size} snapshots. ALL current data is replaced.",
            "Restore", {
                pending = null
                work("Restore") { dao.replaceAll(p.backup); mainToast("Backup restored") }
            }) { pending = null }
        null -> {}
    }
}

@Composable
private fun SectionCard(title: String, icon: ImageVector, expandable: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(!expandable) }
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().clickable(enabled = expandable) { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                IconBubble(icon, Coral, 36.dp)
                Text(title, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (expandable) Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = Muted)
            }
            if (open) content()
        }
    }
}

@Composable
private fun SheetSyncCard(dao: MoneyDao, secrets: SecretStore, work: (String, suspend () -> Unit) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var url by remember { mutableStateOf(secrets.get(SecretStore.SHEET_URL)) }
    var status by remember { mutableStateOf("") }
    val connected = secrets.get(SecretStore.SHEET_URL).isNotEmpty() && url == secrets.get(SecretStore.SHEET_URL)

    SectionCard("Google Sheet sync", Icons.Default.CloudSync) {
        Text(
            if (connected) "Connected. Every saved snapshot is written to your investing sheet."
            else "Write every new snapshot into your investing sheet automatically. One-time setup, about 2 minutes:",
            style = MaterialTheme.typography.bodySmall, color = Muted,
        )
        if (!connected) {
            listOf(
                "Tap “Copy setup script”.",
                "Open the sheet on a computer → Extensions → Apps Script. Delete the sample code and paste.",
                "Deploy → New deployment → type Web app. Execute as: Me. Who has access: Anyone. Deploy and allow access.",
                "Copy the Web app URL, paste it below and tap Connect.",
            ).forEachIndexed { i, step ->
                Row { Text("${i + 1}.", Modifier.width(20.dp), fontWeight = FontWeight.Bold, color = Coral); Text(step, style = MaterialTheme.typography.bodySmall) }
            }
        }
        OutlinedButton(onClick = {
            val secret = secrets.get(SecretStore.SHEET_SECRET).ifEmpty { newSheetSecret().also { secrets.put(SecretStore.SHEET_SECRET, it) } }
            val template = context.assets.open("sheet-sync.gs").use { it.readBytes().decodeToString() }
            clipboard.setText(AnnotatedString(sheetScript(template, secret)))
            toast(context, "Script copied. Paste it into Apps Script.")
        }) { Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp)); Text("  Copy setup script") }
        OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Web app URL (https://script.google.com/…/exec)") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = url.isNotEmpty(),
                onClick = {
                    status = "Connecting…"
                    work("Connect") {
                        val secret = secrets.get(SecretStore.SHEET_SECRET)
                        require(secret.isNotEmpty()) { "Copy the setup script first - it creates the secret." }
                        val pong = postToSheet(url, sheetPingBody(secret))
                        secrets.put(SecretStore.SHEET_URL, url)
                        val written = syncSnapshots(dao, secrets)
                        status = "✓ Connected to sheet with ${pong.optInt("rows")} rows." + if (written > 0) " Wrote $written new." else ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Coral),
            ) { Text(if (connected) "Test & sync" else "Connect") }
            if (connected) TextButton(onClick = { secrets.put(SecretStore.SHEET_URL, ""); url = ""; status = "Disconnected." }) { Text("Disconnect") }
        }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall, color = if (status.startsWith("✓")) ProfitGreen else Muted)
    }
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

    SectionCard("Broker connectors", Icons.Default.Link, expandable = true) {
        Text("ČNB exchange rate needs no setup. Degiro has no official API, so you type its value. Keys are encrypted on this phone.",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        Text("Trading 212", fontWeight = FontWeight.SemiBold)
        Text("App → Settings → API (Beta) → Generate key with only 'Account data'.", style = MaterialTheme.typography.bodySmall, color = Muted)
        OutlinedTextField(t212Key, { t212Key = it }, Modifier.fillMaxWidth(), label = { Text("API key") }, singleLine = true)
        OutlinedTextField(t212Secret, { t212Secret = it }, Modifier.fillMaxWidth(), label = { Text("API secret") }, singleLine = true, visualTransformation = hidden)
        Text("Coinbase", fontWeight = FontWeight.SemiBold)
        Text("portal.cdp.coinbase.com → API keys → Secret API key, signature ECDSA, View only.", style = MaterialTheme.typography.bodySmall, color = Muted)
        OutlinedTextField(cbName, { cbName = it }, Modifier.fillMaxWidth(), label = { Text("Key name (organizations/…/apiKeys/…)") })
        OutlinedTextField(cbKey, { cbKey = it }, Modifier.fillMaxWidth(), label = { Text("Private key (-----BEGIN EC PRIVATE KEY-----…)") },
            minLines = 2, maxLines = 4, visualTransformation = hidden)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { save(); toast(context, "Saved") }, colors = ButtonDefaults.buttonColors(containerColor = Coral)) { Text("Save") }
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
}
