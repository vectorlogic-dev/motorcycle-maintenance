package com.motocare.app.ui.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.motocare.app.ui.components.MotoCareLinkCard
import com.motocare.app.ui.components.MotoCarePageHeader

@Composable
fun RecordsHubScreen(
    contentPadding: PaddingValues,
    onCoverage: () -> Unit,
    onDocuments: () -> Unit,
    onProblems: () -> Unit,
    onBackup: () -> Unit,
    onReports: () -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(contentPadding),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { MotoCarePageHeader(title = "Records & tools", subtitle = "Everything important, organised in one place", icon = Icons.Outlined.Description) }
        item { MotoCareLinkCard("Free maintenance coverage", "Track the one-year or kilometre limit", Icons.Outlined.HealthAndSafety, onCoverage) }
        item { MotoCareLinkCard(
            "Registration & insurance",
            "Store dates, references, and reminders",
            Icons.Outlined.Description,
            onDocuments,
            accent = MaterialTheme.colorScheme.tertiary,
            accentContainer = MaterialTheme.colorScheme.tertiaryContainer,
        ) }
        item { MotoCareLinkCard(
            "Problems & symptoms",
            "Keep unresolved issues visible",
            Icons.Outlined.ReportProblem,
            onProblems,
            accent = MaterialTheme.colorScheme.error,
            accentContainer = MaterialTheme.colorScheme.errorContainer,
        ) }
        item { MotoCareLinkCard("Reports", "Explore monthly riding and ownership costs", Icons.Outlined.Assessment, onReports) }
        item { MotoCareLinkCard(
            "Backup & export",
            "Portable backup, records-only JSON, and CSV exports",
            Icons.Outlined.Backup,
            onBackup,
            accent = MaterialTheme.colorScheme.secondary,
            accentContainer = MaterialTheme.colorScheme.secondaryContainer,
        ) }
    }
}
