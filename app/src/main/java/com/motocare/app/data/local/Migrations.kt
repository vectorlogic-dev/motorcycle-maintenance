package com.motocare.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object Migrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE motorcycles ADD COLUMN purchaseType TEXT NOT NULL DEFAULT 'UNKNOWN'")
            db.execSQL("ALTER TABLE motorcycles ADD COLUMN purchasePriceCentavos INTEGER")
            db.execSQL("ALTER TABLE motorcycles ADD COLUMN seller TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE motorcycles ADD COLUMN secondHand INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE motorcycles SET purchaseType = CASE WHEN isFinanced = 1 THEN 'FINANCED' ELSE 'UNKNOWN' END")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE motorcycles ADD COLUMN driveType TEXT NOT NULL DEFAULT 'UNKNOWN'")
            db.execSQL("ALTER TABLE motorcycles ADD COLUMN coolingType TEXT NOT NULL DEFAULT 'UNKNOWN'")
        }
    }

    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE motorcycles ADD COLUMN initialOdometerEpochDay INTEGER")
            db.execSQL("UPDATE motorcycles SET initialOdometerEpochDay = purchaseDateEpochDay WHERE purchaseDateEpochDay IS NOT NULL")
            db.execSQL("ALTER TABLE odometer_entries ADD COLUMN recordedEpochDay INTEGER")
            db.execSQL(
                """
                UPDATE odometer_entries
                SET recordedEpochDay = CAST(
                    julianday(date(recordedAtEpochMillis / 1000, 'unixepoch', 'localtime')) -
                    julianday('1970-01-01') AS INTEGER
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS index_odometer_entries_motorcycleId_recordedEpochDay " +
                    "ON odometer_entries (motorcycleId, recordedEpochDay)",
            )
        }
    }

    val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE odometer_entries ADD COLUMN sourceType TEXT")
            db.execSQL("ALTER TABLE odometer_entries ADD COLUMN sourceId INTEGER")
            db.execSQL(
                """
                UPDATE odometer_entries AS reading
                SET sourceType = 'FUEL', sourceId = (
                    SELECT fuel.id FROM fuel_entries AS fuel
                    WHERE fuel.motorcycleId = reading.motorcycleId
                      AND fuel.odometerKm = reading.readingKm
                      AND fuel.dateEpochDay = reading.recordedEpochDay
                    ORDER BY fuel.id DESC LIMIT 1
                )
                WHERE reading.note = 'Fuel entry'
                  AND reading.id = (
                      SELECT MAX(candidate.id) FROM odometer_entries AS candidate
                      WHERE candidate.motorcycleId = reading.motorcycleId
                        AND candidate.readingKm = reading.readingKm
                        AND candidate.recordedEpochDay = reading.recordedEpochDay
                        AND candidate.note = reading.note
                  )
                  AND 1 = (
                      SELECT COUNT(*) FROM fuel_entries AS fuel
                      WHERE fuel.motorcycleId = reading.motorcycleId
                        AND fuel.odometerKm = reading.readingKm
                        AND fuel.dateEpochDay = reading.recordedEpochDay
                  )
                """.trimIndent(),
            )
            db.execSQL(
                """
                UPDATE odometer_entries AS reading
                SET sourceType = 'SERVICE', sourceId = (
                    SELECT service.id FROM service_records AS service
                    WHERE service.motorcycleId = reading.motorcycleId
                      AND service.odometerKm = reading.readingKm
                      AND service.serviceEpochDay = reading.recordedEpochDay
                    ORDER BY service.id DESC LIMIT 1
                )
                WHERE reading.note = 'Service record'
                  AND reading.id = (
                      SELECT MAX(candidate.id) FROM odometer_entries AS candidate
                      WHERE candidate.motorcycleId = reading.motorcycleId
                        AND candidate.readingKm = reading.readingKm
                        AND candidate.recordedEpochDay = reading.recordedEpochDay
                        AND candidate.note = reading.note
                  )
                  AND 1 = (
                      SELECT COUNT(*) FROM service_records AS service
                      WHERE service.motorcycleId = reading.motorcycleId
                        AND service.odometerKm = reading.readingKm
                        AND service.serviceEpochDay = reading.recordedEpochDay
                  )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_odometer_entries_sourceType_sourceId " +
                    "ON odometer_entries (sourceType, sourceId)",
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS problem_logs_v5 (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    motorcycleId INTEGER NOT NULL,
                    dateEpochDay INTEGER NOT NULL,
                    odometerKm INTEGER,
                    severity TEXT NOT NULL,
                    symptom TEXT NOT NULL,
                    description TEXT NOT NULL,
                    mediaUri TEXT,
                    resolved INTEGER NOT NULL,
                    resolution TEXT NOT NULL,
                    serviceRecordId INTEGER,
                    FOREIGN KEY(motorcycleId) REFERENCES motorcycles(id) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(serviceRecordId) REFERENCES service_records(id) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO problem_logs_v5 (
                    id, motorcycleId, dateEpochDay, odometerKm, severity, symptom, description,
                    mediaUri, resolved, resolution, serviceRecordId
                )
                SELECT
                    problem.id, problem.motorcycleId, problem.dateEpochDay, problem.odometerKm,
                    problem.severity, problem.symptom, problem.description, problem.mediaUri,
                    problem.resolved, problem.resolution,
                    CASE WHEN EXISTS (
                        SELECT 1 FROM service_records AS service
                        WHERE service.id = problem.serviceRecordId
                          AND service.motorcycleId = problem.motorcycleId
                    ) THEN problem.serviceRecordId ELSE NULL END
                FROM problem_logs AS problem
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE problem_logs")
            db.execSQL("ALTER TABLE problem_logs_v5 RENAME TO problem_logs")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_problem_logs_motorcycleId ON problem_logs (motorcycleId)")
            db.execSQL("CREATE INDEX IF NOT EXISTS index_problem_logs_serviceRecordId ON problem_logs (serviceRecordId)")
        }
    }
}
