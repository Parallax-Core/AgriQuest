package com.agriquest.ui.plant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.agriquest.domain.stats.StatsPeriod
import com.agriquest.ui.theme.AppTextColor

/**
 * Download statistics: pick a time period, then save the CSV file (Android's Save dialog) or share it.
 * The file opens in Excel or Google Sheets.
 */
@Composable
fun StatsExportDialog(
    plantName: String,
    busy: Boolean,
    onSave: (StatsPeriod) -> Unit,
    onShare: (StatsPeriod) -> Unit,
    onDismiss: () -> Unit
) {
    var period by rememberSaveable { mutableStateOf(StatsPeriod.LAST_7_DAYS) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download statistics") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("$plantName's sensor readings (daily average, min, max and time in range), Water / Fan / Light runs, " +
                    "leaf and fruit scans, and quests, as a CSV file for Excel or Google Sheets.",
                    style = MaterialTheme.typography.bodySmall, color = AppTextColor)
                Column(Modifier.selectableGroup()) {
                    StatsPeriod.entries.forEach { option ->
                        Row(Modifier.fillMaxWidth().selectable(option == period, onClick = { period = option }, role = Role.RadioButton),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(option == period, onClick = null)
                            Text(option.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton({ onSave(period) }, enabled = !busy) { Text("Save file") } },
        dismissButton = {
            Row {
                TextButton({ onShare(period) }, enabled = !busy) { Text("Share") }
                TextButton(onDismiss) { Text("Close") }
            }
        }
    )
}
