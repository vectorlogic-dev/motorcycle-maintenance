package com.motocare.app.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.motocare.app.data.local.entity.FuelHistoryGapEntity
import com.motocare.app.data.local.entity.ParkingEstimateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryCatchUpDao {
    @Query("SELECT * FROM parking_estimates WHERE motorcycleId = :motorcycleId ORDER BY monthEpochDay DESC")
    fun observeParkingEstimates(motorcycleId: Long): Flow<List<ParkingEstimateEntity>>

    @Upsert
    suspend fun saveParkingEstimate(estimate: ParkingEstimateEntity)

    @Delete
    suspend fun deleteParkingEstimate(estimate: ParkingEstimateEntity)

    @Query("SELECT * FROM fuel_history_gaps WHERE motorcycleId = :motorcycleId ORDER BY startEpochDay DESC")
    fun observeFuelGaps(motorcycleId: Long): Flow<List<FuelHistoryGapEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFuelGap(gap: FuelHistoryGapEntity)

    @Delete
    suspend fun deleteFuelGap(gap: FuelHistoryGapEntity)
}
