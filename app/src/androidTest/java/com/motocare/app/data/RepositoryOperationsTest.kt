package com.motocare.app.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.motocare.app.data.local.MotoCareDatabase
import com.motocare.app.backup.BackupRepository
import com.motocare.app.data.local.entity.MotorcycleEntity
import com.motocare.app.data.local.entity.ExpenseEntity
import com.motocare.app.data.local.entity.FuelEntryEntity
import com.motocare.app.data.local.entity.MaintenanceScheduleEntity
import com.motocare.app.data.local.entity.OdometerEntryEntity
import com.motocare.app.data.local.entity.ProblemLogEntity
import com.motocare.app.data.local.entity.ServiceRecordEntity
import com.motocare.app.data.repository.ExpenseRepository
import com.motocare.app.data.repository.FuelRepository
import com.motocare.app.data.repository.HistoryCatchUpRepository
import com.motocare.app.data.repository.MaintenanceRepository
import com.motocare.app.data.repository.ProblemRepository
import com.motocare.app.data.repository.ServiceRepository
import com.motocare.app.data.repository.MotorcycleRepository
import com.motocare.app.data.repository.OdometerRepository
import com.motocare.app.domain.model.OdometerValidation
import com.motocare.app.domain.model.OdometerCorrectionRequired
import com.motocare.app.domain.usecase.OdometerCalculator
import com.motocare.app.domain.usecase.StarterMaintenanceScheduleFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class RepositoryOperationsTest {
    private lateinit var database: MotoCareDatabase
    private lateinit var repository: MotorcycleRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, MotoCareDatabase::class.java).build()
        repository = MotorcycleRepository(database)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun motorcycleRepository_addUpdateAndArchive() = runTest {
        val id = repository.add(
            MotorcycleEntity(
                name = "Daily bike",
                manufacturer = "Honda",
                model = "BeAT",
                initialOdometerKm = 10,
                currentOdometerKm = 10,
            ),
        )

        val added = repository.get(id)
        assertNotNull(added)
        repository.update(added!!.copy(currentOdometerKm = 125))
        assertEquals(125L, repository.get(id)?.currentOdometerKm)

        repository.archive(id)
        assertEquals(emptyList<MotorcycleEntity>(), repository.activeMotorcycles.first())
        assertEquals(true, repository.get(id)?.archived)
    }

    @Test
    fun starterMaintenanceSchedules_arePersistedAsEditableTemplates() = runTest {
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Daily bike",
                manufacturer = "Honda",
                model = "BeAT",
                initialOdometerKm = 8_500,
                currentOdometerKm = 8_500,
            ),
        )
        val maintenance = MaintenanceRepository(database.maintenanceDao())
        maintenance.addAll(
            StarterMaintenanceScheduleFactory().create(
                motorcycleId = motorcycleId,
                currentOdometerKm = 8_500,
                driveType = "CHAIN",
                coolingType = "AIR",
                startDate = java.time.LocalDate.of(2026, 7, 31),
            ),
        )

        val schedules = maintenance.observeActive(motorcycleId).first()
        assertEquals(6, schedules.size)
        assertEquals(6, schedules.count { it.isEditableTemplate && it.source == "RESEARCH_STARTER_V1" })
        assertEquals(11_500L, schedules.single { it.name == "Engine oil change" }.nextDueOdometerKm)
    }

    @Test
    fun maintenanceRepository_restoresInactiveAndPermanentDeletePreservesServiceRecord() = runTest {
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Daily bike", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val maintenance = MaintenanceRepository(database.maintenanceDao())
        val scheduleId = maintenance.add(MaintenanceScheduleEntity(motorcycleId = motorcycleId, name = "Oil"))
        val serviceId = ServiceRepository(database).add(
            ServiceRecordEntity(motorcycleId = motorcycleId, serviceEpochDay = 20_000, odometerKm = 10),
            setOf(scheduleId),
            emptyList(),
        )

        maintenance.deactivate(scheduleId)
        assertEquals(emptyList<MaintenanceScheduleEntity>(), maintenance.observeActive(motorcycleId).first())
        assertEquals("Oil", maintenance.observeInactive(motorcycleId).first().single().name)

        maintenance.restore(scheduleId)
        assertEquals("Oil", maintenance.observeActive(motorcycleId).first().single().name)

        maintenance.deactivate(scheduleId)
        maintenance.deletePermanently(scheduleId)
        assertEquals(emptyList<MaintenanceScheduleEntity>(), maintenance.observeInactive(motorcycleId).first())
        assertEquals(serviceId, ServiceRepository(database).observe(motorcycleId).first().single().id)
        assertTrue(ServiceRepository(database).itemIds(serviceId).isEmpty())
    }

    @Test
    fun parkingCatchUp_crossesMonthsSkipsDuplicatesAndUndoesOnlyNewRows() = runTest {
        val bikeId = repository.add(
            MotorcycleEntity(name = "Daily", manufacturer = "Honda", model = "Click", initialOdometerKm = 1, currentOdometerKm = 1),
        )
        val expenses = ExpenseRepository(database.expenseDao())
        val catchUp = HistoryCatchUpRepository(database)
        val january = java.time.LocalDate.of(2025, 1, 30)
        val february = january.plusDays(2)
        val existingId = expenses.addParking(bikeId, 4_000, january.plusDays(1))
        val saved = catchUp.addParkingBatch(bikeId, setOf(january, january.plusDays(1), february), 3_500)

        assertEquals(1, saved.skippedCount)
        assertEquals(listOf(february, january.plusDays(1), january), expenses.observe(bikeId).first().map {
            java.time.LocalDate.ofEpochDay(it.dateEpochDay)
        })
        val retry = catchUp.addParkingBatch(bikeId, setOf(january, february), 3_500)
        assertTrue(retry.expenseIds.isEmpty())
        catchUp.undoParkingBatch(saved)
        assertEquals(existingId, expenses.observe(bikeId).first().single().id)
    }

    @Test
    fun historyCatchUp_roundTripsEstimatesAndGapsInBackup() = runTest {
        val bikeId = repository.add(
            MotorcycleEntity(name = "Daily", manufacturer = "Honda", model = "Click", initialOdometerKm = 1, currentOdometerKm = 1),
        )
        val catchUp = HistoryCatchUpRepository(database)
        val month = java.time.YearMonth.of(2025, 1)
        catchUp.saveParkingEstimate(bikeId, month, 18, 3_500)
        catchUp.addFuelGap(bikeId, month.atDay(1), month.atEndOfMonth())
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File.createTempFile("catch-up-", ".json", context.cacheDir)
        try {
            val backups = BackupRepository(context, database)
            backups.writeJson(Uri.fromFile(file))
            catchUp.deleteParkingEstimate(catchUp.parkingEstimates(bikeId).first().single())
            catchUp.deleteFuelGap(catchUp.fuelGaps(bikeId).first().single())
            backups.restoreJsonText(file.readText())
            assertEquals(63_000L, catchUp.parkingEstimates(bikeId).first().single().totalCentavos)
            assertEquals(month.atEndOfMonth().toEpochDay(), catchUp.fuelGaps(bikeId).first().single().endEpochDay)
            assertTrue(ExpenseRepository(database.expenseDao()).observe(bikeId).first().isEmpty())
        } finally {
            file.delete()
        }
    }

    @Test
    fun parkingExpense_canBeUndoneByInsertedId() = runTest {
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Daily bike", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val expenses = ExpenseRepository(database.expenseDao())
        val expenseId = expenses.addParking(motorcycleId, 4_000)
        assertEquals(4_000L, expenses.observe(motorcycleId).first().single().amountCentavos)

        expenses.deleteById(expenseId)

        assertTrue(expenses.observe(motorcycleId).first().isEmpty())
    }

    @Test
    fun odometerRepository_deleteRecalculatesCurrentReading() = runTest {
        val id = repository.add(
            MotorcycleEntity(
                name = "Daily bike",
                manufacturer = "Honda",
                model = "BeAT",
                initialOdometerKm = 1,
                currentOdometerKm = 1,
            ),
        )
        val odometers = OdometerRepository(database, OdometerCalculator())
        assertEquals(OdometerValidation.Valid, odometers.addReading(id, 25, 1_000, "", false))
        assertEquals(OdometerValidation.Valid, odometers.addReading(id, 40, 2_000, "", false))

        odometers.deleteReading(requireNotNull(database.odometerDao().latest(id)))
        assertEquals(25L, repository.get(id)?.currentOdometerKm)
        odometers.deleteReading(requireNotNull(database.odometerDao().latest(id)))
        assertEquals(1L, repository.get(id)?.currentOdometerKm)
    }

    @Test
    fun odometerRepository_backdatedReadingDoesNotReplaceChronologicalCurrentReading() = runTest {
        val id = repository.add(
            MotorcycleEntity(
                name = "Daily bike",
                manufacturer = "Honda",
                model = "BeAT",
                initialOdometerKm = 1,
                currentOdometerKm = 1,
            ),
        )
        val odometers = OdometerRepository(database, OdometerCalculator())
        assertEquals(OdometerValidation.Valid, odometers.addReading(id, 100, 20_000, "", false))
        assertEquals(OdometerValidation.Valid, odometers.addReading(id, 50, 19_990, "", false))
        assertEquals(100L, repository.get(id)?.currentOdometerKm)

        val conflict = odometers.addReading(id, 150, 19_995, "", false)
        assertTrue(conflict is OdometerValidation.CorrectionRequired)
        assertEquals(100L, repository.get(id)?.currentOdometerKm)
    }

    @Test
    fun motorcycleRepository_createPersistsStartingReadingAndSchedulesAtomically() = runTest {
        val initialDate = java.time.LocalDate.of(2026, 7, 16)
        val id = repository.create(
            MotorcycleEntity(
                name = "Daily bike",
                manufacturer = "Honda",
                model = "Click",
                initialOdometerKm = 12,
                initialOdometerEpochDay = initialDate.toEpochDay(),
                currentOdometerKm = 12,
            ),
            listOf(MaintenanceScheduleEntity(motorcycleId = 0, name = "Engine oil")),
        )

        assertEquals(initialDate.toEpochDay(), repository.get(id)?.initialOdometerEpochDay)
        assertEquals(initialDate.toEpochDay(), database.odometerDao().latest(id)?.recordedEpochDay)
        assertEquals("Engine oil", database.maintenanceDao().getAllForMotorcycle(id).single().name)
    }

    @Test
    fun motorcycleRepository_rejectsInitialDateAfterExistingHistory() = runTest {
        val id = repository.create(
            MotorcycleEntity(
                name = "Daily bike",
                manufacturer = "Honda",
                model = "Click",
                initialOdometerKm = 10,
                initialOdometerEpochDay = 19_990,
                currentOdometerKm = 10,
            ),
            emptyList(),
        )
        assertEquals(
            OdometerValidation.Valid,
            OdometerRepository(database, OdometerCalculator()).addReading(id, 20, 20_000, "", false),
        )

        val failure = runCatching {
            repository.update(requireNotNull(repository.get(id)).copy(initialOdometerEpochDay = 20_001))
        }

        assertTrue(failure.isFailure)
        assertEquals(19_990L, repository.get(id)?.initialOdometerEpochDay)
        assertEquals(20L, repository.get(id)?.currentOdometerKm)
    }

    @Test
    fun historyRepositories_updateDeleteAndRecalculateDependencies() = runTest {
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Daily bike", manufacturer = "Honda", model = "BeAT",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val expenses = ExpenseRepository(database.expenseDao())
        val expenseId = expenses.add(ExpenseEntity(motorcycleId = motorcycleId, dateEpochDay = 1, category = "OTHER", amountCentavos = 100))
        val expense = expenses.observe(motorcycleId).first().single().copy(id = expenseId, amountCentavos = 250)
        expenses.update(expense)
        assertEquals(250L, expenses.observe(motorcycleId).first().single().amountCentavos)
        expenses.delete(expense)
        assertEquals(emptyList<ExpenseEntity>(), expenses.observe(motorcycleId).first())

        val fuel = FuelRepository(database)
        val fuelId = fuel.save(
            FuelEntryEntity(
                motorcycleId = motorcycleId, dateEpochDay = 2, odometerKm = 10, litres = 2.0,
                pricePerLitreCentavos = 7_000, totalCostCentavos = 14_000, fullTank = true,
            ),
        )
        val fill = fuel.observe(motorcycleId).first().single().copy(id = fuelId, dateEpochDay = 3, odometerKm = 20)
        fuel.save(fill)
        assertEquals(20L, repository.get(motorcycleId)?.currentOdometerKm)
        fuel.delete(fill)
        assertEquals(1L, repository.get(motorcycleId)?.currentOdometerKm)

        val problems = ProblemRepository(database)
        val problemId = problems.save(
            ProblemLogEntity(motorcycleId = motorcycleId, dateEpochDay = 2, severity = "LOW", symptom = "Noise"),
        )
        val problem = problems.observe(motorcycleId).first().single().copy(id = problemId, symptom = "CVT noise")
        problems.save(problem)
        assertEquals("CVT noise", problems.observe(motorcycleId).first().single().symptom)
        problems.delete(problem)
        assertEquals(emptyList<ProblemLogEntity>(), problems.observe(motorcycleId).first())

        val scheduleId = database.maintenanceDao().insert(
            MaintenanceScheduleEntity(motorcycleId = motorcycleId, name = "Oil", intervalKm = 1_000, intervalDays = 30),
        )
        val services = ServiceRepository(database)
        val serviceId = services.add(
            ServiceRecordEntity(motorcycleId = motorcycleId, serviceEpochDay = 4, odometerKm = 30),
            setOf(scheduleId),
            emptyList(),
        )
        val service = services.observe(motorcycleId).first().single().copy(id = serviceId, serviceEpochDay = 5, odometerKm = 40)
        services.update(service, setOf(scheduleId), emptyList())
        assertEquals(40L, repository.get(motorcycleId)?.currentOdometerKm)
        assertEquals(1_040L, database.maintenanceDao().getById(scheduleId)?.nextDueOdometerKm)
        assertEquals(35L, database.maintenanceDao().getById(scheduleId)?.nextDueEpochDay)
        services.delete(service)
        assertEquals(1L, repository.get(motorcycleId)?.currentOdometerKm)
        assertEquals(null, database.maintenanceDao().getById(scheduleId)?.lastServiceOdometerKm)
    }

    @Test
    fun generatedOdometerReading_deletesBySourceWithoutRemovingMatchingManualHistory() = runTest {
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Daily bike", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        database.odometerDao().insert(
            OdometerEntryEntity(
                motorcycleId = motorcycleId,
                readingKm = 100,
                recordedAtEpochMillis = 0,
                recordedEpochDay = 21_000,
                note = "Fuel entry",
            ),
        )
        val fuel = FuelRepository(database)
        val fuelId = fuel.save(
            FuelEntryEntity(
                motorcycleId = motorcycleId,
                dateEpochDay = 21_000,
                odometerKm = 100,
                litres = 2.0,
                pricePerLitreCentavos = 6_000,
                totalCostCentavos = 12_000,
                fullTank = true,
            ),
        )
        val linked = requireNotNull(database.odometerDao().getBySource("FUEL", fuelId))
        assertTrue(runCatching { OdometerRepository(database, OdometerCalculator()).deleteReading(linked) }.isFailure)
        val otherMotorcycleId = repository.add(
            MotorcycleEntity(
                name = "Other bike", manufacturer = "Yamaha", model = "NMAX",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val fill = fuel.observe(motorcycleId).first().single()
        assertTrue(runCatching { fuel.save(fill.copy(motorcycleId = otherMotorcycleId)) }.isFailure)
        assertEquals(motorcycleId, fuel.observe(motorcycleId).first().single().motorcycleId)

        fuel.delete(fill)

        val remaining = database.odometerDao().getForMotorcycle(motorcycleId)
        assertEquals(1, remaining.size)
        assertEquals(null, remaining.single().sourceType)
        assertEquals("Fuel entry", remaining.single().note)
    }

    @Test
    fun generatedReadings_requireCorrectionBeforeSavingFuelOrService() = runTest {
        val bikeId = repository.add(
            MotorcycleEntity(name = "Daily", manufacturer = "Honda", model = "Click", initialOdometerKm = 1, currentOdometerKm = 1),
        )
        val odometer = OdometerRepository(database, OdometerCalculator())
        odometer.addReading(bikeId, 100, 21_000, "", false)
        odometer.addReading(bikeId, 200, 21_002, "", false)
        val fuel = FuelRepository(database)
        val entry = FuelEntryEntity(
            motorcycleId = bikeId, dateEpochDay = 21_001, odometerKm = 250, litres = 2.0,
            pricePerLitreCentavos = 6_000, totalCostCentavos = 12_000, fullTank = true,
        )

        val conflict = runCatching { fuel.save(entry) }.exceptionOrNull() as OdometerCorrectionRequired
        assertEquals(OdometerValidation.CorrectionRequired(100, 200), conflict.conflict)
        assertTrue(fuel.observe(bikeId).first().isEmpty())
        assertEquals(2, database.odometerDao().getForMotorcycle(bikeId).size)
        val fuelId = fuel.save(entry, conflict.conflict)
        val reading = requireNotNull(database.odometerDao().getBySource("FUEL", fuelId))
        assertTrue(reading.isCorrection)
        fuel.save(entry.copy(id = fuelId, odometerKm = 150))
        val updated = requireNotNull(database.odometerDao().getBySource("FUEL", fuelId))
        assertEquals(reading.id, updated.id)
        assertEquals(false, updated.isCorrection)

        val services = ServiceRepository(database)
        val service = ServiceRecordEntity(motorcycleId = bikeId, serviceEpochDay = 21_001, odometerKm = 160)
        val scheduleId = database.maintenanceDao().insert(MaintenanceScheduleEntity(motorcycleId = bikeId, name = "Oil"))
        val serviceId = services.add(service, setOf(scheduleId), emptyList())
        val linked = requireNotNull(database.odometerDao().getBySource("SERVICE", serviceId))
        val edit = service.copy(id = serviceId, odometerKm = 140)
        val editConflict = runCatching {
            services.update(edit, setOf(scheduleId), emptyList())
        }.exceptionOrNull() as OdometerCorrectionRequired
        assertEquals(OdometerValidation.CorrectionRequired(150, 200), editConflict.conflict)
        assertEquals(160L, services.observe(bikeId).first().single().odometerKm)
        assertEquals(160L, database.maintenanceDao().getById(scheduleId)?.lastServiceOdometerKm)
        services.update(edit, setOf(scheduleId), emptyList(), editConflict.conflict)
        val corrected = requireNotNull(database.odometerDao().getBySource("SERVICE", serviceId))
        assertEquals(linked.id, corrected.id)
        assertTrue(corrected.isCorrection)
    }

    @Test
    fun legacyFuelAndServiceChanges_preserveUnlinkedReadings() = runTest {
        val bikeId = repository.add(
            MotorcycleEntity(name = "Daily", manufacturer = "Honda", model = "Click", initialOdometerKm = 1, currentOdometerKm = 1),
        )
        val manualFuelId = database.odometerDao().insert(
            OdometerEntryEntity(motorcycleId = bikeId, readingKm = 100, recordedAtEpochMillis = 0, recordedEpochDay = 21_000, note = "Fuel entry"),
        )
        val manualServiceId = database.odometerDao().insert(
            OdometerEntryEntity(motorcycleId = bikeId, readingKm = 120, recordedAtEpochMillis = 0, recordedEpochDay = 21_001, note = "Service record"),
        )
        val entry = FuelEntryEntity(
            motorcycleId = bikeId, dateEpochDay = 21_000, odometerKm = 100, litres = 2.0,
            pricePerLitreCentavos = 6_000, totalCostCentavos = 12_000, fullTank = true,
        )
        val fuelId = database.fuelDao().insert(entry)
        val service = ServiceRecordEntity(motorcycleId = bikeId, serviceEpochDay = 21_001, odometerKm = 120)
        val serviceId = database.serviceDao().insert(service)
        val fuel = FuelRepository(database)
        val services = ServiceRepository(database)

        fuel.delete(entry.copy(id = fuelId))
        val edited = service.copy(id = serviceId, odometerKm = 130)
        services.update(edited, emptySet(), emptyList())
        services.delete(edited)

        assertEquals(listOf(manualFuelId, manualServiceId), database.odometerDao().getForMotorcycle(bikeId).map { it.id })
    }

    @Test
    fun problemRepository_preservesMediaAndValidatesLinkedRepair() = runTest {
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Daily bike", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val otherMotorcycleId = repository.add(
            MotorcycleEntity(
                name = "Other bike", manufacturer = "Yamaha", model = "NMAX",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val services = ServiceRepository(database)
        val repairId = services.add(
            ServiceRecordEntity(motorcycleId = motorcycleId, serviceEpochDay = 21_001, odometerKm = 110),
            emptySet(),
            emptyList(),
        )
        val otherRepairId = services.add(
            ServiceRecordEntity(motorcycleId = otherMotorcycleId, serviceEpochDay = 21_001, odometerKm = 110),
            emptySet(),
            emptyList(),
        )
        val problems = ProblemRepository(database)
        val mediaUri = "content://example/problem-photo"
        val problemId = problems.save(
            ProblemLogEntity(
                motorcycleId = motorcycleId,
                dateEpochDay = 21_000,
                severity = "HIGH",
                symptom = "Rattle",
                mediaUri = mediaUri,
                serviceRecordId = repairId,
            ),
        )
        val saved = problems.observe(motorcycleId).first().single().copy(
            id = problemId,
            resolved = true,
            resolution = "Fastener replaced",
        )
        problems.save(saved)
        assertEquals(mediaUri, database.attachmentDao().getForOwner("PROBLEM", problemId).single().uri)

        val invalid = runCatching { problems.save(saved.copy(serviceRecordId = otherRepairId)) }
        assertTrue(invalid.isFailure)
        assertEquals(repairId, problems.observe(motorcycleId).first().single().serviceRecordId)

        services.delete(requireNotNull(database.serviceDao().getById(repairId)))
        assertEquals(null, problems.observe(motorcycleId).first().single().serviceRecordId)
        assertEquals(mediaUri, database.attachmentDao().getForOwner("PROBLEM", problemId).single().uri)
    }

    @Test
    fun serviceRepository_rejectsScheduleFromAnotherMotorcycle() = runTest {
        val first = repository.add(
            MotorcycleEntity(
                name = "First", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val second = repository.add(
            MotorcycleEntity(
                name = "Second", manufacturer = "Yamaha", model = "NMAX",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val secondSchedule = database.maintenanceDao().insert(
            MaintenanceScheduleEntity(motorcycleId = second, name = "Belt"),
        )

        val failure = runCatching {
            ServiceRepository(database).add(
                ServiceRecordEntity(motorcycleId = first, serviceEpochDay = 20_000, odometerKm = 10),
                setOf(secondSchedule),
                emptyList(),
            )
        }

        assertTrue(failure.isFailure)
        assertEquals(emptyList<ServiceRecordEntity>(), ServiceRepository(database).observe(first).first())
    }

    @Test
    fun backupRestore_upgradesVersionOneMotorcycles() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        BackupRepository(context, database).restoreJsonText(
            """
            {
              "format":"MotoCare backup",
              "schemaVersion":1,
              "tables":{"motorcycles":[{
                "id":7,"name":"Legacy bike","manufacturer":"Honda","model":"Click","variant":"",
                "year":null,"purchaseDateEpochDay":null,"initialOdometerKm":12,"currentOdometerKm":20,
                "plateNumber":"","engineNumber":"","chassisNumber":"","registrationExpiryEpochDay":null,
                "insuranceExpiryEpochDay":null,"isFinanced":1,"notes":"","photoUri":null,"archived":0,
                "createdAtEpochMillis":0
              }]}
            }
            """.trimIndent(),
        )

        val restored = requireNotNull(repository.get(7))
        assertEquals("FINANCED", restored.purchaseType)
        assertEquals(null, restored.purchasePriceCentavos)
        assertEquals("", restored.seller)
        assertEquals(false, restored.secondHand)
        assertEquals("UNKNOWN", restored.driveType)
        assertEquals("UNKNOWN", restored.coolingType)
    }

    @Test
    fun backupRestore_rollsBackWhenAnyRowIsInvalid() = runTest {
        val existingId = repository.add(
            MotorcycleEntity(
                name = "Keep me", manufacturer = "Honda", model = "BeAT",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val context = ApplicationProvider.getApplicationContext<Context>()
        val failure = runCatching {
            BackupRepository(context, database).restoreJsonText(
                """
                {
                  "format":"MotoCare backup",
                  "schemaVersion":2,
                  "tables":{"motorcycles":[{"id":9,"name":null}]}
                }
                """.trimIndent(),
            )
        }

        assertEquals(true, failure.isFailure)
        assertEquals("Keep me", repository.get(existingId)?.name)
    }

    @Test
    fun backupRestore_upgradesVersionThreeOdometerDates() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        BackupRepository(context, database).restoreJsonText(
            """
            {
              "format":"MotoCare backup",
              "schemaVersion":3,
              "tables":{
                "motorcycles":[{
                  "id":3,"name":"Legacy","manufacturer":"Honda","model":"Click","variant":"","year":null,
                  "purchaseDateEpochDay":20650,"purchaseType":"CASH","purchasePriceCentavos":null,"seller":"",
                  "secondHand":0,"driveType":"BELT","coolingType":"LIQUID","initialOdometerKm":10,
                  "currentOdometerKm":40,"plateNumber":"","engineNumber":"","chassisNumber":"",
                  "registrationExpiryEpochDay":null,"insuranceExpiryEpochDay":null,"isFinanced":0,
                  "notes":"","photoUri":null,"archived":0,"createdAtEpochMillis":0
                }],
                "odometer_entries":[{
                  "id":4,"motorcycleId":3,"readingKm":40,"recordedAtEpochMillis":1784131200000,
                  "note":"Reading","isCorrection":0
                }]
              }
            }
            """.trimIndent(),
        )

        assertEquals(20650L, repository.get(3)?.initialOdometerEpochDay)
        assertNotNull(database.odometerDao().latest(3)?.recordedEpochDay)
    }

    @Test
    fun backupVersionFive_roundTripsRecordsAndAttachmentReferences() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val motorcycleId = repository.create(
            MotorcycleEntity(
                name = "Backup bike",
                manufacturer = "Honda",
                model = "Click",
                initialOdometerKm = 10,
                initialOdometerEpochDay = 20_000,
                currentOdometerKm = 10,
            ),
            emptyList(),
        )
        val serviceId = ServiceRepository(database).add(
            ServiceRecordEntity(motorcycleId = motorcycleId, serviceEpochDay = 20_001, odometerKm = 20),
            emptySet(),
            listOf("content://example/receipt", "content://example/receipt"),
        )
        assertEquals(1, database.attachmentDao().getForOwner("SERVICE_RECORD", serviceId).size)
        val file = File.createTempFile("motocare-backup-", ".json", context.cacheDir)
        val uri = Uri.fromFile(file)
        val backups = BackupRepository(context, database)

        try {
            backups.writeJson(uri)
            assertTrue(file.readText().contains("\"schemaVersion\": 6"))
            backups.restoreJson(uri)

            assertEquals("Backup bike", repository.get(motorcycleId)?.name)
            assertEquals(20_000L, repository.get(motorcycleId)?.initialOdometerEpochDay)
            assertEquals(
                "content://example/receipt",
                database.attachmentDao().getForOwner("SERVICE_RECORD", serviceId).single().uri,
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun backupRestore_preservesVersionFourHistoryAndRepairLinks() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Legacy backup bike", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val fuelId = FuelRepository(database).save(
            FuelEntryEntity(
                motorcycleId = motorcycleId, dateEpochDay = 21_000, odometerKm = 100,
                litres = 2.0, pricePerLitreCentavos = 6_000, totalCostCentavos = 12_000, fullTank = true,
            ),
        )
        val serviceId = ServiceRepository(database).add(
            ServiceRecordEntity(motorcycleId = motorcycleId, serviceEpochDay = 21_001, odometerKm = 110),
            emptySet(),
            emptyList(),
        )
        val problemId = ProblemRepository(database).save(
            ProblemLogEntity(
                motorcycleId = motorcycleId,
                dateEpochDay = 21_000,
                severity = "MEDIUM",
                symptom = "Noise",
                serviceRecordId = serviceId,
            ),
        )
        val file = File.createTempFile("motocare-v4-backup-", ".json", context.cacheDir)
        val backups = BackupRepository(context, database)
        try {
            backups.writeJson(Uri.fromFile(file))
            val legacy = JSONObject(file.readText()).put("schemaVersion", 4)
            val odometers = legacy.getJSONObject("tables").getJSONArray("odometer_entries")
            repeat(odometers.length()) { index ->
                odometers.getJSONObject(index).remove("sourceType")
                odometers.getJSONObject(index).remove("sourceId")
            }

            backups.restoreJsonText(legacy.toString())

            assertEquals(null, database.odometerDao().getBySource("FUEL", fuelId))
            assertEquals(null, database.odometerDao().getBySource("SERVICE", serviceId))
            assertEquals(listOf(100L, 110L), database.odometerDao().getForMotorcycle(motorcycleId).map { it.readingKm })
            assertEquals(serviceId, ProblemRepository(database).observe(motorcycleId).first().single { it.id == problemId }.serviceRecordId)
        } finally {
            file.delete()
        }
    }

    @Test
    fun backupRestore_rejectsAttachmentsWithoutMatchingOwners() = runTest {
        val existingId = repository.add(
            MotorcycleEntity(
                name = "Keep me",
                manufacturer = "Honda",
                model = "BeAT",
                initialOdometerKm = 1,
                currentOdometerKm = 1,
            ),
        )
        val context = ApplicationProvider.getApplicationContext<Context>()

        val failure = runCatching {
            BackupRepository(context, database).restoreJsonText(
                """
                {
                  "format":"MotoCare backup",
                  "schemaVersion":4,
                  "tables":{
                    "attachment_references":[{
                      "id":1,"ownerType":"SERVICE_RECORD","ownerId":99,
                      "uri":"content://example/orphan","mediaType":"image/*"
                    }]
                  }
                }
                """.trimIndent(),
            )
        }

        assertTrue(failure.isFailure)
        assertEquals("Keep me", repository.get(existingId)?.name)
    }

    @Test
    fun portableBackup_roundTripsAccessibleReceiptAndProvidesPreview() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Portable bike", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val receipt = File.createTempFile("motocare-receipt-", ".txt", context.cacheDir)
        val backup = File.createTempFile("motocare-portable-", ".zip", context.cacheDir)
        receipt.outputStream().use { it.write("receipt contents".toByteArray()) }
        ExpenseRepository(database.expenseDao()).add(
            ExpenseEntity(
                motorcycleId = motorcycleId,
                dateEpochDay = 20_000,
                category = "PARKING",
                amountCentavos = 4_000,
                receiptUri = Uri.fromFile(receipt).toString(),
            ),
        )
        val backups = BackupRepository(context, database)

        try {
            val result = backups.writePortable(Uri.fromFile(backup))
            val preview = backups.inspectBackup(Uri.fromFile(backup))
            assertEquals(1, result.attachmentCount)
            assertEquals(0, result.missingAttachmentCount)
            assertEquals(1, preview.attachmentCount)
            assertEquals(1, preview.motorcycleCount)

            backups.restoreBackup(Uri.fromFile(backup), preview.kind)

            val restoredUri = requireNotNull(ExpenseRepository(database.expenseDao()).observe(motorcycleId).first().single().receiptUri)
            assertTrue(restoredUri.startsWith("content://com.motocare.app.files/"))
            val restoredText = context.contentResolver.openInputStream(Uri.parse(restoredUri))?.bufferedReader()?.use { it.readText() }
            assertEquals("receipt contents", restoredText)
        } finally {
            receipt.delete()
            backup.delete()
        }
    }

    @Test
    fun portableBackup_reportsMissingMediaAndClearsUnavailableReferenceOnRestore() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val motorcycleId = repository.add(
            MotorcycleEntity(
                name = "Portable bike", manufacturer = "Honda", model = "Click",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        ExpenseRepository(database.expenseDao()).add(
            ExpenseEntity(
                motorcycleId = motorcycleId,
                dateEpochDay = 20_000,
                category = "PARKING",
                amountCentavos = 4_000,
                receiptUri = "content://missing.motocare.test/receipt",
            ),
        )
        val backup = File.createTempFile("motocare-portable-missing-", ".zip", context.cacheDir)
        val backups = BackupRepository(context, database)

        try {
            val result = backups.writePortable(Uri.fromFile(backup))
            val preview = backups.inspectBackup(Uri.fromFile(backup))
            assertEquals(0, result.attachmentCount)
            assertEquals(1, result.missingAttachmentCount)
            assertEquals(1, preview.missingAttachmentCount)

            backups.restoreBackup(Uri.fromFile(backup), preview.kind)

            assertEquals(null, ExpenseRepository(database.expenseDao()).observe(motorcycleId).first().single().receiptUri)
        } finally {
            backup.delete()
        }
    }

    @Test
    fun portableBackup_rejectsUnsafeArchivePathWithoutReplacingData() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val existingId = repository.add(
            MotorcycleEntity(
                name = "Keep me", manufacturer = "Honda", model = "BeAT",
                initialOdometerKm = 1, currentOdometerKm = 1,
            ),
        )
        val backup = File.createTempFile("motocare-unsafe-", ".zip", context.cacheDir)
        ZipOutputStream(backup.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("../outside.txt"))
            zip.write("unsafe".toByteArray())
            zip.closeEntry()
        }

        try {
            val failure = runCatching { BackupRepository(context, database).inspectBackup(Uri.fromFile(backup)) }
            assertTrue(failure.isFailure)
            assertEquals("Keep me", repository.get(existingId)?.name)
        } finally {
            backup.delete()
        }
    }
}
