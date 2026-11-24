package com.martin.money

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.YearMonth

val Coral = Color(0xFFF2545B)
val IncomeBlue = Color(0xFF3A7BD5)
val ExpenseRed = Color(0xFFF2545B)
val ProfitGreen = Color(0xFF2E9E5B)
val Muted = Color(0xFF8A8A8A)

fun typeColor(type: TxnType): Color = when (type) {
    TxnType.INCOME -> IncomeBlue
    TxnType.EXPENSE -> ExpenseRed
    TxnType.TRANSFER -> Muted
}

fun signColor(value: Double): Color = if (value >= 0) ProfitGreen else ExpenseRed

@Composable
fun MonthBar(month: YearMonth, onChange: (YearMonth) -> Unit, label: String = formatMonth(month), step: Long = 1) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { onChange(month.minusMonths(step)) }) { Icon(Icons.Default.ChevronLeft, "Previous") }
        Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.width(180.dp), textAlign = TextAlign.Center)
        IconButton(onClick = { onChange(month.plusMonths(step)) }) { Icon(Icons.Default.ChevronRight, "Next") }
    }
}

@Composable
fun SummaryRow(t: Totals) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        SummaryCell("Income", formatAmount(t.income), IncomeBlue, Modifier.weight(1f))
        SummaryCell("Exp.", formatAmount(t.expense), ExpenseRed, Modifier.weight(1f))
        SummaryCell("Total", formatAmount(t.net), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
    }
}

@Composable
private fun SummaryCell(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Muted)
        Text(value, color = color, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun <T> ChoiceDialog(title: String, items: List<T>, label: (T) -> String, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(items) { item ->
                    Text(label(item), Modifier.fillMaxWidth().clickable { onPick(item) }.padding(vertical = 12.dp))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

fun readBytes(context: Context, uri: Uri): ByteArray =
    (context.contentResolver.openInputStream(uri) ?: error("Cannot open $uri")).use { it.readBytes() }

fun writeText(context: Context, uri: Uri, text: String) =
    (context.contentResolver.openOutputStream(uri, "wt") ?: error("Cannot open $uri for writing")).use { it.write(text.toByteArray()) }

fun toast(context: Context, message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()
