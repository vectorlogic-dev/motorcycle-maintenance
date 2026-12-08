package com.motocare.app.data.repository

import androidx.room.withTransaction
import com.motocare.app.data.local.MotoCareDatabase
import com.motocare.app.data.local.entity.ExpenseEntity
import com.motocare.app.data.local.entity.FuelHistoryGapEntity
import com.motocare.app.data.local.entity.ParkingEstimateEntity
import com.motocare.app.domain.usecase.previewParkingBatch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class SavedParkingBatch(val motorcycleId: Long, val expenseIds: List<Long>, val skippedCount: Int)

class HistoryCatchUpRepository @Inject constructor(private val database: MotoCareDatabase) {
    private val dao get() = database.historyCatchUpDao()
    fun parkingEstimates(bikeId: Long) = dao.observeParkingEstimates(bikeId)
    fun fuelGaps(bikeId: Long) = dao.observeFuelGaps(bikeId)

    suspend fun addParkingBatch(bikeId: Long, dates: Set<LocalDate>, rate: Long): SavedParkingBatch =
        database.withTransaction {
            val expenses = database.expenseDao()
            val existing = expenses.getParkingDays(bikeId).map(LocalDate::ofEpochDay).toSet()
            val preview = previewParkingBatch(dates, existing, rate)
            val ids = preview.dates.map { date ->
                expenses.insert(ExpenseEntity(
                    motorcycleId = bikeId, dateEpochDay = date.toEpochDay(), category = "PARKING",
                    amountCentavos = rate, description = "Office parking",
                ))
            }
            SavedParkingBatch(bikeId, ids, preview.skipped.size)
        }

    suspend fun undoParkingBatch(batch: SavedParkingBatch) = database.withTransaction {
        if (batch.expenseIds.isNotEmpty()) database.expenseDao().deleteParkingBatch(batch.motorcycleId, batch.expenseIds)
    }

    suspend fun saveParkingEstimate(bikeId: Long, month: YearMonth, days: Int, rate: Long) {
        val today = LocalDate.now()
        val availableDays = if (month == YearMonth.from(today)) today.dayOfMonth else month.lengthOfMonth()
        require(month <= YearMonth.from(today) && days in 1..availableDays && rate > 0)
        Math.multiplyExact(days.toLong(), rate)
        dao.saveParkingEstimate(ParkingEstimateEntity(bikeId, month.atDay(1).toEpochDay(), days, rate))
    }

    suspend fun deleteParkingEstimate(estimate: ParkingEstimateEntity) = dao.deleteParkingEstimate(estimate)

    suspend fun addFuelGap(bikeId: Long, start: LocalDate, end: LocalDate) {
        require(start <= end && end <= LocalDate.now())
        dao.addFuelGap(FuelHistoryGapEntity(motorcycleId = bikeId, startEpochDay = start.toEpochDay(), endEpochDay = end.toEpochDay()))
    }

    suspend fun deleteFuelGap(gap: FuelHistoryGapEntity) = dao.deleteFuelGap(gap)
}
