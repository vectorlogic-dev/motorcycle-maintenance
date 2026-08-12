package com.motocare.app.ui.problem

import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motocare.app.data.local.entity.ProblemLogEntity
import com.motocare.app.data.local.entity.ServiceRecordEntity
import com.motocare.app.ui.components.MotoCareEmptyState
import com.motocare.app.ui.components.MotoCareLoadingState
import com.motocare.app.ui.components.MotoCareNoMotorcycleState
import com.motocare.app.ui.components.MotoCareStatusPill
import com.motocare.app.ui.components.MotoCareDateField
import com.motocare.app.ui.components.MotoCareDeleteDialog
import com.motocare.app.ui.components.MotoCareRecordActions
import com.motocare.app.ui.theme.motoCareStatusColors
import com.motocare.app.util.asDisplayDate
import java.time.LocalDate

private val severities = listOf("LOW", "MEDIUM", "HIGH", "CRITICAL")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProblemScreen(
    onBack: () -> Unit,
    onManageMotorcycles: () -> Unit,
    startWithAdd: Boolean = false,
    viewModel: ProblemViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var startAddHandled by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ProblemLogEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<ProblemLogEntity?>(null) }
    var resolving by remember { mutableStateOf<ProblemLogEntity?>(null) }
    LaunchedEffect(startWithAdd, state.motorcycle?.id) {
        if (startWithAdd && !startAddHandled && state.motorcycle != null) {
            adding = true
            startAddHandled = true
        }
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Problems & symptoms") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } }) },
        floatingActionButton = { if (state.motorcycle != null) FloatingActionButton({ adding = true }) { Icon(Icons.Outlined.Add, "Log issue") } },
    ) { padding ->
        when {
            state.isLoading -> MotoCareLoadingState(Modifier.padding(padding))
            state.motorcycle == null -> MotoCareNoMotorcycleState(onManageMotorcycles, Modifier.padding(padding))
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(state.motorcycle?.name.orEmpty(), style = MaterialTheme.typography.titleLarge) }
            if (state.problems.isEmpty()) item {
                MotoCareEmptyState(
                    title = "No issues logged",
                    detail = "Problems you log here stay visible on the dashboard until resolved.",
                    icon = Icons.Outlined.ReportProblem,
                    actionLabel = "Log an issue",
                    onAction = { adding = true },
                )
            }
            items(state.problems, key = { it.id }) { problem ->
                Card(Modifier.fillMaxWidth().clickable { resolving = problem }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(problem.symptom, fontWeight = FontWeight.SemiBold)
                            val statusColors = MaterialTheme.motoCareStatusColors
                            MotoCareStatusPill(
                                if (problem.resolved) "RESOLVED" else problem.severity,
                                if (problem.resolved) statusColors.success else MaterialTheme.colorScheme.error,
                                if (problem.resolved) statusColors.successContainer else MaterialTheme.colorScheme.errorContainer,
                            )
                        }
                        Text(LocalDate.ofEpochDay(problem.dateEpochDay).asDisplayDate() + (problem.odometerKm?.let { " • $it km" } ?: ""))
                        if (problem.description.isNotBlank()) Text(problem.description)
                        if (problem.resolved && problem.resolution.isNotBlank()) Text("Resolution: ${problem.resolution}")
                        problem.serviceRecordId?.let { serviceId ->
                            state.services.firstOrNull { it.id == serviceId }?.let { service ->
                                Text(
                                    "Repair: ${LocalDate.ofEpochDay(service.serviceEpochDay).asDisplayDate()}" +
                                        service.dealerOrMechanic.takeIf(String::isNotBlank)?.let { " • $it" }.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        MotoCareRecordActions("issue", { editing = problem }, { deleteTarget = problem })
                    }
                }
            }
        }
        }
    }
    if (adding || editing != null) AddProblemDialog(
        existing = editing,
        currentKm = state.motorcycle?.currentOdometerKm ?: 0,
        onDismiss = { adding = false; editing = null },
    ) { input ->
        val existing = editing
        if (existing == null) viewModel.add(input) { adding = false } else viewModel.update(existing, input) { editing = null }
    }
    resolving?.let { problem ->
        ResolveDialog(
            problem = problem,
            services = state.services,
            onDismiss = { resolving = null },
            onResolve = { resolution, serviceId ->
                viewModel.resolve(problem, resolution, serviceId)
                resolving = null
            },
        )
    }
    deleteTarget?.let { problem ->
        MotoCareDeleteDialog(
            title = "Delete issue?",
            detail = "Delete \"${problem.symptom}\" and its stored media reference?",
            onConfirm = { viewModel.delete(problem); deleteTarget = null },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun AddProblemDialog(existing: ProblemLogEntity?, currentKm: Long, onDismiss: () -> Unit, onSave: (ProblemInput) -> Unit) {
    var date by remember(existing) { mutableStateOf(existing?.dateEpochDay?.let(LocalDate::ofEpochDay) ?: LocalDate.now()) }; var km by remember(existing) { mutableStateOf(existing?.odometerKm?.toString() ?: currentKm.toString()) }
    var severity by remember(existing) { mutableStateOf(existing?.severity ?: "MEDIUM") }; var symptom by remember(existing) { mutableStateOf(existing?.symptom.orEmpty()) }; var description by remember(existing) { mutableStateOf(existing?.description.orEmpty()) }; var media by remember(existing) { mutableStateOf(existing?.mediaUri) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }; media = uri.toString() }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "Log issue" else "Edit issue") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MotoCareDateField(date, { date = it }, label = "Issue date")
            OutlinedTextField(km, { km = it.filter(Char::isDigit) }, label = { Text("Odometer (km)") }, modifier = Modifier.fillMaxWidth())
            severities.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) { row.forEach { option -> AssistChip(onClick = { severity = option }, label = { Text(if (severity == option) "✓ ${option.lowercase()}" else option.lowercase()) }) } }
            }
            OutlinedTextField(symptom, { symptom = it }, label = { Text("Symptom") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = { picker.launch(arrayOf("image/*", "video/*")) }) { Text(if (media == null) "Attach photo or video" else "Media selected") }
            media?.let { uri ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, uri.toUri()).apply {
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    },
                                )
                            }
                        },
                    ) { Text("Open media") }
                    TextButton(onClick = { media = null }) { Text("Remove") }
                }
            }
        }
    }, confirmButton = {
        TextButton(
            enabled = symptom.isNotBlank() && (km.isBlank() || km.toLongOrNull() != null),
            onClick = { onSave(ProblemInput(date.toString(), km, severity, symptom, description, media)) },
        ) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun ResolveDialog(
    problem: ProblemLogEntity,
    services: List<ServiceRecordEntity>,
    onDismiss: () -> Unit,
    onResolve: (String, Long?) -> Unit,
) {
    var resolution by remember(problem.id) { mutableStateOf(problem.resolution) }
    var selectedServiceId by remember(problem.id) { mutableStateOf(problem.serviceRecordId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (problem.resolved) "Update ${problem.symptom}" else "Resolve ${problem.symptom}") },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    resolution,
                    { resolution = it },
                    label = { Text("Resolution") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Repair record (optional)", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Link the service that fixed this issue so the repair remains traceable.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilterChip(
                    selected = selectedServiceId == null,
                    onClick = { selectedServiceId = null },
                    label = { Text("No linked repair") },
                )
                services.forEach { service ->
                    val label = LocalDate.ofEpochDay(service.serviceEpochDay).asDisplayDate() +
                        service.dealerOrMechanic.takeIf(String::isNotBlank)?.let { " • $it" }.orEmpty()
                    FilterChip(
                        selected = selectedServiceId == service.id,
                        onClick = { selectedServiceId = service.id },
                        label = { Text(label) },
                    )
                }
                if (services.isEmpty()) {
                    Text("No service records are available yet.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = resolution.isNotBlank(), onClick = { onResolve(resolution, selectedServiceId) }) {
                Text(if (problem.resolved) "Save resolution" else "Mark resolved")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
