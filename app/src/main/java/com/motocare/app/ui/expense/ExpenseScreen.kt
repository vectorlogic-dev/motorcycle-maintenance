package com.motocare.app.ui.expense

import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.Wallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.motocare.app.data.local.entity.ExpenseEntity
import com.motocare.app.data.local.entity.ParkingEstimateEntity
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

private val expenseCategories = listOf("FUEL", "PARKING", "MAINTENANCE", "REPAIRS", "REGISTRATION", "INSURANCE", "ACCESSORIES", "LOAN_PAYMENT", "FINES", "OTHER")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseScreen(
    onBack: () -> Unit,
    onManageMotorcycles: () -> Unit,
    startWithAdd: Boolean = false,
    startWithCatchUp: Boolean = false,
    viewModel: ExpenseViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val catchUpSaving by viewModel.catchUpSave.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var catchUp by rememberSaveable { mutableStateOf(startWithCatchUp) }
    var removeEstimate by remember { mutableStateOf<ParkingEstimateEntity?>(null) }
    val existingParkingDates = remember(state.expenses) {
        state.expenses.filter { it.category == "PARKING" }.map { LocalDate.ofEpochDay(it.dateEpochDay) }.toSet()
    }
    var showAdd by remember { mutableStateOf(false) }
    var startAddHandled by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ExpenseEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<ExpenseEntity?>(null) }
    var showParkingDefault by remember { mutableStateOf(false) }
    LaunchedEffect(startWithAdd, state.motorcycle?.id) {
        if (startWithAdd && !startAddHandled && state.motorcycle != null) {
            showAdd = true
            startAddHandled = true
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { TopAppBar(title = { Text("Expenses") }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") } }) },
        floatingActionButton = { if (state.motorcycle != null) FloatingActionButton({ showAdd = true }) { Icon(Icons.Outlined.Add, "Add expense") } },
    ) { padding ->
        when {
            state.isLoading -> MotoCareLoadingState(Modifier.padding(padding))
            state.motorcycle == null -> MotoCareNoMotorcycleState(onManageMotorcycles, Modifier.padding(padding))
            else -> LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(state.motorcycle?.name.orEmpty(), style = MaterialTheme.typography.titleLarge)
                MotoCareSummaryCard(
                    label = "Spent this month",
                    value = state.monthTotalCentavos.asPeso(),
                    detail = "Today ${state.todayTotalCentavos.asPeso()} • This year ${state.yearTotalCentavos.asPeso()}",
                    icon = Icons.Outlined.Wallet,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                AssistChip(
                    onClick = viewModel::addParking,
                    label = { Text("Add today’s parking • ${state.defaultParkingCentavos.asPeso()}") },
                    leadingIcon = { Icon(Icons.Outlined.LocalParking, contentDescription = null) },
                )
                TextButton(onClick = { showParkingDefault = true }) { Text("Change parking default") }
                TextButton(onClick = { catchUp = true }) { Text("Catch up on parking") }
            }
            items(state.parkingEstimates, key = { "estimate-${it.monthEpochDay}" }) { estimate ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Parking estimate • ${LocalDate.ofEpochDay(estimate.monthEpochDay).format(DateTimeFormatter.ofPattern("MMMM yyyy"))}")
                        Text("${estimate.days} days • ${estimate.totalCentavos.asPeso()}")
                        TextButton(onClick = { removeEstimate = estimate }) { Text("Remove estimate") }
                    }
                }
            }
            if (state.expenses.isEmpty()) item {
                MotoCareEmptyState(
                    title = "No expenses yet",
                    detail = "Use the parking shortcut or add a cost to start your ownership total.",
                    icon = Icons.Outlined.Wallet,
                    actionLabel = "Add expense",
                    onAction = { showAdd = true },
                )
            }
            items(state.expenses, key = { it.id }) { expense ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(expense.category.replace('_', ' '), fontWeight = FontWeight.SemiBold)
                            Text(LocalDate.ofEpochDay(expense.dateEpochDay).asDisplayDate())
                            if (expense.description.isNotBlank()) Text(expense.description)
                        }
                        Column {
                            Text(expense.amountCentavos.asPeso(), color = MaterialTheme.colorScheme.primary)
                            MotoCareRecordActions("expense", { editing = expense }, { deleteTarget = expense })
                        }
                    }
                }
            }
        }
        }
    }
    state.motorcycle?.takeIf { catchUp }?.let { bike -> key(bike.id) {
        ParkingCatchUpDialog(
            bike.name, state.defaultParkingCentavos, existingParkingDates, state.parkingEstimates, catchUpSaving.isSaving,
            onDismiss = { catchUp = false },
            onBatch = { dates, rate, makeDefault ->
                viewModel.saveParkingBatch(dates, rate, makeDefault) { batch, defaultSaved ->
                    catchUp = false
                    scope.launch {
                        val skipped = if (batch.skippedCount > 0) " • ${batch.skippedCount} skipped" else ""
                        val defaultError = if (!defaultSaved) " • Default unchanged" else ""
                        val result = snackbar.showSnackbar(
                            "Saved ${batch.expenseIds.size} parking entries$skipped$defaultError",
                            actionLabel = "Undo".takeIf { batch.expenseIds.isNotEmpty() },
                        )
                        if (result == SnackbarResult.ActionPerformed) viewModel.undoParkingBatch(batch)
                    }
                }
            },
            onEstimate = { month, days, rate -> viewModel.saveEstimate(month, days, rate) { catchUp = false } },
        )
    } }
    RecordSaveMessage(catchUpSaving, viewModel.catchUpSave::dismissMessage, viewModel.catchUpSave::confirmCorrection)
    removeEstimate?.let { estimate ->
        MotoCareDeleteDialog(
            title = "Remove parking estimate?",
            detail = "Remove the ${estimate.totalCentavos.asPeso()} estimate for this month?",
            onConfirm = { viewModel.deleteEstimate(estimate); removeEstimate = null },
            onDismiss = { removeEstimate = null },
        )
    }
    if (showAdd || editing != null) AddExpenseDialog(
        existing = editing,
        onDismiss = { showAdd = false; editing = null },
        onSave = { input ->
            val existing = editing
            if (existing == null) viewModel.add(input) { showAdd = false } else viewModel.update(existing, input) { editing = null }
        },
    )
    if (showParkingDefault) ParkingDefaultDialog(
        current = state.defaultParkingCentavos,
        onDismiss = { showParkingDefault = false },
        onSave = { viewModel.setParkingDefault(it); showParkingDefault = false },
    )
    deleteTarget?.let { expense ->
        MotoCareDeleteDialog(
            title = "Delete expense?",
            detail = "Delete this ${expense.category.lowercase().replace('_', ' ')} expense of ${expense.amountCentavos.asPeso()}?",
            onConfirm = { viewModel.delete(expense); deleteTarget = null },
            onDismiss = { deleteTarget = null },
        )
    }
}

@Composable
private fun ParkingDefaultDialog(current: Long, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var amount by remember(current) { mutableStateOf("%.2f".format(current / 100.0)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Default parking amount") },
        text = { OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount (PHP)") }) },
        confirmButton = { TextButton(enabled = amount.toCentavosOrNull() != null, onClick = { onSave(amount) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddExpenseDialog(existing: ExpenseEntity?, onDismiss: () -> Unit, onSave: (ExpenseInput) -> Unit) {
    var date by remember(existing) { mutableStateOf(existing?.dateEpochDay?.let(LocalDate::ofEpochDay) ?: LocalDate.now()) }
    var category by remember(existing) { mutableStateOf(existing?.category ?: "OTHER") }
    var amount by remember(existing) { mutableStateOf(existing?.amountCentavos?.let { "%.2f".format(it / 100.0) }.orEmpty()) }
    var km by remember(existing) { mutableStateOf(existing?.odometerKm?.toString().orEmpty()) }
    var description by remember(existing) { mutableStateOf(existing?.description.orEmpty()) }
    var receipt by remember(existing) { mutableStateOf(existing?.receiptUri) }
    var payment by remember(existing) { mutableStateOf(existing?.paymentMethod.orEmpty()) }
    var vendor by remember(existing) { mutableStateOf(existing?.vendor.orEmpty()) }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            receipt = uri.toString()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add expense" else "Edit expense") },
        text = {
            Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MotoCareDateField(date, { date = it }, label = "Expense date")
                Text("Category", fontWeight = FontWeight.SemiBold)
                expenseCategories.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { option -> AssistChip(onClick = { category = option }, label = { Text(if (category == option) "✓ ${option.lowercase()}" else option.lowercase()) }) }
                    }
                }
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount (PHP)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(km, { km = it.filter(Char::isDigit) }, label = { Text("Odometer (optional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(payment, { payment = it }, label = { Text("Payment method") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(vendor, { vendor = it }, label = { Text("Vendor") }, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text(if (receipt == null) "Attach receipt photo" else "Receipt selected") }
                receipt?.let { uri ->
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
                        ) { Text("Open receipt") }
                        TextButton(onClick = { receipt = null }) { Text("Remove") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount.toCentavosOrNull()?.let { it > 0 } == true &&
                    (km.isBlank() || km.toLongOrNull() != null),
                onClick = { onSave(ExpenseInput(date.toString(), category, amount, km, description, receipt, payment, vendor)) },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
