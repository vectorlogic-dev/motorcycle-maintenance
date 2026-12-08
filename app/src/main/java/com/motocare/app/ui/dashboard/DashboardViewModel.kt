package com.motocare.app.ui.dashboard

import com.motocare.app.domain.usecase.DEFAULT_PARKING_CENTAVOS

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocare.app.data.local.dao.PhaseTwoDao
import com.motocare.app.data.local.entity.MaintenanceScheduleEntity
import com.motocare.app.data.local.entity.MotorcycleEntity
import com.motocare.app.data.repository.ExpenseRepository
import com.motocare.app.data.repository.ComplianceRepository
import com.motocare.app.data.repository.FuelRepository
import com.motocare.app.data.repository.HistoryCatchUpRepository
import com.motocare.app.data.repository.LoanRepository
import com.motocare.app.data.repository.MaintenanceRepository
import com.motocare.app.data.repository.MotorcycleRepository
import com.motocare.app.data.repository.OdometerRepository
import com.motocare.app.data.repository.PreferencesRepository
import com.motocare.app.data.repository.ProblemRepository
import com.motocare.app.data.repository.ServiceRepository
import com.motocare.app.domain.model.CoverageAssessment
import com.motocare.app.domain.model.FuelSummary
import com.motocare.app.domain.model.LoanSummary
import com.motocare.app.domain.model.MaintenanceAssessment
import com.motocare.app.domain.model.MaintenanceStatus
import com.motocare.app.domain.model.OdometerStats
import com.motocare.app.data.local.entity.ProblemLogEntity
import com.motocare.app.data.local.entity.RegistrationRecordEntity
import com.motocare.app.data.local.entity.InsuranceRecordEntity
import com.motocare.app.domain.usecase.CostSummaryCalculator
import com.motocare.app.domain.usecase.CoverageCalculator
import com.motocare.app.domain.usecase.FuelEconomyCalculator
import com.motocare.app.domain.usecase.LoanCalculator
import com.motocare.app.domain.usecase.MaintenanceCalculator
import com.motocare.app.domain.usecase.OdometerCalculator
import com.motocare.app.ui.statsFor
import com.motocare.app.util.recordedDate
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

data class ScheduleRow(val schedule: MaintenanceScheduleEntity, val assessment: MaintenanceAssessment)

data class DashboardUiState(
    val motorcycles: List<MotorcycleEntity> = emptyList(),
    val selected: MotorcycleEntity? = null,
    val schedules: List<ScheduleRow> = emptyList(),
    val odometerStats: OdometerStats = OdometerStats(),
    val coverage: CoverageAssessment? = null,
    val loan: LoanSummary? = null,
    val fuel: FuelSummary = FuelSummary(),
    val monthFuelCentavos: Long = 0,
    val monthParkingCentavos: Long = 0,
    val registration: RegistrationRecordEntity? = null,
    val insurance: InsuranceRecordEntity? = null,
    val unresolvedProblems: List<ProblemLogEntity> = emptyList(),
    val latestOdometerDate: LocalDate? = null,
    val monthRunningCentavos: Long = 0,
    val monthParkingEstimateCentavos: Long? = null,
    val latestFuelGapEnd: Long? = null,
    val isLoading: Boolean = true,
) {
    val overdueCount: Int get() = schedules.count { it.assessment.status == MaintenanceStatus.OVERDUE }
    val nextSchedule: ScheduleRow? get() = schedules
        .filter { it.schedule.nextDueEpochDay != null || it.schedule.nextDueOdometerKm != null }
        .minWithOrNull(
            compareBy<ScheduleRow>(
                {
                    when (it.assessment.status) {
                        MaintenanceStatus.OVERDUE -> 0
                        MaintenanceStatus.DUE -> 1
                        MaintenanceStatus.DUE_SOON -> 2
                        MaintenanceStatus.GOOD -> 3
                    }
                },
                {
                    val distanceDays = if (odometerStats.averageKmPerDay > 0) {
                        it.assessment.remainingKm?.toDouble()?.div(odometerStats.averageKmPerDay)
                    } else null
                    listOfNotNull(it.assessment.remainingDays?.toDouble(), distanceDays).minOrNull()
                        ?: Double.MAX_VALUE
                },
                { it.assessment.remainingKm ?: Long.MAX_VALUE },
            ),
        )
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    motorcycles: MotorcycleRepository,
    odometers: OdometerRepository,
    maintenance: MaintenanceRepository,
    private val expensesRepository: ExpenseRepository,
    fuelRepository: FuelRepository,
    catchUp: HistoryCatchUpRepository,
    serviceRepository: ServiceRepository,
    complianceRepository: ComplianceRepository,
    problemRepository: ProblemRepository,
    loanRepository: LoanRepository,
    private val preferences: PreferencesRepository,
    phaseTwoDao: PhaseTwoDao,
    maintenanceCalculator: MaintenanceCalculator,
    odometerCalculator: OdometerCalculator,
    coverageCalculator: CoverageCalculator,
    costCalculator: CostSummaryCalculator,
    fuelCalculator: FuelEconomyCalculator,
    loanCalculator: LoanCalculator,
) : ViewModel() {
    private val selection = combine(motorcycles.activeMotorcycles, preferences.selectedMotorcycleId) { bikes, preferred ->
        bikes to (bikes.firstOrNull { it.id == preferred } ?: bikes.firstOrNull())
    }
    private val selectedId = selection.flatMapLatest { (_, selected) -> flowOf(selected?.id) }
    private val schedules = selectedId.flatMapLatest { id -> id?.let(maintenance::observeActive) ?: flowOf(emptyList()) }
    private val readings = selectedId.flatMapLatest { id -> id?.let(odometers::observe) ?: flowOf(emptyList()) }
    private val coverage = selectedId.flatMapLatest { id -> id?.let(phaseTwoDao::observeCoverage) ?: flowOf(null) }
    private val loan = selectedId.flatMapLatest { id -> id?.let(phaseTwoDao::observeLoan) ?: flowOf(null) }
    private val payments = selectedId.flatMapLatest { id -> id?.let(loanRepository::observePayments) ?: flowOf(emptyList()) }
    private val expenses = selectedId.flatMapLatest { id -> id?.let(expensesRepository::observe) ?: flowOf(emptyList()) }
    private val fuelEntries = selectedId.flatMapLatest { id -> id?.let(fuelRepository::observe) ?: flowOf(emptyList()) }
    private val fuelGaps = selectedId.flatMapLatest { id -> id?.let(catchUp::fuelGaps) ?: flowOf(emptyList()) }
    private val parkingEstimates = selectedId.flatMapLatest { id -> id?.let(catchUp::parkingEstimates) ?: flowOf(emptyList()) }
    private val services = selectedId.flatMapLatest { id -> id?.let(serviceRepository::observe) ?: flowOf(emptyList()) }
    private val registration = selectedId.flatMapLatest { id -> id?.let(complianceRepository::observeRegistration) ?: flowOf(null) }
    private val insurance = selectedId.flatMapLatest { id -> id?.let(complianceRepository::observeInsurance) ?: flowOf(null) }
    private val problems = selectedId.flatMapLatest { id -> id?.let(problemRepository::observe) ?: flowOf(emptyList()) }

    private val base = combine(selection, schedules, readings) { (bikes, selected), plans, entries ->
        val selectedReadings = entries.filter { it.motorcycleId == selected?.id }
        val stats = odometerCalculator.statsFor(selected, selectedReadings)
        Triple(
            DashboardUiState(
                motorcycles = bikes,
                selected = selected,
                schedules = plans.filter { it.motorcycleId == selected?.id }
                    .map { ScheduleRow(it, maintenanceCalculator.assess(it, selected?.currentOdometerKm ?: 0)) },
                odometerStats = stats,
                latestOdometerDate = selectedReadings.firstOrNull()?.recordedDate()
                    ?: selected?.initialOdometerEpochDay?.let(LocalDate::ofEpochDay),
                isLoading = false,
            ),
            selected,
            stats,
        )
    }
    private val ownershipActivity = combine(
        combine(expenses, fuelEntries, services) { costs, fills, history -> Triple(costs, fills, history) },
        fuelGaps,
        parkingEstimates,
    ) { activity, gaps, estimates -> Triple(activity, gaps, estimates) }
    private val finance = combine(loan, payments) { agreement, installments -> agreement to installments }
    private val phaseThree = combine(registration, insurance, problems) { registrationRecord, insuranceRecord, issues -> Triple(registrationRecord, insuranceRecord, issues) }

    val uiState = combine(base, coverage, ownershipActivity, finance, phaseThree) { (state, selected, stats), plan, activity, financeData, records ->
        val (transactions, allGaps, estimates) = activity
        val (allCosts, allFills, allServices) = transactions
        val costs = allCosts.filter { it.motorcycleId == selected?.id }
        val fills = allFills.filter { it.motorcycleId == selected?.id }
        val history = allServices.filter { it.motorcycleId == selected?.id }
        val gaps = allGaps.filter { it.motorcycleId == selected?.id }
        val (savedAgreement, savedInstallments) = financeData
        val agreement = savedAgreement?.takeIf { it.motorcycleId == selected?.id }
        val installments = savedInstallments.filter { it.loanId == agreement?.id }
        val (registrationRecord, insuranceRecord, issues) = records
        val loanSummary = agreement?.let { loanCalculator.calculate(it, installments) }
        val month = YearMonth.now()
        val runningCosts = costCalculator.calculate(costs.filterNot { it.category == "LOAN_PAYMENT" }, fills, history, stats.travelledKm)
        state.copy(
            coverage = if (plan != null && selected != null && plan.motorcycleId == selected.id) {
                coverageCalculator.assess(plan, selected.currentOdometerKm, stats.averageKmPerDay)
            } else null,
            loan = loanSummary,
            fuel = fuelCalculator.calculate(fills, gaps),
            latestFuelGapEnd = gaps.maxOfOrNull { it.endEpochDay },
            monthRunningCentavos = runningCosts.monthCentavos,
            monthParkingEstimateCentavos = estimates.firstOrNull {
                it.motorcycleId == selected?.id && it.monthEpochDay == month.atDay(1).toEpochDay()
            }?.totalCentavos,
            monthFuelCentavos = fills.filter { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) == month }.sumOf { it.totalCostCentavos },
            monthParkingCentavos = costs.filter { it.category == "PARKING" && YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) == month }.sumOf { it.amountCentavos },
            registration = registrationRecord?.takeIf { it.motorcycleId == selected?.id }
                ?: selected?.registrationExpiryEpochDay?.let { RegistrationRecordEntity(motorcycleId = selected.id, expiryEpochDay = it, plateNumber = selected.plateNumber) },
            insurance = insuranceRecord?.takeIf { it.motorcycleId == selected?.id }
                ?: selected?.insuranceExpiryEpochDay?.let { InsuranceRecordEntity(motorcycleId = selected.id, expiryEpochDay = it) },
            unresolvedProblems = issues.filter { it.motorcycleId == selected?.id && !it.resolved },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    val defaultParkingCentavos = preferences.defaultParkingCentavos
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DEFAULT_PARKING_CENTAVOS)
    val staleOdometerDays = preferences.staleOdometerDays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 14)

    fun selectMotorcycle(id: Long) = viewModelScope.launch { preferences.selectMotorcycle(id) }

    fun addParking(onResult: (Result<Long>) -> Unit) = viewModelScope.launch {
        val motorcycle = uiState.value.selected
        if (motorcycle == null) {
            onResult(Result.failure(IllegalStateException("Select a motorcycle first.")))
            return@launch
        }
        onResult(runCatching { expensesRepository.addParking(motorcycle.id, defaultParkingCentavos.value) })
    }

    fun undoParking(expenseId: Long) = viewModelScope.launch { expensesRepository.deleteById(expenseId) }
}
