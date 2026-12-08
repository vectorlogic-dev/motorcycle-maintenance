package com.motocare.app.domain.usecase

import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val DEFAULT_PARKING_CENTAVOS = 3_500L
const val MAX_PARKING_BATCH_DAYS = 366

data class ParkingBatchPreview(val dates: List<LocalDate>, val skipped: List<LocalDate>, val totalCentavos: Long)

fun parkingDates(start: LocalDate, end: LocalDate, weekdaysOnly: Boolean, today: LocalDate = LocalDate.now()): List<LocalDate> {
    val days = ChronoUnit.DAYS.between(start, end) + 1
    require(days in 1..MAX_PARKING_BATCH_DAYS.toLong() && end <= today) {
        "Choose an ordered date range of up to 366 days, ending today or earlier."
    }
    return (0L until days).map(start::plusDays).filter { !weekdaysOnly || it.dayOfWeek.value <= 5 }
}

fun previewParkingBatch(
    selected: Set<LocalDate>,
    existing: Set<LocalDate>,
    rateCentavos: Long,
    today: LocalDate = LocalDate.now(),
): ParkingBatchPreview {
    require(selected.size <= MAX_PARKING_BATCH_DAYS && selected.none { it > today } && rateCentavos > 0)
    val (skipped, dates) = selected.sorted().partition(existing::contains)
    return ParkingBatchPreview(dates, skipped, Math.multiplyExact(dates.size.toLong(), rateCentavos))
}
