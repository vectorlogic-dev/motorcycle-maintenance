package com.motocare.app.ui.expense

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.motocare.app.data.local.entity.ParkingEstimateEntity
import com.motocare.app.domain.usecase.parkingDates
import com.motocare.app.domain.usecase.previewParkingBatch
import com.motocare.app.ui.components.MotoCareDateField
import com.motocare.app.util.asDisplayDate
import com.motocare.app.util.asPeso
import com.motocare.app.util.toCentavosOrNull
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
internal fun ParkingCatchUpDialog(
    bikeName: String,
    defaultRate: Long,
    existing: Set<LocalDate>,
    estimates: List<ParkingEstimateEntity>,
    saving: Boolean,
    onDismiss: () -> Unit,
    onBatch: (Set<LocalDate>, Long, Boolean) -> Unit,
    onEstimate: (YearMonth, Int, Long) -> Unit,
) {
    val today = LocalDate.now()
    var estimateMode by remember { mutableStateOf(false) }
    var start by remember { mutableStateOf(today.minusMonths(1).withDayOfMonth(1)) }
    var end by remember { mutableStateOf(today) }
    var weekdays by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf<Set<LocalDate>>(emptySet()) }
    var previewing by remember { mutableStateOf(false) }
    var rateText by remember(defaultRate) { mutableStateOf(BigDecimal.valueOf(defaultRate, 2).toPlainString()) }
    var makeDefault by remember { mutableStateOf(false) }
    var monthDate by remember { mutableStateOf(today.minusMonths(1)) }
    var countText by remember { mutableStateOf("") }
    val month = YearMonth.from(monthDate)
    val count = countText.toIntOrNull()
    val rate = rateText.toCentavosOrNull()?.takeIf { it > 0 }
    val candidates = remember(start, end, weekdays, today) { runCatching { parkingDates(start, end, weekdays, today) }.getOrNull() }
    val days = remember(start, end, today) { runCatching { parkingDates(start, end, false, today) }.getOrDefault(emptyList()) }
    val preview = remember(selected, existing, rate, today) {
        rate?.let { runCatching { previewParkingBatch(selected, existing, it, today) }.getOrNull() }
    }
    val maxDays = if (month == YearMonth.from(today)) today.dayOfMonth else month.lengthOfMonth()
    val estimateTotal = if (month <= YearMonth.from(today) && count != null && count in 1..maxDays && rate != null) {
        runCatching { Math.multiplyExact(count.toLong(), rate) }.getOrNull()
    } else null
    val replacesEstimate = estimates.any { it.monthEpochDay == month.atDay(1).toEpochDay() }
    val datedInMonth = existing.count { YearMonth.from(it) == month }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Catch up on parking") },
        text = {
            LazyColumn(Modifier.heightIn(max = 540.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(bikeName, style = MaterialTheme.typography.titleSmall)
                    FilterChip(selected = !estimateMode, enabled = !saving, onClick = { estimateMode = false; previewing = false }, label = { Text("Exact dates") })
                    FilterChip(selected = estimateMode, enabled = !saving, onClick = { estimateMode = true; previewing = false }, label = { Text("Monthly estimate") })
                    OutlinedTextField(
                        rateText, { rateText = it.filter { c -> c.isDigit() || c == '.' }; previewing = false },
                        enabled = !saving, label = { Text("Parking rate per day") },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                    )
                }
                if (estimateMode) item {
                    MotoCareDateField(monthDate, { monthDate = it }, label = "Pick any date in the month")
                    Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(countText, { countText = it.filter(Char::isDigit) }, label = { Text("Estimated parking days") }, singleLine = true)
                    Text("Enter the total days you think you parked that month, including any already logged. This is listed separately from dated expenses.")
                    if (datedInMonth > 0) Text("$datedInMonth days already have parking entries.")
                    if (replacesEstimate) Text("Saving replaces this month’s previous estimate.")
                    estimateTotal?.let { Text("Estimated parking: ${it.asPeso()}", style = MaterialTheme.typography.titleSmall) }
                } else if (previewing && preview != null) {
                    item {
                        Text("${preview.dates.size} dates • ${preview.totalCentavos.asPeso()}", style = MaterialTheme.typography.titleSmall)
                        if (preview.skipped.isNotEmpty()) Text("${preview.skipped.size} dates already have parking entries and will be skipped.")
                        ParkingCheckbox("Use this rate as my default", makeDefault, !saving) { makeDefault = it }
                    }
                    items(selected.sorted()) { date ->
                        Text(date.asDisplayDate() + if (date in existing) " • Already logged" else "")
                    }
                } else {
                    item {
                        MotoCareDateField(start, { start = it; selected = emptySet() }, label = "First date")
                        MotoCareDateField(end, { end = it; selected = emptySet() }, label = "Last date")
                        ParkingCheckbox("Select weekdays only", weekdays, !saving) { weekdays = it; selected = emptySet() }
                        if (candidates == null) Text("Choose a range of up to 366 days ending today or earlier.", color = MaterialTheme.colorScheme.error)
                        TextButton(enabled = !candidates.isNullOrEmpty(), onClick = { selected = candidates.orEmpty().toSet() }) {
                            Text(if (weekdays) "Select weekdays in range" else "Select all dates in range")
                        }
                        Text("Choose only days you paid for parking. Review and remove any days off before saving.")
                    }
                    items(days) { day ->
                        ParkingCheckbox(day.asDisplayDate() + if (day in existing) " • Already logged" else "", day in selected, !saving) {
                            selected = if (it) selected + day else selected - day
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && if (estimateMode) estimateTotal != null else preview?.dates?.isNotEmpty() == true,
                onClick = {
                    if (estimateMode && count != null && rate != null) onEstimate(month, count, rate)
                    else if (previewing && rate != null) onBatch(selected, rate, makeDefault)
                    else previewing = true
                },
            ) { Text(if (estimateMode) "Save estimate" else if (previewing) "Save dates" else "Review dates") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = { if (previewing) previewing = false else onDismiss() }) {
                Text(if (previewing) "Edit dates" else "Cancel")
            }
        },
    )
}

@Composable
private fun ParkingCheckbox(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label)
    }
}
