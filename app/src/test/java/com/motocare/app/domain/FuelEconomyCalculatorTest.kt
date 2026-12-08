package com.motocare.app.domain

import com.motocare.app.data.local.entity.FuelEntryEntity
import com.motocare.app.data.local.entity.FuelHistoryGapEntity
import com.motocare.app.domain.usecase.FuelEconomyCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FuelEconomyCalculatorTest {
    private val calculator = FuelEconomyCalculator()

    @Test fun `economy uses fuel accumulated between full tanks`() {
        val entries = listOf(
            fuel(1, 1_000, 2.0, true),
            fuel(2, 1_100, 1.0, false),
            fuel(3, 1_300, 5.0, true),
        )
        val result = calculator.calculate(entries)
        assertEquals(1, result.segments.size)
        assertEquals(50.0, result.averageKmPerLitre!!, 0.001)
        assertEquals(6.0, result.segments.single().litres, 0.001)
    }

    @Test fun `single full tank does not produce economy`() {
        val result = calculator.calculate(listOf(fuel(1, 100, 2.0, true)))
        assertNull(result.averageKmPerLitre)
        val firstFill = result.economyByEntryId.getValue(1L)
        assertNull(firstFill.interval)
        assertNull(firstFill.runningAverageKmPerLitre)
    }

    @Test fun `backdated input is ordered and monthly economy follows ending full tank`() {
        val entries = listOf(
            fuel(20, 1_300, 6.0, true),
            fuel(1, 1_000, 2.0, true),
            fuel(10, 1_100, 1.0, false),
        )

        val result = calculator.calculate(entries)

        assertEquals(300.0 / 7.0, result.monthlyEconomyKmPerLitre["2026-07"]!!, 0.001)
        assertEquals(LocalDate.of(2026, 7, 1).toEpochDay(), result.segments.single().fromEpochDay)
    }

    @Test fun `invalid decreasing odometer interval is excluded`() {
        val result = calculator.calculate(listOf(fuel(1, 1_000, 2.0, true), fuel(2, 900, 2.0, true)))
        assertTrue(result.segments.isEmpty())
        assertNull(result.averageKmPerLitre)
        assertNull(result.economyByEntryId.getValue(2L).interval)
    }

    @Test fun `each entry gets the weighted average of intervals completed by that entry`() {
        val entries = listOf(
            fuel(1, 1_000, 2.0, true),
            fuel(2, 1_030, 1.0, false),
            fuel(3, 1_100, 1.0, true),
            fuel(4, 1_150, 2.0, false),
            fuel(5, 1_300, 6.0, true),
            fuel(6, 1_250, 2.0, true),
        )

        val byEntry = calculator.calculate(entries.reversed()).economyByEntryId

        assertNull(byEntry.getValue(2L).runningAverageKmPerLitre)
        assertEquals(50.0, byEntry.getValue(3L).interval!!.kilometresPerLitre, 0.001)
        assertEquals(50.0, byEntry.getValue(4L).runningAverageKmPerLitre!!, 0.001)
        assertNull(byEntry.getValue(4L).interval)
        assertEquals(25.0, byEntry.getValue(5L).interval!!.kilometresPerLitre, 0.001)
        assertEquals(30.0, byEntry.getValue(5L).runningAverageKmPerLitre!!, 0.001)
        assertEquals(30.0, byEntry.getValue(6L).runningAverageKmPerLitre!!, 0.001)
        assertNull(byEntry.getValue(6L).interval)

        val afterDelete = calculator.calculate(entries.filter { it.id != 4L }).economyByEntryId
        assertEquals(37.5, afterDelete.getValue(5L).runningAverageKmPerLitre!!, 0.001)
    }

    @Test fun `a full top up at the same odometer is counted when distance is recorded`() {
        val first = fuel(1, 1_000, 4.0, true)
        val topUp = first.copy(id = 2, litres = 0.5, totalCostCentavos = 3_500)
        val closingFill = fuel(3, 1_050, 0.5, true)

        val result = calculator.calculate(listOf(topUp, closingFill, first))

        assertNull(result.economyByEntryId.getValue(2L).interval)
        assertEquals(1L, result.segments.single().fromEntryId)
        assertEquals(1.0, result.segments.single().litres, 0.001)
        assertEquals(50.0, result.averageKmPerLitre!!, 0.001)
    }

    @Test fun `economy resumes with two full tanks after a gap`() {
        val entries = listOf(
            fuel(1, 1_000, 2.0, true),
            fuel(3, 1_100, 2.0, true),
            fuel(10, 1_500, 2.0, true),
            fuel(12, 1_600, 2.0, true),
        )
        val gap = FuelHistoryGapEntity(
            motorcycleId = 1,
            startEpochDay = LocalDate.of(2026, 7, 4).toEpochDay(),
            endEpochDay = LocalDate.of(2026, 7, 9).toEpochDay(),
        )

        val summary = calculator.calculate(entries, listOf(gap))

        assertEquals(listOf(3L, 12L), summary.segments.map { it.toEntryId })
        assertNull(summary.economyByEntryId.getValue(10).interval)
        assertEquals(50.0, summary.averageKmPerLitre!!, 0.001)
    }

    private fun fuel(day: Int, km: Long, litres: Double, full: Boolean) = FuelEntryEntity(
        id = day.toLong(), motorcycleId = 1, dateEpochDay = LocalDate.of(2026, 7, day).toEpochDay(),
        odometerKm = km, litres = litres, pricePerLitreCentavos = 7_000,
        totalCostCentavos = (litres * 7_000).toLong(), fullTank = full,
    )
}
