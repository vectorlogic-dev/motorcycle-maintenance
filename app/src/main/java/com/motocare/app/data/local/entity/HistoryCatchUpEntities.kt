package com.motocare.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "parking_estimates",
    primaryKeys = ["motorcycleId", "monthEpochDay"],
    foreignKeys = [ForeignKey(entity = MotorcycleEntity::class, parentColumns = ["id"], childColumns = ["motorcycleId"], onDelete = ForeignKey.CASCADE)],
)
data class ParkingEstimateEntity(
    val motorcycleId: Long,
    val monthEpochDay: Long,
    val days: Int,
    val rateCentavos: Long,
) {
    val totalCentavos: Long get() = days * rateCentavos
}

@Entity(
    tableName = "fuel_history_gaps",
    foreignKeys = [ForeignKey(entity = MotorcycleEntity::class, parentColumns = ["id"], childColumns = ["motorcycleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["motorcycleId", "startEpochDay", "endEpochDay"], unique = true)],
)
data class FuelHistoryGapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val motorcycleId: Long,
    val startEpochDay: Long,
    val endEpochDay: Long,
)
