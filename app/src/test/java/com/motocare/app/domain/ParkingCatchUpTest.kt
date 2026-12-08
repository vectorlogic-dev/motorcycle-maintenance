package com.motocare.app.domain

import com.motocare.app.domain.usecase.DEFAULT_PARKING_CENTAVOS
import com.motocare.app.domain.usecase.parkingDates
import com.motocare.app.domain.usecase.previewParkingBatch
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ParkingCatchUpTest {
    private val friday = LocalDate.of(2026, 1, 30)
    private val monday = LocalDate.of(2026, 2, 2)

    @Test
    fun weekdaysCrossMonthsAndExistingDatesAreSkipped() {
        val days = parkingDates(friday, monday, weekdaysOnly = true, today = monday)
        assertEquals(listOf(friday, monday), days)
        val preview = previewParkingBatch(days.toSet(), setOf(friday), DEFAULT_PARKING_CENTAVOS, today = monday)
        assertEquals(listOf(monday), preview.dates)
        assertEquals(listOf(friday), preview.skipped)
        assertEquals(3_500L, preview.totalCentavos)
    }

    @Test(expected = IllegalArgumentException::class)
    fun futureDatesCannotBeSaved() {
        previewParkingBatch(setOf(monday), emptySet(), DEFAULT_PARKING_CENTAVOS, today = friday)
    }
}
