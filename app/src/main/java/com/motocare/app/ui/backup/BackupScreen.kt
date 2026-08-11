package com.motocare.app.ui.backup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val portableBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(viewModel::portableBackup) }
    val jsonBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let(viewModel::jsonBackup) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::previewRestore) }
    val expenseCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { uri -> viewModel.export(uri, "expenses") } }
    val fuelCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { uri -> viewModel.export(uri, "fuel_entries") } }
    val serviceCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { uri -> viewModel.export(uri, "service_records") } }
    val odometerCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { uri -> viewModel.export(uri, "odometer_entries") } }
    val suffix = LocalDate.now().toString()
    Scaffold(topBar = { TopAppBar(title = { Text("Backup & export") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.Start) {
            Text("Full backup", style = MaterialTheme.typography.titleLarge)
            Text("Portable backups contain MotoCare records and every accessible photo, receipt, and video. The file stays under your control.")
            Button(enabled = !state.working, onClick = { portableBackup.launch("motocare-portable-$suffix.zip") }, modifier = Modifier.fillMaxWidth()) { Text("Create portable backup") }
            OutlinedButton(
                enabled = !state.working,
                onClick = { restore.launch(arrayOf("application/zip", "application/json", "text/plain")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Restore backup") }
            Text("Records-only backup", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
            Text("JSON is smaller and compatible with older MotoCare versions, but it does not copy attachment files.")
            OutlinedButton(enabled = !state.working, onClick = { jsonBackup.launch("motocare-records-$suffix.json") }, modifier = Modifier.fillMaxWidth()) { Text("Create records-only JSON") }
            Text("CSV exports", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp))
            ExportButton("Expenses") { expenseCsv.launch("motocare-expenses-$suffix.csv") }
            ExportButton("Fuel") { fuelCsv.launch("motocare-fuel-$suffix.csv") }
            ExportButton("Service history") { serviceCsv.launch("motocare-services-$suffix.csv") }
            ExportButton("Odometer readings") { odometerCsv.launch("motocare-odometer-$suffix.csv") }
            if (state.working) CircularProgressIndicator(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            state.message?.let {
                Text(
                    it,
                    color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = if (state.isError) LiveRegionMode.Assertive else LiveRegionMode.Polite },
                )
            }
        }
    }
    state.preview?.let { preview -> AlertDialog(
        onDismissRequest = viewModel::dismissPreview,
        title = { Text("Replace all MotoCare data?") },
        text = {
            Text(
                "Exported ${preview.exportedAt}\n" +
                    "${preview.motorcycleCount} motorcycle(s) • ${preview.recordCount} records\n" +
                    if (preview.kind == com.motocare.app.backup.BackupKind.PORTABLE) {
                        "${preview.attachmentCount} attachment(s) included" +
                            if (preview.missingAttachmentCount > 0) " • ${preview.missingAttachmentCount} unavailable" else ""
                    } else {
                        "Records-only JSON: attachment files are not included"
                    } +
                    "\n\nCurrent on-device records will be replaced only after validation succeeds.",
            )
        },
        confirmButton = { TextButton(onClick = viewModel::restoreSelected) { Text("Restore backup") } },
        dismissButton = { TextButton(onClick = viewModel::dismissPreview) { Text("Cancel") } },
    ) }
}

@Composable
private fun ExportButton(label: String, onClick: () -> Unit) = OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text("Export $label") }
