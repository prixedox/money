@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val dao = AppDb.get(this).dao()
        val secrets = SecretStore(this)
        setContent { AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { App(dao, secrets) } } }
    }
}

sealed interface Overlay {
    data class EditTxn(val id: Long?) : Overlay
    data class EditSnapshot(val id: Long?) : Overlay
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Trans("Ledger", Icons.Default.ReceiptLong),
    Stats("Stats", Icons.Default.PieChart),
    Accounts("Accounts", Icons.Default.AccountBalanceWallet),
    Invest("Invest", Icons.Default.ShowChart),
    More("More", Icons.Default.Settings),
}

@Composable
fun App(dao: MoneyDao, secrets: SecretStore) {
    var tab by remember { mutableStateOf(Tab.Trans) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    BackHandler(enabled = overlay != null) { overlay = null }

    when (val o = overlay) {
        is Overlay.EditTxn -> { EditTxnScreen(dao, o.id) { overlay = null }; return }
        is Overlay.EditSnapshot -> { EditSnapshotScreen(dao, secrets, o.id) { overlay = null }; return }
        null -> {}
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(if (tab == Tab.Trans) "Money" else tab.label, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, t.label) },
                        label = { Text(t.label) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Coral, selectedTextColor = Coral,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                }
            }
        },
        floatingActionButton = {
            when (tab) {
                Tab.Trans, Tab.Stats -> FloatingActionButton(onClick = { overlay = Overlay.EditTxn(null) }, containerColor = Coral, contentColor = Color.White) {
                    Icon(Icons.Default.Add, "Add transaction")
                }
                Tab.Invest -> ExtendedFloatingActionButton(
                    onClick = { overlay = Overlay.EditSnapshot(null) }, containerColor = Coral, contentColor = Color.White,
                    icon = { Icon(Icons.Default.Add, null) }, text = { Text("Snapshot") },
                )
                else -> {}
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                Tab.Trans -> TransactionsTab(dao, month, { month = it }) { overlay = Overlay.EditTxn(it) }
                Tab.Stats -> StatsTab(dao, month) { month = it }
                Tab.Accounts -> AccountsTab(dao)
                Tab.Invest -> InvestTab(dao, secrets) { overlay = Overlay.EditSnapshot(it) }
                Tab.More -> MoreTab(dao, secrets)
            }
        }
    }
}
