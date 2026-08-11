package com.motocare.app.ui.onboarding

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.motocare.app.ui.components.MotoCareIconBadge
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel) {
    val restoreState by viewModel.restoreState.collectAsStateWithLifecycle()
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(viewModel::previewRestore) }
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MotoCareIconBadge(
            icon = Icons.Outlined.TwoWheeler,
            modifier = Modifier.padding(bottom = 20.dp),
            contentDescription = "Motorcycle maintenance",
        )
        Text("MotoCare", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text(
            "Your motorcycle’s story, from every kilometre to every service.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(28.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OnboardingBenefit(Icons.Outlined.Build, "Editable maintenance schedules")
                OnboardingBenefit(Icons.Outlined.Lock, "Private and stored on this device")
            }
        }
        Spacer(Modifier.height(24.dp))
        Button(enabled = !restoreState.working, onClick = viewModel::startEmpty, modifier = Modifier.fillMaxWidth()) {
            Text("Get started")
        }
        OutlinedButton(
            enabled = !restoreState.working,
            onClick = { restore.launch(arrayOf("application/zip", "application/json", "text/plain")) },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        ) { Text("Restore existing backup") }
        if (restoreState.working) CircularProgressIndicator(Modifier.padding(top = 12.dp))
        restoreState.message?.let {
            Text(
                it,
                color = if (restoreState.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "MotoCare starts empty. Add your motorcycle and records when you’re ready.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Optional local reminders can be enabled later in Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    restoreState.preview?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPreview,
            title = { Text("Restore MotoCare backup?") },
            text = {
                Text(
                    "${preview.motorcycleCount} motorcycle(s) • ${preview.recordCount} records\n" +
                        "Exported ${preview.exportedAt}\n" +
                        if (preview.kind == com.motocare.app.backup.BackupKind.PORTABLE) {
                            "${preview.attachmentCount} attachment(s) included" +
                                if (preview.missingAttachmentCount > 0) " • ${preview.missingAttachmentCount} unavailable" else ""
                        } else {
                            "Records-only JSON: attachment files are not included"
                        } +
                        "\n\nRestore this backup instead of starting empty?",
                )
            },
            confirmButton = { TextButton(enabled = !restoreState.working, onClick = viewModel::restoreSelected) { Text("Restore") } },
            dismissButton = { TextButton(enabled = !restoreState.working, onClick = viewModel::dismissPreview) { Text("Cancel") } },
        )
    }
}

@Composable
private fun OnboardingBenefit(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    androidx.compose.foundation.layout.Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Text(label, color = MaterialTheme.colorScheme.onSecondaryContainer, fontWeight = FontWeight.Medium)
    }
}
