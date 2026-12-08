package com.motocare.app.ui.expense

import com.motocare.app.domain.usecase.DEFAULT_PARKING_CENTAVOS

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocare.app.data.local.entity.ExpenseEntity
import com.motocare.app.data.local.entity.MotorcycleEntity
import com.motocare.app.data.local.entity.ParkingEstimateEntity
import com.motocare.app.data.repository.ExpenseRepository
import com.motocare.app.data.repository.HistoryCatchUpRepository
import com.motocare.app.data.repository.SavedParkingBatch
import com.motocare.app.data.repository.MotorcycleRepository
import com.motocare.app.data.repository.PreferencesRepository
import com.motocare.app.util.toCentavosOrNull
import com.motocare.app.ui.components.RecordSaveController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class ExpenseUiState(
    val motorcycle: MotorcycleEntity? = null,
    val expenses: List<ExpenseEntity> = emptyList(),
    val defaultParkingCentavos: Long = DEFAULT_PARKING_CENTAVOS,
    val isLoading: Boolean = true,
    val parkingEstimates: List<ParkingEstimateEntity> = emptyList(),
) {
    val todayTotalCentavos: Long get() = expenses.filter { it.dateEpochDay == LocalDate.now().toEpochDay() }.sumOf { it.amountCentavos }
    val monthTotalCentavos: Long get() {
        val month = YearMonth.now()
        return expenses.filter { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) == month }.sumOf { it.amountCentavos }
    }
    val yearTotalCentavos: Long get() = expenses.filter { LocalDate.ofEpochDay(it.dateEpochDay).year == LocalDate.now().year }.sumOf { it.amountCentavos }
}

data class ExpenseInput(
    val date: String,
    val category: String,
    val amount: String,
    val odometerKm: String,
    val description: String,
    val receiptUri: String?,
    val paymentMethod: String,
    val vendor: String,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ExpenseViewModel @Inject constructor(
    motorcycles: MotorcycleRepository,
    private val preferences: PreferencesRepository,
    private val repository: ExpenseRepository,
    private val catchUp: HistoryCatchUpRepository,
) : ViewModel() {
    internal val catchUpSave = RecordSaveController(viewModelScope)
    private val selected = combine(motorcycles.activeMotorcycles, preferences.selectedMotorcycleId) { bikes, id ->
        bikes.firstOrNull { it.id == id } ?: bikes.firstOrNull()
    }
    private val history = selected.flatMapLatest { bike ->
        if (bike == null) flowOf(Triple(null, emptyList(), emptyList())) else
            combine(repository.observe(bike.id), catchUp.parkingEstimates(bike.id)) { costs, estimates -> Triple(bike, costs, estimates) }
    }
    val uiState = combine(history, preferences.defaultParkingCentavos) { (bike, costs, estimates), parking ->
        ExpenseUiState(bike, costs, parking, isLoading = false, parkingEstimates = estimates)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpenseUiState())

    fun saveParkingBatch(dates: Set<LocalDate>, rate: Long, makeDefault: Boolean, onSaved: (SavedParkingBatch, Boolean) -> Unit) {
        val id = uiState.value.motorcycle?.id ?: return
        var result: SavedParkingBatch? = null
        var defaultSaved = true
        catchUpSave.save({ result?.let { onSaved(it, defaultSaved) } }) {
            result = catchUp.addParkingBatch(id, dates, rate)
            if (makeDefault) {
                try {
                    preferences.setDefaultParkingCentavos(rate)
                } catch (_: java.io.IOException) {
                    defaultSaved = false
                }
            }
        }
    }

    suspend fun undoParkingBatch(batch: SavedParkingBatch) = catchUp.undoParkingBatch(batch)

    fun saveEstimate(month: YearMonth, days: Int, rate: Long, onSaved: () -> Unit) {
        val id = uiState.value.motorcycle?.id ?: return
        catchUpSave.save(onSaved) { catchUp.saveParkingEstimate(id, month, days, rate) }
    }

    fun deleteEstimate(estimate: ParkingEstimateEntity) = viewModelScope.launch { catchUp.deleteParkingEstimate(estimate) }

    fun addParking() = viewModelScope.launch {
        uiState.value.motorcycle?.let { repository.addParking(it.id, uiState.value.defaultParkingCentavos) }
    }

    fun setParkingDefault(amountText: String) {
        val amount = amountText.toCentavosOrNull() ?: return
        viewModelScope.launch { preferences.setDefaultParkingCentavos(amount) }
    }

    fun add(input: ExpenseInput, onSaved: () -> Unit) = save(input, null, onSaved)

    fun update(existing: ExpenseEntity, input: ExpenseInput, onSaved: () -> Unit) = save(input, existing, onSaved)

    private fun save(input: ExpenseInput, existing: ExpenseEntity?, onSaved: () -> Unit) {
        val bike = uiState.value.motorcycle ?: return
        val date = runCatching { LocalDate.parse(input.date) }.getOrNull() ?: return
        val amount = input.amount.toCentavosOrNull() ?: return
        viewModelScope.launch {
            val expense = (existing ?: ExpenseEntity(
                    motorcycleId = bike.id,
                    dateEpochDay = date.toEpochDay(), category = input.category, amountCentavos = amount,
                )).copy(
                    dateEpochDay = date.toEpochDay(),
                    category = input.category,
                    amountCentavos = amount,
                    odometerKm = input.odometerKm.toLongOrNull(),
                    description = input.description.trim(),
                    receiptUri = input.receiptUri,
                    paymentMethod = input.paymentMethod.trim(),
                    vendor = input.vendor.trim(),
                )
            if (existing == null) repository.add(expense) else repository.update(expense)
            onSaved()
        }
    }

    fun delete(expense: ExpenseEntity) = viewModelScope.launch { repository.delete(expense) }
}
