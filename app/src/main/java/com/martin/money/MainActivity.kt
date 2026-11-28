@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import android.content.Context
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val dao = AppDb.get(this).dao()
        val secrets = SecretStore(this)
        setContent { AppTheme { Surface(Modifier.fillMaxSize().imePadding(), color = MaterialTheme.colorScheme.background) { App(dao, secrets) } } }
    }
}

sealed interface Overlay {
    data class EditTxn(val id: Long?) : Overlay
    data class EditSnapshot(val id: Long?) : Overlay
    data class Category(val rootId: Long) : Overlay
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
    // A stack, so a transaction opened from a category screen returns to that screen.
    var overlays by remember { mutableStateOf(listOf<Overlay>()) }
    val push: (Overlay) -> Unit = { overlays = overlays + it }
    val pop: () -> Unit = { overlays = overlays.dropLast(1) }
    BackHandler(enabled = overlays.isNotEmpty()) { pop() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        if (prefs.getInt("categoryScheme", 0) < 1) {
            val moved = dao.applyCategoryScheme()
            prefs.edit().putInt("categoryScheme", 1).apply()
            if (moved > 0) toast(context, "Categories reorganized: $moved transactions moved")
        }
    }

    when (val o = overlays.lastOrNull()) {
        is Overlay.EditTxn -> { EditTxnScreen(dao, o.id, pop); return }
        is Overlay.EditSnapshot -> { EditSnapshotScreen(dao, secrets, o.id, pop); return }
        is Overlay.Category -> { CategoryScreen(dao, o.rootId, month, { month = it }, { push(Overlay.EditTxn(it)) }, pop); return }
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
                Tab.Trans, Tab.Stats -> FloatingActionButton(onClick = { push(Overlay.EditTxn(null)) }, containerColor = Coral, contentColor = Color.White) {
                    Icon(Icons.Default.Add, "Add transaction")
                }
                Tab.Invest -> ExtendedFloatingActionButton(
                    onClick = { push(Overlay.EditSnapshot(null)) }, containerColor = Coral, contentColor = Color.White,
                    icon = { Icon(Icons.Default.Add, null) }, text = { Text("Snapshot") },
                )
                else -> {}
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                Tab.Trans -> TransactionsTab(dao, month, { month = it }) { push(Overlay.EditTxn(it)) }
                Tab.Stats -> StatsTab(dao, month, { month = it }) { push(Overlay.Category(it)) }
                Tab.Accounts -> AccountsTab(dao)
                Tab.Invest -> InvestTab(dao, secrets) { push(Overlay.EditSnapshot(it)) }
                Tab.More -> MoreTab(dao, secrets)
            }
        }
    }
}
