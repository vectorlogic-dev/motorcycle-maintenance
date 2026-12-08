package com.motocare.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.Wallet
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.ReportProblem
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.TwoWheeler
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motocare.app.data.local.entity.MotorcycleEntity
import com.motocare.app.ui.components.MotoCareLoadingState
import com.motocare.app.ui.components.MotoCarePageHeader
import com.motocare.app.ui.components.MotoCareSectionHeader
import com.motocare.app.util.asDisplayDate
import com.motocare.app.util.asPeso
import kotlin.math.max
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    contentPadding: PaddingValues,
    onAddOdometer: () -> Unit,
    onManageMotorcycles: () -> Unit,
    onMaintenance: () -> Unit,
    onAddService: () -> Unit,
    onAddFuel: () -> Unit,
    onAddExpense: () -> Unit,
    onLoan: () -> Unit,
    onIssues: () -> Unit,
    onFuelHistory: () -> Unit,
    onReports: () -> Unit,
    onDocuments: () -> Unit,
    onProblemHistory: () -> Unit,
    onParkingCatchUp: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val parkingDefault by viewModel.defaultParkingCentavos.collectAsStateWithLifecycle()
    val staleOdometerDays by viewModel.staleOdometerDays.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showParkingConfirmation by remember { mutableStateOf(false) }
    var parkingSaving by remember { mutableStateOf(false) }
    if (state.isLoading) {
        MotoCareLoadingState(Modifier.padding(contentPadding))
        return
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        MotoCarePageHeader(title = "MotoCare", icon = Icons.Outlined.TwoWheeler)
        val selected = state.selected
        if (selected == null) {
            EmptyDashboard(onManageMotorcycles)
            return@Column
        }
        MotorcycleSelector(state.motorcycles, selected, viewModel::selectMotorcycle)
        Text("${selected.manufacturer} ${selected.model} ${selected.variant}", style = MaterialTheme.typography.titleMedium)
        Text(
            "${"%,d".format(selected.currentOdometerKm)} km • " +
                (state.latestOdometerDate?.let { "Recorded ${it.asDisplayDate()}" } ?: "Reading date unavailable"),
            style = MaterialTheme.typography.bodyMedium,
        )
        val today = LocalDate.now()
        val odometerDate = state.latestOdometerDate
        if (odometerDate == null || ChronoUnit.DAYS.between(odometerDate, today) >= staleOdometerDays) {
            TextButton(onClick = onAddOdometer) { Text("Update odometer") }
        }
        val alerts = buildList {
            if (state.overdueCount > 0) {
                val label = if (state.overdueCount == 1) "1 overdue maintenance item" else "${state.overdueCount} overdue maintenance items"
                add(label to onMaintenance)
            }
            listOf("Registration" to state.registration?.expiryEpochDay, "Insurance" to state.insurance?.expiryEpochDay)
                .forEach { (name, expiry) ->
                    expiry?.let { LocalDate.ofEpochDay(it) }?.let { date ->
                        val days = ChronoUnit.DAYS.between(today, date)
                        if (days <= 30) add("$name ${if (days < 0) "expired" else "expires"} ${date.asDisplayDate()}" to onDocuments)
                    }
                }
            state.unresolvedProblems.filter { it.severity in setOf("HIGH", "CRITICAL") }.let { issues ->
                val issue = issues.firstOrNull()
                if (issue != null) {
                    val title = if (issues.size == 1) issue.symptom else "${issues.size} high-priority issues logged"
                    add(title to onProblemHistory)
                }
            }
        }
        if (alerts.isNotEmpty()) {
            MotoCareSectionHeader("Needs attention")
            alerts.forEach { (label, action) -> DashboardMetric(label, "View details", Icons.Outlined.ReportProblem, action) }
        }
        val latestFuel = state.fuel.segments.lastOrNull()
        val gapAfterResult = state.latestFuelGapEnd?.let { latestFuel == null || it >= latestFuel.toEpochDay } == true
        DashboardMetric(
            label = "Fuel economy",
            title = latestFuel?.let { "%.1f km/L".format(it.kilometresPerLitre) } ?: "Fuel economy",
            detail = when {
                latestFuel != null -> "Last full-tank result • ${LocalDate.ofEpochDay(latestFuel.toEpochDay).asDisplayDate()}" +
                    (state.fuel.averageKmPerLitre?.let { "\nOverall average ${"%.1f km/L".format(it)}" } ?: "") +
                    if (gapAfterResult) "\nMissing fill-ups since this result" else ""
                gapAfterResult -> "Log two full tanks after the last gap to calculate economy."
                else -> "Log two full tanks to calculate economy."
            },
            icon = Icons.Outlined.LocalGasStation,
            onClick = onFuelHistory,
        )
        val next = state.nextSchedule
        DashboardMetric(
            label = "Next maintenance",
            title = next?.schedule?.name ?: "Next maintenance",
            detail = next?.let { "${it.assessment.status.name.replace('_', ' ')} • ${remainingText(it)}" }
                ?: "Set a service interval to see what’s due.",
            icon = Icons.Outlined.Build,
            onClick = onMaintenance,
        )
        DashboardMetric(
            label = "Recorded spending this month",
            title = state.monthRunningCentavos.asPeso(),
            detail = "Fuel ${state.monthFuelCentavos.asPeso()} • Parking ${state.monthParkingCentavos.asPeso()}" +
                (state.monthParkingEstimateCentavos?.let { "\nParking estimate ${it.asPeso()} (separate)" } ?: ""),
            icon = Icons.Outlined.Wallet,
            onClick = onReports,
        )
        var showAllActions by remember { mutableStateOf(false) }
        val quickLogActions = listOf(
            QuickLogAction(
                label = "Odometer",
                icon = Icons.Outlined.Speed,
                onClick = onAddOdometer,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            QuickLogAction(
                label = "Fuel",
                icon = Icons.Outlined.LocalGasStation,
                onClick = onAddFuel,
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            ),
            QuickLogAction(
                label = "Service",
                icon = Icons.Outlined.Build,
                onClick = onAddService,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ),
            QuickLogAction(
                label = "Parking",
                icon = Icons.Outlined.LocalParking,
                onClick = { showParkingConfirmation = true },
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                detail = parkingDefault.asPeso(),
            ),
        )
        val useSingleColumnActions = LocalDensity.current.fontScale >= 1.5f
        MotoCareSectionHeader("Quick log")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (useSingleColumnActions) {
                quickLogActions.forEach { action ->
                    QuickLogCard(
                        label = action.label,
                        detail = action.detail,
                        icon = action.icon,
                        onClick = action.onClick,
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = action.containerColor,
                        contentColor = action.contentColor,
                    )
                }
            } else {
                quickLogActions.chunked(2).forEach { actions ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        actions.forEach { action ->
                            QuickLogCard(
                                label = action.label,
                                detail = action.detail,
                                icon = action.icon,
                                onClick = action.onClick,
                                modifier = Modifier.weight(1f),
                                containerColor = action.containerColor,
                                contentColor = action.contentColor,
                            )
                        }
                    }
                }
            }
            OutlinedButton(onClick = { showAllActions = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text("All actions", Modifier.padding(start = 8.dp))
            }
        }
        if (showAllActions) {
            ModalBottomSheet(onDismissRequest = { showAllActions = false }) {
                AllActionsSheet(
                    onAction = {
                        showAllActions = false
                        it()
                    },
                    onAddOdometer = onAddOdometer,
                    onAddFuel = onAddFuel,
                    onAddService = onAddService,
                    onAddExpense = onAddExpense,
                    parkingAmount = parkingDefault.asPeso(),
                    onAddParking = { showParkingConfirmation = true },
                    onIssues = onIssues,
                    onMaintenance = onMaintenance,
                    onLoan = onLoan,
                )
            }
        }
        TextButton(onClick = onParkingCatchUp) { Text("Catch up on parking") }
        if (state.coverage != null || state.loan != null || state.registration != null ||
            state.insurance != null || state.unresolvedProblems.isNotEmpty()
        ) {
            MotoCareSectionHeader("Coverage & ownership")
        }
        state.coverage?.let {
            InfoCard("Free maintenance coverage", "${max(0, it.remainingDays)} days or ${"%,d".format(max(0, it.remainingKm))} km remaining — whichever comes first")
        }
        state.loan?.let {
            InfoCard(
                "Financing",
                "${it.remainingPayments} payments remaining" + (it.nextPaymentDate?.let { date -> " • next ${date.asDisplayDate()}" } ?: "") +
                    "\nPaid ${it.totalPaidCentavos.asPeso()} • rebates ${it.rebatesEarnedCentavos.asPeso()}",
            )
        }
        state.registration?.expiryEpochDay?.let { InfoCard("Registration", "Expires ${LocalDate.ofEpochDay(it).asDisplayDate()}") }
        state.insurance?.expiryEpochDay?.let { InfoCard("Insurance", "Expires ${LocalDate.ofEpochDay(it).asDisplayDate()}") }
        if (state.unresolvedProblems.isNotEmpty()) {
            InfoCard("Unresolved issues", state.unresolvedProblems.joinToString("\n") { "• ${it.symptom} (${it.severity.lowercase()})" })
        }
        Spacer(Modifier.height(8.dp))
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(contentPadding).padding(16.dp),
        )
    }
    if (showParkingConfirmation) {
        AlertDialog(
            onDismissRequest = { if (!parkingSaving) showParkingConfirmation = false },
            title = { Text("Add today’s parking?") },
            text = {
                Text(
                    "${state.selected?.name.orEmpty()} • ${LocalDate.now().asDisplayDate()}\n" +
                        "Amount ${parkingDefault.asPeso()}",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !parkingSaving,
                    onClick = {
                        parkingSaving = true
                        viewModel.addParking { result ->
                            parkingSaving = false
                            result.onSuccess { expenseId ->
                                showParkingConfirmation = false
                                scope.launch {
                                    val snackbarResult = snackbarHostState.showSnackbar(
                                        message = "Parking added • ${parkingDefault.asPeso()}",
                                        actionLabel = "Undo",
                                    )
                                    if (snackbarResult == SnackbarResult.ActionPerformed) viewModel.undoParking(expenseId)
                                }
                            }.onFailure { error ->
                                scope.launch { snackbarHostState.showSnackbar(error.message ?: "Could not add parking.") }
                            }
                        }
                    },
                ) { Text(if (parkingSaving) "Adding…" else "Add parking") }
            },
            dismissButton = {
                TextButton(enabled = !parkingSaving, onClick = {
                    showParkingConfirmation = false
                    onParkingCatchUp()
                }) { Text("Catch up") }
            },
        )
    }
}

@Composable
private fun MotorcycleSelector(
    motorcycles: List<MotorcycleEntity>,
    selected: MotorcycleEntity,
    onSelect: (Long) -> Unit,
) {
    if (motorcycles.size <= 1) {
        Text(selected.name, style = MaterialTheme.typography.titleLarge)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text("MOTORCYCLE", style = MaterialTheme.typography.labelSmall)
                Text(selected.name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            }
            Icon(Icons.Outlined.ExpandMore, contentDescription = null)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth(0.9f),
        ) {
            motorcycles.forEach { motorcycle ->
                val detail = listOf(motorcycle.manufacturer, motorcycle.model, motorcycle.variant)
                    .filter(String::isNotBlank)
                    .joinToString(" ")
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(motorcycle.name, style = MaterialTheme.typography.titleMedium)
                            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(motorcycle.id)
                    },
                    leadingIcon = if (motorcycle.id == selected.id) {
                        { Icon(Icons.Outlined.Check, contentDescription = "Selected") }
                    } else null,
                )
            }
        }
    }
}

private data class QuickLogAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val containerColor: Color,
    val contentColor: Color,
    val detail: String? = null,
)

@Composable
private fun EmptyDashboard(onManageMotorcycles: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, tonalElevation = 2.dp) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("No motorcycle yet", style = MaterialTheme.typography.titleLarge)
            Text("Add a profile to start tracking mileage and maintenance.")
            Button(onClick = onManageMotorcycles) { Text("Add motorcycle") }
        }
    }
}

@Composable
private fun QuickLogCard(
    label: String,
    detail: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color,
    contentColor: Color,
) {
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 76.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = contentColor.copy(alpha = 0.12f),
                contentColor = contentColor,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(7.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                detail?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = contentColor.copy(alpha = 0.8f), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun AllActionsSheet(
    onAction: (() -> Unit) -> Unit,
    onAddOdometer: () -> Unit,
    onAddFuel: () -> Unit,
    onAddService: () -> Unit,
    onAddExpense: () -> Unit,
    parkingAmount: String,
    onAddParking: () -> Unit,
    onIssues: () -> Unit,
    onMaintenance: () -> Unit,
    onLoan: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("All actions", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Log a record or manage your motorcycle.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Text("Log a record", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        SheetAction("Odometer", "Add a mileage reading", Icons.Outlined.Speed) { onAction(onAddOdometer) }
        SheetAction("Fuel", "Record a fill-up", Icons.Outlined.LocalGasStation) { onAction(onAddFuel) }
        SheetAction("Service", "Add completed maintenance work", Icons.Outlined.Build) { onAction(onAddService) }
        SheetAction("Expense", "Record an ownership cost", Icons.Outlined.Payments) { onAction(onAddExpense) }
        SheetAction("Parking", "Add today’s parking • $parkingAmount", Icons.Outlined.LocalParking) { onAction(onAddParking) }
        SheetAction("Issue", "Report a problem or symptom", Icons.Outlined.ReportProblem) { onAction(onIssues) }
        Text(
            "Manage",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp),
        )
        SheetAction("Maintenance schedules", "Review service intervals", Icons.AutoMirrored.Outlined.ReceiptLong) { onAction(onMaintenance) }
        SheetAction("Financing", "Review loan and payments", Icons.Outlined.Payments) { onAction(onLoan) }
    }
}

@Composable
private fun SheetAction(label: String, detail: String, icon: ImageVector, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DashboardMetric(title: String, detail: String, icon: ImageVector, onClick: () -> Unit, label: String? = null) {
    val colors = MaterialTheme.colorScheme
    val container = when (icon) {
        Icons.Outlined.ReportProblem -> colors.errorContainer
        Icons.Outlined.LocalGasStation -> colors.tertiaryContainer
        Icons.Outlined.Build -> colors.secondaryContainer
        else -> colors.primaryContainer
    }
    val content = when (icon) {
        Icons.Outlined.ReportProblem -> colors.onErrorContainer
        Icons.Outlined.LocalGasStation -> colors.onTertiaryContainer
        Icons.Outlined.Build -> colors.onSecondaryContainer
        else -> colors.onPrimaryContainer
    }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = container, contentColor = content)) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (label != null && label != title) Text(label, style = MaterialTheme.typography.labelMedium)
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, detail: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun remainingText(row: ScheduleRow): String = listOfNotNull(
    row.assessment.remainingKm?.let { if (it < 0) "${"%,d".format(-it)} km overdue" else "${"%,d".format(it)} km left" },
    row.assessment.remainingDays?.let { if (it < 0) "${-it} days overdue" else "$it days left" },
).joinToString(" or ").ifEmpty { "Interval not set" }
