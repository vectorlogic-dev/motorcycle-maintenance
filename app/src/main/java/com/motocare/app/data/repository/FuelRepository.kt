package com.motocare.app.data.repository

import androidx.room.withTransaction
import com.motocare.app.data.local.MotoCareDatabase
import com.motocare.app.data.local.entity.FuelEntryEntity
import com.motocare.app.domain.model.OdometerValidation
import com.motocare.app.domain.usecase.OdometerCalculator
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FuelRepository @Inject constructor(
    private val database: MotoCareDatabase,
    calculator: OdometerCalculator = OdometerCalculator(),
) {
    private val odometerHistory = GeneratedOdometerHistory(database, calculator)

    fun observe(motorcycleId: Long): Flow<List<FuelEntryEntity>> = database.fuelDao().observeForMotorcycle(motorcycleId)

    suspend fun save(
        entry: FuelEntryEntity,
        acceptedCorrection: OdometerValidation.CorrectionRequired? = null,
    ): Long = database.withTransaction {
        if (entry.id != 0L) {
            val existing = requireNotNull(database.fuelDao().getById(entry.id)) { "Fuel entry no longer exists." }
            require(existing.motorcycleId == entry.motorcycleId) { "A fuel entry cannot be moved to another motorcycle." }
        }
        val id = if (entry.id == 0L) database.fuelDao().insert(entry) else {
            database.fuelDao().update(entry)
            entry.id
        }
        odometerHistory.save(
            entry.motorcycleId, entry.odometerKm, entry.dateEpochDay,
            SOURCE_TYPE, id, "Fuel entry", acceptedCorrection,
        )
        syncCurrentOdometer(entry.motorcycleId)
        id
    }

    suspend fun add(entry: FuelEntryEntity): Long = save(entry)

    suspend fun delete(entry: FuelEntryEntity) = database.withTransaction {
        database.odometerDao().deleteBySource(SOURCE_TYPE, entry.id)
        database.fuelDao().delete(entry)
        syncCurrentOdometer(entry.motorcycleId)
    }

    private suspend fun syncCurrentOdometer(motorcycleId: Long) {
        val motorcycle = database.motorcycleDao().getById(motorcycleId) ?: return
        val latest = database.odometerDao().latest(motorcycleId)?.readingKm ?: motorcycle.initialOdometerKm
        if (latest != motorcycle.currentOdometerKm) database.motorcycleDao().update(motorcycle.copy(currentOdometerKm = latest))
    }

    private companion object { const val SOURCE_TYPE = "FUEL" }
}
