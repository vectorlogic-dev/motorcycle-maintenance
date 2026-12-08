package com.motocare.app.ui.fuel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.motocare.app.util.asDisplayDate
import com.motocare.app.util.asPeso
import com.motocare.app.util.toCentavosOrNull
import com.motocare.app.ui.components.MotoCareEmptyState
import com.motocare.app.ui.components.MotoCareLoadingState
import com.motocare.app.ui.components.MotoCareNoMotorcycleState
import com.motocare.app.ui.components.MotoCareSummaryCard
import com.motocare.app.ui.components.MotoCareDateField
import com.motocare.app.ui.components.MotoCareDeleteDialog
import com.motocare.app.ui.components.MotoCareRecordActions
import com.motocare.app.ui.components.RecordSaveMessage
import com.motocare.app.data.local.entity.FuelEntryEntity
import com.motocare.app.data.local.entity.FuelHistoryGapEntity
import com.motocare.app.domain.model.FuelEntryEconomy
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelScreen(
    onBack: () -> Unit,
    onManageMotorcycles: () -> Unit,
    startWithAdd: Boolean = false,
    viewModel: FuelViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveState by viewModel.recordSave.uiState.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var startAddHandled by remember { mutableStateOf(false) }
    var showTrends by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FuelEntryEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<FuelEntryEntity?>(null) }
    var markGap by rememberSaveable { mutableStateOf(false) }
    var removeGap by remember { mutableStateOf<FuelHistoryGapEntity?>(null) }
    LaunchedEffect(startWithAdd, state.motorcycle?.id) {
        if (startWithAdd && !startAddHandled && state.motorcycle != null) {
            showAdd = true
            startAddHandled = true
        }
    }
    Scaffold(
        topBar = { TopAppBar(title = { Text("Fuel") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } }) },
        floatingActionButton = { if (state.motorcycle != null) FloatingActionButton({ showAdd = true }) { Icon(Icons.Outlined.Add, "Add fuel") } },
    ) { padding ->
        when {
            state.isLoading -> MotoCareLoadingState(Modifier.padding(padding))
            state.motorcycle == null -> MotoCareNoMotorcycleState(onManageMotorcycles, Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(state.motorcycle?.name.orEmpty(), style = MaterialTheme.typography.titleLarge)
                    val best = state.summary.bestKmPerLitre?.let { "${"%.1f".format(it)}" } ?: "—"
                    val worst = state.summary.worstKmPerLitre?.let { "${"%.1f".format(it)}" } ?: "—"
                    MotoCareSummaryCard(
                        label = "Average economy",
                        value = state.summary.averageKmPerLitre?.let { "%.1f km/L".format(it) } ?: "No economy yet",
                        detail = "This month ${(state.summary.monthlySpendingCentavos[YearMonth.now().toString()] ?: 0).asPeso()}" +
                            (if (state.summary.averageKmPerLitre != null) " • Best $best • Worst $worst km/L" else "\nLog two full tanks with distance between them.") +
                            (if (state.gaps.isNotEmpty()) "\nIntervals crossing marked gaps are excluded." else "") +
                            (state.summary.fuelCostPerKmCentavos?.let { "\nFuel cost ${(it.toLong()).asPeso()}/km" } ?: ""),
                        icon = Icons.Outlined.LocalGasStation,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                item {
                    TextButton(onClick = { markGap = true }) { Text("Mark missing fill-ups") }
                }
                items(state.gaps, key = { "gap-${it.id}" }) { gap ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Missing fill-ups", style = MaterialTheme.typography.titleSmall)
                            Text("${LocalDate.ofEpochDay(gap.startEpochDay).asDisplayDate()} – ${LocalDate.ofEpochDay(gap.endEpochDay).asDisplayDate()}")
                            TextButton(onClick = { removeGap = gap }) { Text("Remove gap") }
                        }
                    }
                }
                if (state.entries.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(onClick = { showTrends = !showTrends }) {
                            Text(if (showTrends) "Hide fuel trends" else "Show fuel trends")
                        }
                        if (showTrends) {
                            val months = (5 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) }
                            FuelTrendChart(
                                title = "Six-month fuel economy",
                                months = months,
                                values = months.map { state.summary.monthlyEconomyKmPerLitre[it.toString()] },
                                valueLabel = { "%.1f km/L".format(it) },
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                            FuelTrendChart(
                                title = "Six-month fuel spending",
                                months = months,
                                values = months.map { (state.summary.monthlySpendingCentavos[it.toString()] ?: 0L).toDouble() },
                                valueLabel = { it.toLong().asPeso() },
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                if (state.entries.isEmpty()) item {
                    MotoCareEmptyState(
                        title = "No fuel entries yet",
                        detail = "Economy is calculated between valid full-tank entries.",
                        icon = Icons.Outlined.LocalGasStation,
                        actionLabel = "Add fuel",
                        onAction = { showAdd = true },
                    )
                } else item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Fuel history", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Your running average uses completed full-tank intervals. Partial fills count when the next full tank closes the interval.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(state.entries, key = { it.id }) { entry ->
                    FuelEntryCard(
                        entry = entry,
                        economy = state.summary.economyByEntryId[entry.id],
                        onEdit = { editing = entry },
                        onDelete = { deleteTarget = entry },
                    )
                }
            }
        }
    }
    if (showAdd || editing != null) AddFuelDialog(
        existing = editing,
        currentKm = state.motorcycle?.currentOdometerKm ?: 0,
        defaultPrice = state.defaultPriceCentavos / 100.0,
        isSaving = saveState.isSaving,
        onDismiss = { if (!saveState.isSaving) { showAdd = false; editing = null } },
        onSave = { input ->
            val existing = editing
            if (existing == null) viewModel.add(input) { showAdd = false } else viewModel.update(existing, input) { editing = null }
        },
    )
    if (markGap && state.motorcycle != null) key(state.motorcycle?.id) {
        FuelGapDialog(
            saving = saveState.isSaving,
            onDismiss = { markGap = false },
            onSave = { start, end -> viewModel.addGap(start, end) { markGap = false } },
        )
    }
    RecordSaveMessage(saveState, viewModel.recordSave::dismissMessage, viewModel.recordSave::confirmCorrection)
    removeGap?.let { gap ->
        MotoCareDeleteDialog(
            title = "Remove fuel history gap?",
            detail = "Remove this marker once the missing fill-ups have been recorded. Fuel economy will be recalculated.",
            onConfirm = { viewModel.deleteGap(gap); removeGap = null },
            onDismiss = { removeGap = null },
        )
    }
    deleteTarget?.let { entry ->
        MotoCareDeleteDialog(
            title = "Delete fuel entry?",
            detail = "Delete the ${"%.2f".format(entry.litres)} L fuel entry from ${LocalDate.ofEpochDay(entry.dateEpochDay).asDisplayDate()}? Fuel economy and odometer history will be recalculated.",
            onConfirm = { viewModel.delete(entry); deleteTarget = null },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun FuelGapDialog(saving: Boolean, onDismiss: () -> Unit, onSave: (LocalDate, LocalDate) -> Unit) {
    val today = LocalDate.now()
    var start by remember { mutableStateOf(today.minusMonths(1)) }
    var end by remember { mutableStateOf(today.minusDays(1)) }
    val valid = start <= end && end <= today
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Mark missing fill-ups") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose the dates when fuel records are missing. The next full tank after this gap starts a fresh calculation.")
                MotoCareDateField(start, { start = it }, label = "First missing date")
                MotoCareDateField(end, { end = it }, label = "Last missing date")
                if (!valid) Text("Choose an ordered date range ending today or earlier.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = valid && !saving, onClick = { onSave(start, end) }) { Text("Save gap") } },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun FuelEntryCard(
    entry: FuelEntryEntity,
    economy: FuelEntryEconomy?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val interval = economy?.interval
    val average = economy?.runningAverageKmPerLitre
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "${"%.2f".format(entry.litres)} L • ${if (entry.fullTank) "Full tank" else "Partial fill"}",
                fontWeight = FontWeight.SemiBold,
            )
            Text("${"%,d".format(entry.odometerKm)} km • ${LocalDate.ofEpochDay(entry.dateEpochDay).asDisplayDate()}")
            if (entry.station.isNotBlank()) Text(entry.station)
            if (interval != null) {
                Text(
                    "Tank economy ${"%.1f km/L".format(interval.kilometresPerLitre)}",
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "Since ${LocalDate.ofEpochDay(interval.fromEpochDay).asDisplayDate()} • " +
                        "${"%,d".format(interval.toOdometerKm - interval.fromOdometerKm)} km • " +
                        "${"%.2f".format(interval.litres)} L • ${interval.costPerKmCentavos.toLong().asPeso()}/km",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    if (entry.fullTank) "No valid full-tank interval ends here" else "Partial fills count toward the next full-tank interval",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                average?.let { "Average so far ${"%.1f km/L".format(it)}" } ?: "Average unavailable yet",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(entry.totalCostCentavos.asPeso(), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                MotoCareRecordActions("fuel entry", onEdit, onDelete)
            }
        }
    }
}

@Composable
private fun FuelTrendChart(
    title: String,
    months: List<YearMonth>,
    values: List<Double?>,
    valueLabel: (Double) -> String,
    color: Color,
) {
    val maxValue = values.filterNotNull().maxOrNull()?.coerceAtLeast(0.01) ?: 0.0
    val description = months.indices.joinToString(", ") { index ->
        "${months[index].format(DateTimeFormatter.ofPattern("MMM yyyy"))}: ${values[index]?.let(valueLabel) ?: "no calculation"}"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (maxValue == 0.0) {
                Text("No calculated data in this period", modifier = Modifier.semantics { contentDescription = "$title. $description" })
            } else {
                Canvas(Modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = "$title. $description" }) {
                    val slotWidth = size.width / values.size.coerceAtLeast(1)
                    val barWidth = slotWidth * 0.55f
                    values.forEachIndexed { index, value ->
                        if (value == null || value <= 0) return@forEachIndexed
                        val barHeight = size.height * (value / maxValue).toFloat()
                        drawRect(
                            color = color,
                            topLeft = Offset(index * slotWidth + (slotWidth - barWidth) / 2, size.height - barHeight),
                            size = Size(barWidth, barHeight),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    months.forEach { Text(it.format(DateTimeFormatter.ofPattern("MMM")), style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
    }
}

@Composable
internal fun AddFuelDialog(
    existing: FuelEntryEntity?,
    currentKm: Long,
    defaultPrice: Double,
    onDismiss: () -> Unit,
    isSaving: Boolean = false,
    onSave: (FuelInput) -> Unit,
) {
    var date by remember(existing) { mutableStateOf(existing?.dateEpochDay?.let(LocalDate::ofEpochDay) ?: LocalDate.now()) }
    var km by remember(existing) { mutableStateOf(existing?.odometerKm?.toString() ?: currentKm.toString()) }
    var litres by remember(existing) {
        mutableStateOf(existing?.litres?.takeIf(Double::isFinite)?.toBigDecimal()?.toPlainString().orEmpty())
    }
    var price by remember(existing) { mutableStateOf("%.2f".format(Locale.ROOT, existing?.pricePerLitreCentavos?.div(100.0) ?: defaultPrice)) }
    var full by remember(existing) { mutableStateOf(existing?.fullTank) }
    var station by remember(existing) { mutableStateOf(existing?.station.orEmpty()) }
    var notes by remember(existing) { mutableStateOf(existing?.notes.orEmpty()) }
    val validLitres = litres.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val validPrice = price.toCentavosOrNull()?.takeIf { it > 0 }
    val totalCentavos = if (validLitres != null && validPrice != null) (validLitres * validPrice).toLong() else 0L
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add fuel" else "Edit fuel") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MotoCareDateField(date, { date = it }, label = "Fuel date")
                OutlinedTextField(km, { km = it.filter(Char::isDigit) }, label = { Text("Odometer (km)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(litres, { litres = decimalOnly(it) }, label = { Text("Litres") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(price, { price = decimalOnly(it) }, label = { Text("Price per litre (PHP)") }, modifier = Modifier.fillMaxWidth())
                Text("Total: ${totalCentavos.asPeso()}", fontWeight = FontWeight.SemiBold)
                Column(Modifier.selectableGroup()) {
                    Text("Tank level after refuelling", style = MaterialTheme.typography.titleSmall)
                    TankLevelOption("Filled to full", full == true) { full = true }
                    TankLevelOption("Partial fill", full == false) { full = false }
                    Text(
                        "Choose ‘Filled to full’ for any top-up that ends with a full tank. Partial fills count toward the next full-tank interval.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(station, { station = it }, label = { Text("Fuel station") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving && full != null && km.toLongOrNull() != null && validLitres != null && validPrice != null,
                onClick = { full?.let { onSave(FuelInput(date.toString(), km, litres, price, it, station, notes)) } },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") } },
    )
}

@Composable
private fun TankLevelOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label)
    }
}

private fun decimalOnly(value: String): String = value.filter { it.isDigit() || it == '.' }
