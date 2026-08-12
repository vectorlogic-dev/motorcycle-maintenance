package com.motocare.app.data.repository

import androidx.room.withTransaction
import com.motocare.app.data.local.MotoCareDatabase
import com.motocare.app.data.local.entity.FuelEntryEntity
import com.motocare.app.data.local.entity.OdometerEntryEntity
import com.motocare.app.util.asStoredDateMillis
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FuelRepository @Inject constructor(private val database: MotoCareDatabase) {
    fun observe(motorcycleId: Long): Flow<List<FuelEntryEntity>> = database.fuelDao().observeForMotorcycle(motorcycleId)

    suspend fun save(entry: FuelEntryEntity): Long = database.withTransaction {
        if (entry.id != 0L) {
            val existing = requireNotNull(database.fuelDao().getById(entry.id)) { "Fuel entry no longer exists." }
            require(existing.motorcycleId == entry.motorcycleId) { "A fuel entry cannot be moved to another motorcycle." }
            removeGeneratedReading(existing)
        }
        val id = if (entry.id == 0L) database.fuelDao().insert(entry) else {
            database.fuelDao().update(entry)
            entry.id
        }
        database.odometerDao().insert(
            OdometerEntryEntity(
                motorcycleId = entry.motorcycleId,
                readingKm = entry.odometerKm,
                recordedAtEpochMillis = LocalDate.ofEpochDay(entry.dateEpochDay).asStoredDateMillis(),
                recordedEpochDay = entry.dateEpochDay,
                note = "Fuel entry",
                sourceType = SOURCE_TYPE,
                sourceId = id,
            ),
        )
        syncCurrentOdometer(entry.motorcycleId)
        id
    }

    suspend fun add(entry: FuelEntryEntity): Long = save(entry)

    suspend fun delete(entry: FuelEntryEntity) = database.withTransaction {
        removeGeneratedReading(entry)
        database.fuelDao().delete(entry)
        syncCurrentOdometer(entry.motorcycleId)
    }

    private suspend fun removeGeneratedReading(entry: FuelEntryEntity) {
        val deleted = database.odometerDao().deleteBySource(SOURCE_TYPE, entry.id)
        if (deleted == 0) {
            database.odometerDao().deleteOneLegacyGenerated(
                motorcycleId = entry.motorcycleId,
                readingKm = entry.odometerKm,
                recordedEpochDay = entry.dateEpochDay,
                note = "Fuel entry",
            )
        }
    }

    private suspend fun syncCurrentOdometer(motorcycleId: Long) {
        val motorcycle = database.motorcycleDao().getById(motorcycleId) ?: return
        val latest = database.odometerDao().latest(motorcycleId)?.readingKm ?: motorcycle.initialOdometerKm
        if (latest != motorcycle.currentOdometerKm) database.motorcycleDao().update(motorcycle.copy(currentOdometerKm = latest))
    }

    private companion object { const val SOURCE_TYPE = "FUEL" }
}
