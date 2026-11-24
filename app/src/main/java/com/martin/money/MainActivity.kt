@file:OptIn(ExperimentalMaterial3Api::class)

package com.martin.money

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDb.get(this).dao()
        val secrets = SecretStore(this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Coral, secondary = IncomeBlue, primaryContainer = Color(0xFFFFE3E4))) {
                Surface(Modifier.fillMaxSize()) { App(dao, secrets) }
            }
        }
    }
}

sealed interface Overlay {
    data class EditTxn(val id: Long?) : Overlay
    data class EditSnapshot(val id: Long?) : Overlay
}

private enum class Tab(val label: String, val icon: String) {
    Trans("Trans.", "📒"), Stats("Stats", "📊"), Accounts("Accounts", "🏦"), Invest("Invest", "📈"), More("More", "⚙️")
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
        topBar = { TopAppBar(title = { Text(if (tab == Tab.Trans) "Money" else tab.label) }) },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Text(t.icon) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.Trans || tab == Tab.Stats) {
                FloatingActionButton(onClick = { overlay = Overlay.EditTxn(null) }, containerColor = Coral, contentColor = Color.White) {
                    Text("+", style = MaterialTheme.typography.headlineMedium)
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                Tab.Trans -> TransactionsTab(dao, month, { month = it }) { overlay = Overlay.EditTxn(it) }
                Tab.Stats -> StatsTab(dao, month) { month = it }
                Tab.Accounts -> AccountsTab(dao)
                Tab.Invest -> InvestTab(dao) { overlay = Overlay.EditSnapshot(it) }
                Tab.More -> MoreTab(dao, secrets)
            }
        }
    }
}
