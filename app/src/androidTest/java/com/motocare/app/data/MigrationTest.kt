package com.motocare.app.data

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.motocare.app.data.local.Migrations
import com.motocare.app.data.local.MotoCareDatabase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MotoCareDatabase::class.java.canonicalName,
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun migrate5To6_preservesExpensesAndAddsEmptyCatchUpTables() {
        val name = "migration-test-5-6"
        helper.createDatabase(name, 5).use { db ->
            db.execSQL(
                """INSERT INTO motorcycles
                    (id,name,manufacturer,model,variant,purchaseType,seller,secondHand,driveType,coolingType,
                    initialOdometerKm,currentOdometerKm,plateNumber,engineNumber,chassisNumber,isFinanced,notes,archived,createdAtEpochMillis)
                    VALUES (1,'Bike','Honda','Click','','CASH','',0,'BELT','LIQUID',1,100,'','','',0,'',0,0)""",
            )
            db.execSQL(
                """INSERT INTO expenses (motorcycleId,dateEpochDay,category,amountCentavos,description,paymentMethod,vendor)
                    VALUES (1,21000,'PARKING',4000,'Parking','','')""",
            )
        }
        helper.runMigrationsAndValidate(name, 6, true, Migrations.MIGRATION_5_6).use { db ->
            db.query("SELECT amountCentavos FROM expenses").use {
                it.moveToFirst()
                assertEquals(4_000L, it.getLong(0))
            }
            db.query("SELECT (SELECT COUNT(*) FROM parking_estimates) + (SELECT COUNT(*) FROM fuel_history_gaps)").use {
                it.moveToFirst()
                assertEquals(0, it.getInt(0))
            }
        }
    }

    @Test
    fun migrate1To2_preservesMotorcycleAndAddsOwnershipFields() {
        val databaseName = "migration-test-1-2"
        helper.createDatabase(databaseName, 1).apply {
            execSQL(
                """INSERT INTO motorcycles
                    (id,name,manufacturer,model,variant,year,purchaseDateEpochDay,initialOdometerKm,currentOdometerKm,
                    plateNumber,engineNumber,chassisNumber,registrationExpiryEpochDay,insuranceExpiryEpochDay,isFinanced,
                    notes,photoUri,archived,createdAtEpochMillis)
                    VALUES (1,'Click','Honda','Click125','',NULL,NULL,1,1,'','','',NULL,NULL,1,'',NULL,0,0)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(databaseName, 2, true, Migrations.MIGRATION_1_2).use { db ->
            db.query("SELECT purchaseType,purchasePriceCentavos,seller,secondHand FROM motorcycles WHERE id=1").use { cursor ->
                cursor.moveToFirst()
                assertEquals("FINANCED", cursor.getString(0))
                assertEquals(true, cursor.isNull(1))
                assertEquals("", cursor.getString(2))
                assertEquals(0, cursor.getInt(3))
            }
        }
    }

    @Test
    fun migrate2To3_preservesMotorcycleAndAddsEquipmentProfile() {
        val databaseName = "migration-test-2-3"
        helper.createDatabase(databaseName, 2).apply {
            execSQL(
                """INSERT INTO motorcycles
                    (id,name,manufacturer,model,variant,year,purchaseDateEpochDay,purchaseType,purchasePriceCentavos,
                    seller,secondHand,initialOdometerKm,currentOdometerKm,plateNumber,engineNumber,chassisNumber,
                    registrationExpiryEpochDay,insuranceExpiryEpochDay,isFinanced,notes,photoUri,archived,createdAtEpochMillis)
                    VALUES (1,'NMAX','Yamaha','NMAX','',NULL,NULL,'CASH',NULL,'',0,1,1,'','','',NULL,NULL,0,'',NULL,0,0)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(databaseName, 3, true, Migrations.MIGRATION_2_3).use { db ->
            db.query("SELECT name,driveType,coolingType FROM motorcycles WHERE id=1").use { cursor ->
                cursor.moveToFirst()
                assertEquals("NMAX", cursor.getString(0))
                assertEquals("UNKNOWN", cursor.getString(1))
                assertEquals("UNKNOWN", cursor.getString(2))
            }
        }
    }

    @Test
    fun migrate3To4_addsDateOnlyOdometerFieldsWithoutLosingHistory() {
        val databaseName = "migration-test-3-4"
        helper.createDatabase(databaseName, 3).apply {
            execSQL(
                """INSERT INTO motorcycles
                    (id,name,manufacturer,model,variant,year,purchaseDateEpochDay,purchaseType,purchasePriceCentavos,
                    seller,secondHand,driveType,coolingType,initialOdometerKm,currentOdometerKm,plateNumber,engineNumber,
                    chassisNumber,registrationExpiryEpochDay,insuranceExpiryEpochDay,isFinanced,notes,photoUri,archived,
                    createdAtEpochMillis)
                    VALUES (1,'Click','Honda','Click125','',NULL,20650,'CASH',NULL,'',0,'BELT','LIQUID',10,40,'','','',
                    NULL,NULL,0,'',NULL,0,0)
                """.trimIndent(),
            )
            execSQL(
                """INSERT INTO odometer_entries
                    (id,motorcycleId,readingKm,recordedAtEpochMillis,note,isCorrection)
                    VALUES (1,1,40,1784131200000,'Reading',0)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(databaseName, 4, true, Migrations.MIGRATION_3_4).use { db ->
            db.query("SELECT initialOdometerEpochDay FROM motorcycles WHERE id=1").use { cursor ->
                cursor.moveToFirst()
                assertEquals(20650L, cursor.getLong(0))
            }
            db.query("SELECT readingKm,recordedEpochDay FROM odometer_entries WHERE id=1").use { cursor ->
                cursor.moveToFirst()
                assertEquals(40L, cursor.getLong(0))
                assertEquals(false, cursor.isNull(1))
            }
        }
    }

    @Test
    fun migrate4To5_preservesUnlinkedReadingsAndProtectsRepairRelationships() {
        val databaseName = "migration-test-4-5"
        helper.createDatabase(databaseName, 4).apply {
            execSQL(
                """INSERT INTO motorcycles
                    (id,name,manufacturer,model,variant,year,purchaseDateEpochDay,purchaseType,purchasePriceCentavos,
                    seller,secondHand,driveType,coolingType,initialOdometerKm,initialOdometerEpochDay,currentOdometerKm,
                    plateNumber,engineNumber,chassisNumber,registrationExpiryEpochDay,insuranceExpiryEpochDay,isFinanced,
                    notes,photoUri,archived,createdAtEpochMillis)
                    VALUES
                    (1,'Click','Honda','Click125','',NULL,NULL,'CASH',NULL,'',0,'BELT','LIQUID',1,NULL,100,'','','',NULL,NULL,0,'',NULL,0,0),
                    (2,'NMAX','Yamaha','NMAX','',NULL,NULL,'CASH',NULL,'',0,'BELT','LIQUID',1,NULL,100,'','','',NULL,NULL,0,'',NULL,0,0)
                """.trimIndent(),
            )
            execSQL(
                """INSERT INTO fuel_entries
                    (id,motorcycleId,dateEpochDay,odometerKm,litres,pricePerLitreCentavos,totalCostCentavos,fullTank,station,notes)
                    VALUES (20,1,21000,100,2.0,6000,12000,1,'','')
                """.trimIndent(),
            )
            execSQL(
                """INSERT INTO service_records
                    (id,motorcycleId,serviceEpochDay,odometerKm,dealerOrMechanic,labourCostCentavos,partsCostCentavos,
                    partsReplaced,notes,nextRecommendedEpochDay,nextRecommendedOdometerKm)
                    VALUES (10,1,21001,110,'Shop',0,0,'','',NULL,NULL),
                           (11,2,21001,110,'Other shop',0,0,'','',NULL,NULL)
                """.trimIndent(),
            )
            execSQL(
                """INSERT INTO odometer_entries
                    (id,motorcycleId,readingKm,recordedAtEpochMillis,recordedEpochDay,note,isCorrection)
                    VALUES (1,1,100,0,21000,'Fuel entry',0),
                           (2,1,100,0,21000,'Fuel entry',0),
                           (3,1,110,0,21001,'Service record',0)
                """.trimIndent(),
            )
            execSQL(
                """INSERT INTO problem_logs
                    (id,motorcycleId,dateEpochDay,odometerKm,severity,symptom,description,mediaUri,resolved,resolution,serviceRecordId)
                    VALUES (30,1,21000,100,'LOW','Noise','',NULL,1,'Fixed',10),
                           (31,1,21000,100,'LOW','Rattle','',NULL,1,'Fixed',11)
                """.trimIndent(),
            )
            close()
        }

        helper.runMigrationsAndValidate(databaseName, 5, true, Migrations.MIGRATION_4_5).use { db ->
            db.query("SELECT id,sourceType,sourceId FROM odometer_entries ORDER BY id").use { cursor ->
                cursor.moveToFirst()
                assertEquals(1L, cursor.getLong(0))
                assertEquals(true, cursor.isNull(1))
                cursor.moveToNext()
                assertEquals(2L, cursor.getLong(0))
                assertEquals(true, cursor.isNull(1))
                cursor.moveToNext()
                assertEquals(3L, cursor.getLong(0))
                assertEquals(true, cursor.isNull(1))
                assertEquals(true, cursor.isNull(2))
            }
            db.query("SELECT serviceRecordId FROM problem_logs WHERE id=30").use { cursor ->
                cursor.moveToFirst()
                assertEquals(10L, cursor.getLong(0))
            }
            db.query("SELECT serviceRecordId FROM problem_logs WHERE id=31").use { cursor ->
                cursor.moveToFirst()
                assertEquals(true, cursor.isNull(0))
            }
            db.execSQL("PRAGMA foreign_keys=ON")
            db.execSQL("DELETE FROM service_records WHERE id=10")
            db.query("SELECT serviceRecordId FROM problem_logs WHERE id=30").use { cursor ->
                cursor.moveToFirst()
                assertEquals(true, cursor.isNull(0))
            }
        }
    }
}
