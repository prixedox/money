@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
fun InvestTab(dao: MoneyDao, open: (Long?) -> Unit) {
    val snapshots by remember { dao.snapshots() }.collectAsState(initial = emptyList())
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Button(onClick = { open(null) }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Coral)) {
                Text("+ New snapshot")
            }
        }
        val last = snapshots.lastOrNull()
        if (last == null) {
            item { Text("No snapshots yet. Add one, or import your Google Sheet in More.", color = Muted) }
        } else {
            item { SummaryCard(last) }
            if (snapshots.size >= 2) item { HistoryChart(snapshots) }
            item { PlanCard(last.stats().totalCzk) }
            item { Text("Snapshots", style = MaterialTheme.typography.titleMedium) }
            items(snapshots.reversed(), key = { it.id }) { s ->
                val st = s.stats()
                Row(Modifier.fillMaxWidth().clickable { open(s.id) }.padding(vertical = 8.dp)) {
                    Text(formatDay(LocalDate.ofEpochDay(s.epochDay)), Modifier.weight(1f))
                    Text(formatCzk(st.totalCzk), Modifier.padding(end = 12.dp))
                    Text(formatPercent(st.profitPct), color = signColor(st.profit), modifier = Modifier.width(80.dp))
                }
                HorizontalDivider(thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun SummaryCard(s: Snapshot) {
    val st = s.stats()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Portfolio · ${formatDay(LocalDate.ofEpochDay(s.epochDay))}", color = Muted, style = MaterialTheme.typography.bodySmall)
            Text(formatCzk(st.totalCzk), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("€ ${groupThousands(kotlin.math.round(st.totalEur).toLong())}  ·  EUR/CZK ${formatNumber(s.eurCzk, 3)}", color = Muted)
            Text("Profit ${formatCzk(st.profit)}  (${formatPercent(st.profitPct)})", color = signColor(st.profit), fontWeight = FontWeight.SemiBold)
            Text("Invested ${formatCzk(st.totalPrincipal)}")
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row {
                Column(Modifier.weight(1f)) {
                    Text("Stocks ${formatPercent(st.stocksWeight)}", fontWeight = FontWeight.SemiBold)
                    Text(formatCzk(st.stocksCzk))
                    Text(formatCzk(st.stocksProfit), color = signColor(st.stocksProfit))
                }
                Column(Modifier.weight(1f)) {
                    Text("Crypto ${formatPercent(st.cryptoWeight)}", fontWeight = FontWeight.SemiBold)
                    Text(formatCzk(st.cryptoCzk))
                    Text(formatCzk(st.cryptoProfit), color = signColor(st.cryptoProfit))
                }
            }
        }
    }
}

@Composable
private fun HistoryChart(snapshots: List<Snapshot>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("● Total", color = Coral); Spacer(Modifier.width(12.dp)); Text("● Invested", color = IncomeBlue)
            }
            val stats = snapshots.map { it.stats() }
            LineChart(
                xs = snapshots.map { it.epochDay },
                series = listOf(Coral to stats.map { it.totalCzk }, IncomeBlue to stats.map { it.totalPrincipal }),
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "${formatDay(LocalDate.ofEpochDay(snapshots.first().epochDay))} – ${formatDay(LocalDate.ofEpochDay(snapshots.last().epochDay))}",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }
    }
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
    val g = parseCzechNumber(goal)
    val y = years.toIntOrNull()?.takeIf { it > 0 }
    val r = parseCzechNumber(ret)?.div(100)
    val w = parseCzechNumber(takeout)?.div(100)?.takeIf { it > 0 }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Plan", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanField("Monthly goal Kč", goal, g == null, Modifier.weight(1.4f)) { goal = it; prefs.set("monthlyGoal", it) }
                PlanField("Years", years, y == null, Modifier.weight(1f)) { years = it; prefs.set("years", it) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlanField("Return % / yr", ret, r == null, Modifier.weight(1f)) { ret = it; prefs.set("returnPct", it) }
                PlanField("Takeout % / yr", takeout, w == null, Modifier.weight(1f)) { takeout = it; prefs.set("takeoutPct", it) }
            }
            if (g != null && y != null && r != null && w != null) {
                val target = requiredCapital(g, w)
                Text("Needed: ${formatCzk(target)}  (yearly ${formatCzk(g * 12)})", fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = { (currentTotal / target).toFloat().coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = Coral)
                Text("You have ${formatPercent(currentTotal / target)} of it.")
                Text("Invest ${formatCzk(requiredMonthlyContribution(target, currentTotal, y, r))} / month to get there in $y years.")
            }
        }
    }
}

@Composable
private fun PlanField(label: String, value: String, error: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, modifier, label = { Text(label) }, singleLine = true, isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
}

@Composable
fun EditSnapshotScreen(dao: MoneyDao, secrets: SecretStore, snapshotId: Long?, close: () -> Unit) {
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
    val status = remember { mutableStateListOf<String>() }
    var fetching by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun value(k: String) = parseCzechNumber(fields.getValue(k))
    val parsed = fields.keys.associateWith { value(it) }
    val draft = if (parsed.values.all { it != null }) Snapshot(
        id = base.id, epochDay = date.toEpochDay(), degiroEur = parsed["degiro"]!!, coinbaseEur = parsed["coinbase"]!!,
        t212Czk = parsed["t212"]!!, eurCzk = parsed["rate"]!!, t212Principal = parsed["t212P"]!!,
        degiroPrincipal = parsed["degiroP"]!!, cryptoPrincipal = parsed["cryptoP"]!!,
    ) else null

    fun fetch() = scope.launch {
        fetching = true
        status.clear()
        withContext(Dispatchers.IO) {
            runCatching { fetchCnbEurCzk() }
                .onSuccess { fields["rate"] = num(it.eurCzk, 3); status += "ČNB: EUR/CZK ${formatNumber(it.eurCzk, 3)} (${formatDay(it.date)})" }
                .onFailure { status += "ČNB failed: ${it.message}" }
            val key = secrets.get(SecretStore.T212_KEY)
            if (key.isEmpty()) status += "Trading 212: not set up (More → Connectors)"
            else runCatching { fetchT212(key, secrets.get(SecretStore.T212_SECRET)) }
                .onSuccess {
                    fields["t212"] = num(it.totalValue)
                    status += "Trading 212: ${formatNumber(it.totalValue, 0)} ${it.currency}" + if (it.currency != "CZK") " ⚠ account is not in CZK" else ""
                }
                .onFailure { status += "Trading 212 failed: ${it.message}" }
            val cbName = secrets.get(SecretStore.COINBASE_KEY_NAME)
            if (cbName.isEmpty()) status += "Coinbase: not set up (More → Connectors)"
            else runCatching { fetchCoinbase(cbName, secrets.get(SecretStore.COINBASE_PRIVATE_KEY)) }
                .onSuccess {
                    fields["coinbase"] = num(it.totalEur)
                    status += "Coinbase: € ${formatNumber(it.totalEur, 0)} from ${it.holdings.size} assets" +
                        if (it.unpriced.isNotEmpty()) " ⚠ no EUR price for ${it.unpriced.joinToString()}" else ""
                }
                .onFailure { status += "Coinbase failed: ${it.message}" }
            status += "Degiro: enter the EUR value from the Degiro app (no official API)."
        }
        fetching = false
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(if (snapshotId == null) "New snapshot" else "Edit snapshot") }, navigationIcon = { TextButton(onClick = close) { Text("← Back") } }) },
    ) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickDate = true }, Modifier.fillMaxWidth()) { Text("Date: ${formatDay(date)}") }
            Button(onClick = { fetch() }, enabled = !fetching, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = IncomeBlue)) {
                Text(if (fetching) "Fetching…" else "Fetch from connectors")
            }
            status.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = if ("failed" in it || "⚠" in it) ExpenseRed else Muted) }
            Text("Values", style = MaterialTheme.typography.titleSmall)
            SnapField("Degiro (EUR)", "degiro", fields, parsed)
            SnapField("Coinbase (EUR)", "coinbase", fields, parsed)
            SnapField("Trading 212 (CZK)", "t212", fields, parsed)
            SnapField("EUR/CZK rate", "rate", fields, parsed)
            Text("Invested so far (CZK)", style = MaterialTheme.typography.titleSmall)
            SnapField("Degiro principal", "degiroP", fields, parsed)
            SnapField("Trading 212 principal", "t212P", fields, parsed)
            SnapField("Crypto principal", "cryptoP", fields, parsed)
            draft?.stats()?.let { st ->
                Text("Total ${formatCzk(st.totalCzk)} · profit ${formatCzk(st.profit)} (${formatPercent(st.profitPct)})",
                    color = signColor(st.profit), fontWeight = FontWeight.SemiBold)
            }
            Button(
                enabled = draft != null,
                onClick = {
                    val sameDay = all.firstOrNull { it.epochDay == draft!!.epochDay && it.id != draft.id }
                    scope.launch {
                        // One snapshot per day: saving onto an existing day overwrites it.
                        sameDay?.let { if (draft!!.id != 0L) dao.deleteSnapshot(draft.id) }
                        dao.upsertSnapshot(draft!!.copy(id = sameDay?.id ?: draft.id))
                        close()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Coral),
            ) { Text("Save") }
            if (snapshotId != null) OutlinedButton(onClick = { confirmDelete = true }, Modifier.fillMaxWidth()) { Text("Delete") }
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
        ConfirmDialog("Delete snapshot?", "Snapshot of ${formatDay(date)} will be deleted.", "Delete", {
            scope.launch { dao.deleteSnapshot(snapshotId!!); close() }
        }) { confirmDelete = false }
    }
}

private fun num(v: Double, decimals: Int = 2): String =
    if (v % 1.0 == 0.0) v.toLong().toString() else formatNumber(v, decimals)

@Composable
private fun SnapField(label: String, key: String, fields: MutableMap<String, String>, parsed: Map<String, Double?>) {
    OutlinedTextField(
        fields.getValue(key), { fields[key] = it }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        isError = parsed[key] == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

