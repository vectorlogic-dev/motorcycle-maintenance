package com.motocare.app.domain.usecase

import com.motocare.app.data.local.entity.FuelEntryEntity
import com.motocare.app.data.local.entity.FuelHistoryGapEntity
import com.motocare.app.domain.model.FuelEntryEconomy
import com.motocare.app.domain.model.FuelEconomySegment
import com.motocare.app.domain.model.FuelSummary
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

class FuelEconomyCalculator @Inject constructor() {
    fun calculate(entries: List<FuelEntryEntity>, gaps: List<FuelHistoryGapEntity> = emptyList()): FuelSummary {
        val sorted = entries.sortedWith(compareBy<FuelEntryEntity> { it.dateEpochDay }.thenBy { it.id })
        val segments = mutableListOf<FuelEconomySegment>()
        val economyByEntryId = mutableMapOf<Long, FuelEntryEconomy>()
        var previousFullIndex: Int? = null
        var totalDistance = 0L
        var totalLitres = 0.0
        sorted.forEachIndexed { index, current ->
            val previousIndex = previousFullIndex
            val interval = if (!current.fullTank) {
                null
            } else if (previousIndex == null) {
                previousFullIndex = index
                null
            } else if (gaps.any {
                    it.startEpochDay <= current.dateEpochDay && it.endEpochDay >= sorted[previousIndex].dateEpochDay
                }) {
                previousFullIndex = index
                null
            } else if (current.odometerKm == sorted[previousIndex].odometerKm) {
                // Keep this top-up in the open interval until the odometer advances.
                null
            } else {
                previousFullIndex = index
                calculateInterval(sorted, previousIndex, index)
            }
            if (interval != null) {
                segments += interval
                totalDistance += interval.toOdometerKm - interval.fromOdometerKm
                totalLitres += interval.litres
            }
            economyByEntryId[current.id] = FuelEntryEconomy(
                interval = interval,
                runningAverageKmPerLitre = if (totalLitres > 0) totalDistance / totalLitres else null,
            )
        }
        val monthly = entries.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)).toString() }
            .mapValues { (_, values) -> values.sumOf { it.totalCostCentavos } }
        val monthlyEconomy = segments.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.toEpochDay)).toString() }
            .mapValues { (_, values) ->
                val distance = values.sumOf { it.toOdometerKm - it.fromOdometerKm }
                val litres = values.sumOf { it.litres }
                distance / litres
            }
        return FuelSummary(
            segments = segments,
            averageKmPerLitre = if (totalDistance > 0 && totalLitres > 0) totalDistance / totalLitres else null,
            bestKmPerLitre = segments.maxOfOrNull { it.kilometresPerLitre },
            worstKmPerLitre = segments.minOfOrNull { it.kilometresPerLitre },
            fuelCostPerKmCentavos = if (totalDistance > 0) {
                segments.sumOf { it.costPerKmCentavos * (it.toOdometerKm - it.fromOdometerKm) } / totalDistance
            } else null,
            monthlySpendingCentavos = monthly,
            monthlyEconomyKmPerLitre = monthlyEconomy,
            economyByEntryId = economyByEntryId,
        )
    }

    private fun calculateInterval(
        entries: List<FuelEntryEntity>,
        previousIndex: Int,
        currentIndex: Int,
    ): FuelEconomySegment? {
        val previous = entries[previousIndex]
        val current = entries[currentIndex]
        val distance = current.odometerKm - previous.odometerKm
        val intervalEntries = entries.subList(previousIndex + 1, currentIndex + 1)
        val litres = intervalEntries.sumOf { it.litres }
        if (distance <= 0 || !litres.isFinite() || litres <= 0) return null
        val cost = intervalEntries.sumOf { it.totalCostCentavos }
        return FuelEconomySegment(
            fromEntryId = previous.id,
            toEntryId = current.id,
            fromEpochDay = previous.dateEpochDay,
            toEpochDay = current.dateEpochDay,
            fromOdometerKm = previous.odometerKm,
            toOdometerKm = current.odometerKm,
            litres = litres,
            kilometresPerLitre = distance / litres,
            costPerKmCentavos = cost.toDouble() / distance,
        )
    }
}
