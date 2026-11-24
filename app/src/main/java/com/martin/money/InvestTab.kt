@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset


@Composable
fun InvestTab(dao: MoneyDao, secrets: SecretStore, open: (Long?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshots by remember { dao.snapshots() }.collectAsState(initial = emptyList())
    val unsynced = snapshots.count { !it.synced }
    val sheetConnected = remember { secrets.get(SecretStore.SHEET_URL).isNotEmpty() }
    var syncing by remember { mutableStateOf(false) }
    var syncError by remember { mutableStateOf<String?>(null) }
    var showAll by remember { mutableStateOf(false) }

    fun sync() {
        syncing = true
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { syncWithSheet(dao, secrets) } }
                .onSuccess { r ->
                    syncError = null
                    val parts = listOfNotNull(
                        "wrote ${r.pushed} to the sheet".takeIf { r.pushed > 0 },
                        "updated ${r.pulled} from the sheet".takeIf { r.pulled > 0 },
                    )
                    if (parts.isNotEmpty()) toast(context, "Google Sheet: " + parts.joinToString(", "))
                }
                .onFailure { syncError = it.message ?: it.toString() }
            syncing = false
        }
    }
    // Every time the tab opens, so edits made directly in the sheet show up without a manual import.
    LaunchedEffect(Unit) { sync() }

    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val last = snapshots.lastOrNull()
        if (last == null) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.ShowChart, null, tint = Coral, modifier = Modifier.size(48.dp))
                        Text("No snapshots yet", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                        Text("Import your history in More → Investing sheet, or tap + Snapshot.", color = Muted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            return@LazyColumn
        }
        val error = syncError
        if (error != null || (unsynced > 0 && sheetConnected)) item {
            AppCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (error != null) Icons.Default.CloudOff else Icons.Default.CloudUpload, null, tint = if (error != null) ExpenseRed else IncomeBlue)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        if (unsynced > 0 && sheetConnected) Text("$unsynced snapshot${if (unsynced > 1) "s" else ""} not in Google Sheet")
                        if (error != null) Text("Sheet sync failed: $error", color = ExpenseRed, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(enabled = !syncing, onClick = { sync() }) { Text(if (syncing) "Syncing…" else "Sync") }
                }
            }
        }
        item { PortfolioCard(snapshots) }
        item { PlanCard(last.stats().totalCzk) }
        item { Text("Snapshots", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp)) }
        item {
            AppCard(Modifier.fillMaxWidth()) {
                Column {
                    val shown = if (showAll) snapshots else snapshots.takeLast(30)
                    shown.reversed().forEachIndexed { i, s ->
                        val st = s.stats()
                        val prev = snapshots.getOrNull(snapshots.indexOf(s) - 1)?.stats()?.totalCzk
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        Row(Modifier.fillMaxWidth().clickable { open(s.id) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(formatDay(LocalDate.ofEpochDay(s.epochDay)), fontWeight = FontWeight.Medium)
                                Row {
                                    Text(formatCzk(st.totalCzk), style = MaterialTheme.typography.bodySmall, color = Muted)
                                    prev?.let { p ->
                                        val d = st.totalCzk - p
                                        Text("  " + (if (d >= 0) "▲ " else "▼ ") + formatCzk(kotlin.math.abs(d)),
                                            style = MaterialTheme.typography.bodySmall, color = signColor(d))
                                    }
                                }
                            }
                            ProfitPill(st.profitPct)
                            if (sheetConnected) Icon(
                                if (s.synced) Icons.Default.CloudDone else Icons.Default.CloudOff,
                                if (s.synced) "In sheet" else "Not in sheet",
                                tint = if (s.synced) ProfitGreen.copy(alpha = 0.7f) else Muted,
                                modifier = Modifier.padding(start = 10.dp).size(18.dp),
                            )
                        }
                    }
                    if (!showAll && snapshots.size > 30) TextButton(onClick = { showAll = true }, Modifier.padding(horizontal = 8.dp)) {
                        Text("Show all ${snapshots.size} snapshots")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfitPill(pct: Double) {
    val c = signColor(pct)
    Text(
        (if (pct >= 0) "+" else "") + formatPercent(pct),
        Modifier.clip(CircleShape).background(c.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp),
        color = c, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
    )
}

private class PlanPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("plan", Context.MODE_PRIVATE)
    fun get(key: String, default: String): String = prefs.getString(key, default)!!
    fun set(key: String, value: String) = prefs.edit().putString(key, value).apply()
}

@Composable
private fun PlanCard(currentTotal: Double) {
    val prefs = PlanPrefs(LocalContext.current)
    var goal by remember { mutableStateOf(prefs.get("monthlyGoal", "40000")) }
    var years by remember { mutableStateOf(prefs.get("years", "30")) }
    var ret by remember { mutableStateOf(prefs.get("returnPct", "8")) }
    var takeout by remember { mutableStateOf(prefs.get("takeoutPct", "4")) }
    var editing by remember { mutableStateOf(false) }
    val g = parseCzechNumber(goal)
    val y = years.toIntOrNull()?.takeIf { it > 0 }
    val r = parseCzechNumber(ret)?.div(100)
    val w = parseCzechNumber(takeout)?.div(100)?.takeIf { it > 0 }

    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Flag, null, tint = Coral)
                Text("  Freedom plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = { editing = !editing }) { Icon(if (editing) Icons.Default.Check else Icons.Default.Edit, "Edit plan") }
            }
            if (editing) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlanField("Monthly goal Kč", goal, g == null, Modifier.weight(1.4f)) { goal = it; prefs.set("monthlyGoal", it) }
                    PlanField("Years", years, y == null, Modifier.weight(1f)) { years = it; prefs.set("years", it) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlanField("Return % / yr", ret, r == null, Modifier.weight(1f)) { ret = it; prefs.set("returnPct", it) }
                    PlanField("Takeout % / yr", takeout, w == null, Modifier.weight(1f)) { takeout = it; prefs.set("takeoutPct", it) }
                }
            }
            if (g != null && y != null && r != null && w != null) {
                val target = requiredCapital(g, w)
                val progress = (currentTotal / target).coerceIn(0.0, 1.0)
                Text("${formatCzk(g)} / month needs ${formatCzk(target)}", color = Muted, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(progress = { progress.toFloat() }, Modifier.weight(1f).height(10.dp).clip(CircleShape),
                        color = Coral, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                    Text("  ${formatPercent(progress)}", fontWeight = FontWeight.Bold)
                }
                Text("Invest ${formatCzk(requiredMonthlyContribution(target, currentTotal, y, r))} a month to get there in $y years at ${formatNumber(r * 100, 1)} %.",
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun PlanField(label: String, value: String, error: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier, label = { Text(label) }, singleLine = true, isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), visualTransformation = ThousandsTransformation)
}

@Composable
fun EditSnapshotScreen(dao: MoneyDao, secrets: SecretStore, snapshotId: Long?, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snapshots by remember { dao.snapshots() }.collectAsState(initial = null)
    val all = snapshots ?: return
    val base = snapshotId?.let { id -> all.firstOrNull { it.id == id } } ?: all.lastOrNull()?.copy(id = 0, epochDay = LocalDate.now().toEpochDay())
        ?: Snapshot(epochDay = LocalDate.now().toEpochDay(), degiroEur = 0.0, coinbaseEur = 0.0, t212Czk = 0.0, eurCzk = 0.0,
            t212Principal = 0.0, degiroPrincipal = 0.0, cryptoPrincipal = 0.0)

    var date by remember { mutableStateOf(LocalDate.ofEpochDay(base.epochDay)) }
    val fields = remember {
        mutableStateMapOf(
            "degiro" to num(base.degiroEur), "coinbase" to num(base.coinbaseEur), "t212" to num(base.t212Czk), "rate" to num(base.eurCzk),
            "t212P" to num(base.t212Principal), "degiroP" to num(base.degiroPrincipal), "cryptoP" to num(base.cryptoPrincipal),
        )
    }
    val status = remember { mutableStateMapOf<String, Pair<Boolean?, String>>() }
    var fetching by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val parsed = fields.keys.associateWith { sumExpression(fields.getValue(it))?.toDouble() }
    val draft = if (parsed.values.all { it != null }) Snapshot(
        id = base.id, epochDay = date.toEpochDay(), degiroEur = parsed["degiro"]!!, coinbaseEur = parsed["coinbase"]!!,
        t212Czk = parsed["t212"]!!, eurCzk = parsed["rate"]!!, t212Principal = parsed["t212P"]!!,
        degiroPrincipal = parsed["degiroP"]!!, cryptoPrincipal = parsed["cryptoP"]!!,
    ) else null

    fun fetch() = scope.launch {
        fetching = true
        withContext(Dispatchers.IO) {
            runCatching { fetchCnbEurCzk() }
                .onSuccess { fields["rate"] = num(it.eurCzk, 3); status["rate"] = true to "ČNB ${formatDay(it.date)}" }
                .onFailure { status["rate"] = false to "ČNB: ${it.message}" }
            val key = secrets.get(SecretStore.T212_KEY)
            if (key.isNotEmpty()) runCatching { fetchT212(key, secrets.get(SecretStore.T212_SECRET)) }
                .onSuccess {
                    fields["t212"] = num(it.totalValue)
                    status["t212"] = (it.currency == "CZK") to (if (it.currency == "CZK") "Trading 212 API" else "Account currency is ${it.currency}, not CZK")
                }
                .onFailure { status["t212"] = false to "Trading 212: ${it.message}" }
            val cbName = secrets.get(SecretStore.COINBASE_KEY_NAME)
            if (cbName.isNotEmpty()) runCatching { fetchCoinbase(cbName, secrets.get(SecretStore.COINBASE_PRIVATE_KEY)) }
                .onSuccess {
                    fields["coinbase"] = num(it.totalEur)
                    status["coinbase"] = it.unpriced.isEmpty() to ("Coinbase API, ${it.holdings.size} assets" +
                        if (it.unpriced.isNotEmpty()) " (no price: ${it.unpriced.joinToString()})" else "")
                }
                .onFailure { status["coinbase"] = false to "Coinbase: ${it.message}" }
        }
        fetching = false
    }
    LaunchedEffect(Unit) { if (snapshotId == null) fetch() }

    fun save() {
        val d = draft ?: return
        saving = true
        scope.launch {
            val sameDay = all.firstOrNull { it.epochDay == d.epochDay && it.id != d.id }
            // One snapshot per day: saving onto an existing day overwrites it.
            if (sameDay != null && d.id != 0L) dao.deleteSnapshot(d.id)
            dao.upsertSnapshot(d.copy(id = sameDay?.id ?: d.id, synced = false))
            if (secrets.get(SecretStore.SHEET_URL).isNotEmpty()) {
                runCatching { withContext(Dispatchers.IO) { syncSnapshots(dao, secrets) } }
                    .onSuccess { toast(context, "Saved and written to Google Sheet") }
                    .onFailure { toast(context, "Saved. Sheet sync failed: ${it.message}") }
            }
            close()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (snapshotId == null) "New snapshot" else "Edit snapshot", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (snapshotId != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().imePadding().padding(16.dp)) {
                draft?.stats()?.let { st ->
                    Text("Total ${formatCzk(st.totalCzk)} · profit ${formatCzk(st.profit)} (${formatPercent(st.profitPct)})",
                        color = signColor(st.profit), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
                }
                Button(onClick = ::save, enabled = draft != null && !saving, modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Coral)) {
                    Text(if (saving) "Saving…" else "Save snapshot", fontWeight = FontWeight.Bold)
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AssistChip({ pickDate = true }, { Text(formatDay(date)) }, leadingIcon = { Icon(Icons.Default.CalendarMonth, null, Modifier.size(18.dp)) })
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onClick = { fetch() }, enabled = !fetching) {
                    if (fetching) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                    Text(if (fetching) "  Fetching" else "  Fetch live")
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Current value", fontWeight = FontWeight.Bold)
                    SnapField("Degiro", "EUR", "degiro", fields, parsed, Pair(null, "Type it from the Degiro app").takeIf { snapshotId == null })
                    SnapField("Coinbase", "EUR", "coinbase", fields, parsed, status["coinbase"])
                    SnapField("Trading 212", "CZK", "t212", fields, parsed, status["t212"])
                    SnapField("EUR/CZK rate", "", "rate", fields, parsed, status["rate"])
                }
            }
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Invested so far", fontWeight = FontWeight.Bold)
                    Text("Change only after a new deposit.", color = Muted, style = MaterialTheme.typography.bodySmall)
                    SnapField("Degiro principal", "CZK", "degiroP", fields, parsed, null)
                    SnapField("Trading 212 principal", "CZK", "t212P", fields, parsed, null)
                    SnapField("Crypto principal", "CZK", "cryptoP", fields, parsed, null)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { pickDate = false }, confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                pickDate = false
            }) { Text("OK") }
        }) { DatePicker(state) }
    }
    if (confirmDelete) {
        ConfirmDialog("Delete snapshot?", "Snapshot of ${formatDay(date)} is deleted from the app (not from the Google Sheet).", "Delete", {
            scope.launch { dao.deleteSnapshot(snapshotId!!); close() }
        }) { confirmDelete = false }
    }
}

private fun num(v: Double, decimals: Int = 2): String =
    if (v % 1.0 == 0.0) v.toLong().toString() else formatNumberInput(v, decimals)

@Composable
private fun SnapField(label: String, unit: String, key: String, fields: MutableMap<String, String>, parsed: Map<String, Double?>, status: Pair<Boolean?, String>?) {
    OutlinedTextField(
        fields.getValue(key), { fields[key] = it }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        suffix = { if (unit.isNotEmpty()) Text(unit, color = Muted) },
        isError = parsed[key] == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        visualTransformation = ThousandsTransformation,
        shape = MaterialTheme.shapes.small,
        // Not every keyboard's number pad has "+", so the field offers its own for adding up two accounts.
        trailingIcon = { IconButton(onClick = { fields[key] = fields.getValue(key) + "+" }) { Icon(Icons.Default.Add, "Add another amount") } },
        supportingText = {
            val text = fields.getValue(key)
            val sum = parsed[key]?.takeIf { isSum(text) }
            when {
                sum != null -> Text("= ${formatNumber(sum, if (sum % 1.0 == 0.0) 0 else 2)} ${unit}".trim(), color = IncomeBlue, fontWeight = FontWeight.SemiBold)
                status != null -> Text(status.second, color = when (status.first) { true -> ProfitGreen; false -> ExpenseRed; null -> Muted })
            }
        },
    )
}
