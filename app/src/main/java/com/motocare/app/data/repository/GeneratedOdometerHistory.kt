package com.motocare.app.data.repository

import com.motocare.app.data.local.MotoCareDatabase
import com.motocare.app.data.local.entity.OdometerEntryEntity
import com.motocare.app.domain.model.OdometerCorrectionRequired
import com.motocare.app.domain.model.OdometerValidation
import com.motocare.app.domain.usecase.OdometerCalculator
import com.motocare.app.util.asStoredDateMillis
import java.time.LocalDate

internal class GeneratedOdometerHistory(
    private val database: MotoCareDatabase,
    private val calculator: OdometerCalculator,
) {
    // The caller saves the source record and its reading in the same transaction.
    suspend fun save(
        motorcycleId: Long,
        km: Long,
        epochDay: Long,
        sourceType: String,
        sourceId: Long,
        note: String,
        acceptedCorrection: OdometerValidation.CorrectionRequired?,
    ) {
        val dao = database.odometerDao()
        val existing = dao.getBySource(sourceType, sourceId)
        require(existing == null || existing.motorcycleId == motorcycleId) {
            "The linked odometer reading belongs to another motorcycle."
        }
        if (existing?.readingKm == km && existing.recordedEpochDay == epochDay) return
        val readings = dao.getForMotorcycle(motorcycleId)
        val bike = requireNotNull(database.motorcycleDao().getById(motorcycleId))
        val initialDay = bike.initialOdometerEpochDay
        val timeline = if (initialDay != null && readings.none {
                it.recordedEpochDay == initialDay && it.readingKm == bike.initialOdometerKm
            }) {
            readings + OdometerEntryEntity(
                id = Long.MIN_VALUE,
                motorcycleId = motorcycleId,
                readingKm = bike.initialOdometerKm,
                recordedAtEpochMillis = LocalDate.ofEpochDay(initialDay).asStoredDateMillis(),
                recordedEpochDay = initialDay,
            )
        } else readings
        val validation = calculator.validateTimeline(
            km, epochDay, timeline, correctionConfirmed = false, replacingEntryId = existing?.id,
        )
        require(validation != OdometerValidation.NegativeReading) { "Odometer cannot be negative." }
        if (validation is OdometerValidation.CorrectionRequired && validation != acceptedCorrection) {
            throw OdometerCorrectionRequired(validation)
        }
        val reading = OdometerEntryEntity(
            id = existing?.id ?: 0,
            motorcycleId = motorcycleId,
            readingKm = km,
            recordedAtEpochMillis = LocalDate.ofEpochDay(epochDay).asStoredDateMillis(),
            recordedEpochDay = epochDay,
            note = note,
            isCorrection = validation is OdometerValidation.CorrectionRequired,
            sourceType = sourceType,
            sourceId = sourceId,
        )
        if (existing == null) dao.insert(reading) else dao.update(reading)
    }
}
