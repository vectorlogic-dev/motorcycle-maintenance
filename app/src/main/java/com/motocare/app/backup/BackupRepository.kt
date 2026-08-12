package com.motocare.app.backup

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.motocare.app.data.local.MotoCareDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

enum class BackupKind { JSON, PORTABLE }

data class BackupPreview(
    val kind: BackupKind,
    val exportedAt: String,
    val schemaVersion: Int,
    val recordCount: Int,
    val motorcycleCount: Int,
    val attachmentCount: Int,
    val missingAttachmentCount: Int,
)

data class PortableBackupResult(val attachmentCount: Int, val missingAttachmentCount: Int)

@Singleton
class BackupRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val database: MotoCareDatabase,
) {
    private val tables = listOf(
        "motorcycles",
        "odometer_entries",
        "maintenance_schedules",
        "service_records",
        "service_record_items",
        "expenses",
        "fuel_entries",
        "loans",
        "loan_payments",
        "registration_records",
        "insurance_records",
        "problem_logs",
        "coverage_plans",
        "attachment_references",
    )

    private suspend fun createBackupRoot(): JSONObject {
        val tableData = database.withTransaction {
            val db = database.openHelper.readableDatabase
            JSONObject().also { snapshot ->
                tables.forEach { table ->
                    db.query("SELECT * FROM $table").use { cursor -> snapshot.put(table, cursor.toJson()) }
                }
            }
        }
        return JSONObject()
            .put("format", "MotoCare backup")
            .put("schemaVersion", CURRENT_SCHEMA_VERSION)
            .put("exportedAt", Instant.now().toString())
            .put("tables", tableData)
    }

    suspend fun writeJson(uri: Uri) = withContext(Dispatchers.IO) {
        val root = createBackupRoot()
        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(root.toString(2)) }
            ?: error("Unable to open backup destination")
    }

    suspend fun inspectBackup(uri: Uri): BackupPreview = withContext(Dispatchers.IO) {
        if (isZip(uri)) inspectPortableInternal(uri) else inspectJsonText(readText(uri))
    }

    suspend fun restoreBackup(uri: Uri, kind: BackupKind) {
        when (kind) {
            BackupKind.JSON -> restoreJson(uri)
            BackupKind.PORTABLE -> restorePortable(uri)
        }
    }

    suspend fun writePortable(uri: Uri): PortableBackupResult = withContext(Dispatchers.IO) {
        val dataText = createBackupRoot().toString()
        val references = collectUriReferences(JSONObject(dataText))
        val manifest = JSONObject()
            .put("format", PORTABLE_FORMAT)
            .put("formatVersion", PORTABLE_VERSION)
            .put("schemaVersion", CURRENT_SCHEMA_VERSION)
            .put("exportedAt", Instant.now().toString())
            .put("dataFile", DATA_ENTRY)
            .put("dataSha256", dataText.byteInputStream().sha256())
            .put("records", recordCounts(JSONObject(dataText)))
        val media = JSONArray()
        val referenceJson = JSONArray()
        var copiedCount = 0
        var missingCount = 0
        var totalBytes = 0L
        val resolver = context.contentResolver
        context.contentResolver.openOutputStream(uri, "w")?.use { rawOutput ->
            ZipOutputStream(rawOutput.buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(DATA_ENTRY))
                zip.write(dataText.toByteArray())
                zip.closeEntry()
                references.groupBy(UriReference::uri).entries.forEachIndexed { index, (sourceUri, matchingReferences) ->
                    val mediaId = "media-$index"
                    val source = sourceUri.toUriSafely()
                    val displayName = source?.let(::displayName).orEmpty().ifBlank { "attachment-$index" }
                    val mimeType = source?.let(resolver::getType) ?: "application/octet-stream"
                    val temp = source?.let { copyAttachmentToTemp(it) }
                    try {
                        val available = temp != null
                        val archivePath = if (available) "media/$mediaId-${safeFileName(displayName)}" else null
                        if (temp != null && archivePath != null) {
                            totalBytes += temp.file.length()
                            require(totalBytes <= MAX_TOTAL_MEDIA_BYTES) { "Attachments exceed the portable backup size limit" }
                            zip.putNextEntry(ZipEntry(archivePath))
                            temp.file.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                            copiedCount++
                        } else {
                            missingCount++
                        }
                        media.put(
                            JSONObject()
                                .put("id", mediaId)
                                .put("available", available)
                                .put("archivePath", archivePath ?: JSONObject.NULL)
                                .put("displayName", displayName)
                                .put("mimeType", mimeType)
                                .put("size", temp?.file?.length() ?: 0)
                                .put("sha256", temp?.sha256 ?: JSONObject.NULL),
                        )
                        matchingReferences.forEach { reference ->
                            referenceJson.put(
                                JSONObject()
                                    .put("table", reference.table)
                                    .put("rowId", reference.rowId)
                                    .put("column", reference.column)
                                    .put("mediaId", mediaId),
                            )
                        }
                    } finally {
                        temp?.file?.delete()
                    }
                }
                manifest.put("media", media).put("references", referenceJson)
                zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
                zip.write(manifest.toString(2).toByteArray())
                zip.closeEntry()
            }
        } ?: error("Unable to open portable backup destination")
        PortableBackupResult(copiedCount, missingCount)
    }

    suspend fun restoreJson(uri: Uri) = withContext(Dispatchers.IO) {
        restoreJsonText(readText(uri))
    }

    private suspend fun restorePortable(uri: Uri) = withContext(Dispatchers.IO) {
        val tempBackup = copyBackupToTemp(uri)
        val restoredRoot = File(context.filesDir, "restored_media").apply { mkdirs() }
        val newMediaDirectory = File(restoredRoot, UUID.randomUUID().toString()).apply { mkdirs() }
        try {
            val validated = validatePortable(tempBackup)
            ZipFile(tempBackup).use { zip ->
                val mediaById = validated.manifest.getJSONArray("media").objects().associateBy { it.getString("id") }
                val restoredUris = mutableMapOf<String, String>()
                mediaById.forEach { (id, item) ->
                    if (!item.getBoolean("available")) return@forEach
                    val archivePath = item.getString("archivePath")
                    val entry = requireNotNull(zip.getEntry(archivePath))
                    val target = File(newMediaDirectory, safeFileName(item.getString("displayName")))
                        .uniqueFile()
                    zip.getInputStream(entry).use { input -> FileOutputStream(target).use(input::copyTo) }
                    restoredUris[id] = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.files",
                        target,
                    ).toString()
                }
                rewriteMediaReferences(validated.data, validated.manifest, restoredUris)
                restoreJsonText(validated.data.toString())
            }
            restoredRoot.listFiles()?.filter { it != newMediaDirectory }?.forEach(File::deleteRecursively)
        } catch (error: Throwable) {
            newMediaDirectory.deleteRecursively()
            throw error
        } finally {
            tempBackup.delete()
        }
    }

    internal suspend fun restoreJsonText(text: String) {
        val root = JSONObject(text)
        require(root.optString("format") == "MotoCare backup") { "Not a MotoCare backup" }
        val schemaVersion = root.optInt("schemaVersion")
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) { "Unsupported backup version" }
        val data = root.getJSONObject("tables")
        upgradeBackupData(data, schemaVersion)
        database.withTransaction {
            val db = database.openHelper.writableDatabase
            tables.asReversed().forEach { db.delete(it, null, null) }
            tables.forEach { table ->
                val rows = data.optJSONArray(table) ?: JSONArray()
                repeat(rows.length()) { index ->
                    val row = rows.getJSONObject(index)
                    val values = ContentValues()
                    row.keys().forEach { key -> values.putJson(key, row.get(key)) }
                    check(db.insert(table, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE, values) != -1L) {
                        "Could not restore $table row ${index + 1}"
                    }
                }
            }
            validateAttachmentOwners(db)
            db.query("PRAGMA foreign_key_check").use { cursor ->
                check(!cursor.moveToFirst()) { "Backup contains broken record relationships" }
            }
        }
        database.invalidationTracker.refreshAsync()
    }

    private fun validateAttachmentOwners(db: SupportSQLiteDatabase) {
        val orphanCount = db.query(
            """
            SELECT COUNT(*)
            FROM attachment_references AS attachment
            WHERE
                (attachment.ownerType = 'SERVICE_RECORD' AND NOT EXISTS (
                    SELECT 1 FROM service_records WHERE id = attachment.ownerId
                ))
                OR (attachment.ownerType = 'PROBLEM' AND NOT EXISTS (
                    SELECT 1 FROM problem_logs WHERE id = attachment.ownerId
                ))
                OR attachment.ownerType NOT IN ('SERVICE_RECORD', 'PROBLEM')
            """.trimIndent(),
        ).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getLong(0)
        }
        check(orphanCount == 0L) { "Backup contains attachments without matching records" }
    }

    private fun JSONObject.upgradeMotorcycleFromV1() {
        if (!has("purchaseType")) put("purchaseType", if (optInt("isFinanced") != 0) "FINANCED" else "UNKNOWN")
        if (!has("purchasePriceCentavos")) put("purchasePriceCentavos", JSONObject.NULL)
        if (!has("seller")) put("seller", "")
        if (!has("secondHand")) put("secondHand", false)
    }

    private fun JSONObject.upgradeMotorcycleFromV2() {
        if (!has("driveType")) put("driveType", "UNKNOWN")
        if (!has("coolingType")) put("coolingType", "UNKNOWN")
    }

    private fun JSONObject.upgradeMotorcycleFromV3() {
        if (!has("initialOdometerEpochDay")) {
            put(
                "initialOdometerEpochDay",
                if (has("purchaseDateEpochDay") && !isNull("purchaseDateEpochDay")) getLong("purchaseDateEpochDay") else JSONObject.NULL,
            )
        }
    }

    private fun JSONObject.upgradeOdometerFromV3() {
        if (!has("recordedEpochDay")) {
            val millis = optLong("recordedAtEpochMillis")
            val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
            put("recordedEpochDay", date.toEpochDay())
        }
    }

    private fun upgradeBackupData(data: JSONObject, schemaVersion: Int) {
        data.optJSONArray("motorcycles")?.objects()?.forEach { row ->
            if (schemaVersion == 1) row.upgradeMotorcycleFromV1()
            if (schemaVersion <= 2) row.upgradeMotorcycleFromV2()
            if (schemaVersion <= 3) row.upgradeMotorcycleFromV3()
        }
        val odometerRows = data.optJSONArray("odometer_entries")?.objects()?.toList().orEmpty()
        if (schemaVersion <= 3) odometerRows.forEach { it.upgradeOdometerFromV3() }
        if (schemaVersion <= 4) {
            odometerRows.forEach { row ->
                if (!row.has("sourceType")) row.put("sourceType", JSONObject.NULL)
                if (!row.has("sourceId")) row.put("sourceId", JSONObject.NULL)
            }
            backfillGeneratedOdometerSources(data, odometerRows)
            normalizeLegacyProblemLinks(data)
        }
    }

    private fun backfillGeneratedOdometerSources(data: JSONObject, odometerRows: List<JSONObject>) {
        fun linkUniqueSources(table: String, note: String, sourceType: String, dateColumn: String) {
            val sources = data.optJSONArray(table)?.objects()?.toList().orEmpty()
            sources.groupBy { source ->
                Triple(source.optLong("motorcycleId"), source.optLong(dateColumn), source.optLong("odometerKm"))
            }.filterValues { it.size == 1 }.forEach { (key, matches) ->
                odometerRows
                    .filter { row ->
                        row.isNull("sourceType") &&
                            row.optString("note") == note &&
                            row.optLong("motorcycleId") == key.first &&
                            row.optLong("recordedEpochDay") == key.second &&
                            row.optLong("readingKm") == key.third
                    }
                    .maxByOrNull { it.optLong("id") }
                    ?.apply {
                        put("sourceType", sourceType)
                        put("sourceId", matches.single().getLong("id"))
                    }
            }
        }
        linkUniqueSources("fuel_entries", "Fuel entry", "FUEL", "dateEpochDay")
        linkUniqueSources("service_records", "Service record", "SERVICE", "serviceEpochDay")
    }

    private fun normalizeLegacyProblemLinks(data: JSONObject) {
        val services = data.optJSONArray("service_records")?.objects()?.associateBy { it.optLong("id") }.orEmpty()
        data.optJSONArray("problem_logs")?.objects()?.forEach { problem ->
            if (problem.isNull("serviceRecordId")) return@forEach
            val service = services[problem.optLong("serviceRecordId")]
            if (service == null || service.optLong("motorcycleId") != problem.optLong("motorcycleId")) {
                problem.put("serviceRecordId", JSONObject.NULL)
            }
        }
    }

    private fun inspectPortableInternal(uri: Uri): BackupPreview {
        val file = copyBackupToTemp(uri)
        return try {
            val validated = validatePortable(file)
            val records = validated.manifest.getJSONObject("records")
            val media = validated.manifest.getJSONArray("media")
            BackupPreview(
                kind = BackupKind.PORTABLE,
                exportedAt = validated.manifest.getString("exportedAt"),
                schemaVersion = validated.manifest.getInt("schemaVersion"),
                recordCount = records.keys().asSequence().sumOf(records::getInt),
                motorcycleCount = records.optInt("motorcycles"),
                attachmentCount = media.objects().count { it.getBoolean("available") },
                missingAttachmentCount = media.objects().count { !it.getBoolean("available") },
            )
        } finally {
            file.delete()
        }
    }

    private fun inspectJsonText(text: String): BackupPreview {
        val root = JSONObject(text)
        require(root.optString("format") == "MotoCare backup") { "Not a MotoCare backup" }
        val schemaVersion = root.optInt("schemaVersion")
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) { "Unsupported backup version" }
        val tableData = root.getJSONObject("tables")
        val counts = tables.associateWith { tableData.optJSONArray(it)?.length() ?: 0 }
        val attachmentReferences = collectUriReferences(root)
        return BackupPreview(
            kind = BackupKind.JSON,
            exportedAt = root.optString("exportedAt", "Unknown"),
            schemaVersion = schemaVersion,
            recordCount = counts.values.sum(),
            motorcycleCount = counts["motorcycles"] ?: 0,
            attachmentCount = attachmentReferences.size,
            missingAttachmentCount = attachmentReferences.size,
        )
    }

    private fun validatePortable(file: File): ValidatedPortable = ZipFile(file).use { zip ->
        val entries = zip.entries().asSequence().toList()
        require(entries.size <= MAX_ZIP_ENTRIES) { "Backup contains too many files" }
        require(entries.map { it.name }.distinct().size == entries.size) { "Backup contains duplicate files" }
        entries.forEach { entry -> requireSafeArchivePath(entry.name) }
        val manifestEntry = requireNotNull(zip.getEntry(MANIFEST_ENTRY)) { "Portable backup manifest is missing" }
        val dataEntry = requireNotNull(zip.getEntry(DATA_ENTRY)) { "Portable backup data is missing" }
        val manifest = JSONObject(zip.readLimited(manifestEntry, MAX_MANIFEST_BYTES).decodeToString())
        require(manifest.optString("format") == PORTABLE_FORMAT) { "Not a MotoCare portable backup" }
        require(manifest.optInt("formatVersion") == PORTABLE_VERSION) { "Unsupported portable backup version" }
        require(manifest.optInt("schemaVersion") in 1..CURRENT_SCHEMA_VERSION) { "Unsupported backup schema" }
        val dataBytes = zip.readLimited(dataEntry, MAX_DATA_BYTES)
        require(dataBytes.sha256() == manifest.getString("dataSha256")) { "Backup data checksum does not match" }
        val data = JSONObject(dataBytes.decodeToString())
        inspectJsonText(data.toString())
        var totalMediaBytes = 0L
        manifest.getJSONArray("media").objects().forEach { item ->
            if (!item.getBoolean("available")) return@forEach
            val path = item.getString("archivePath")
            requireSafeArchivePath(path)
            val entry = requireNotNull(zip.getEntry(path)) { "Backup attachment is missing" }
            require(entry.size in 0..MAX_ATTACHMENT_BYTES) { "Backup attachment is too large" }
            totalMediaBytes += entry.size
            require(totalMediaBytes <= MAX_TOTAL_MEDIA_BYTES) { "Backup attachments exceed the size limit" }
            val digest = zip.getInputStream(entry).use { it.sha256(MAX_ATTACHMENT_BYTES) }
            require(digest == item.getString("sha256")) { "Backup attachment checksum does not match" }
        }
        val mediaIds = manifest.getJSONArray("media").objects().map { it.getString("id") }.toSet()
        manifest.getJSONArray("references").objects().forEach { reference ->
            require(reference.getString("table") in MEDIA_COLUMNS) { "Backup contains an unsupported media owner" }
            require(reference.getString("column") in MEDIA_COLUMNS.getValue(reference.getString("table"))) {
                "Backup contains an unsupported media field"
            }
            require(reference.getString("mediaId") in mediaIds) { "Backup contains a broken media reference" }
        }
        ValidatedPortable(manifest, data)
    }

    private fun rewriteMediaReferences(data: JSONObject, manifest: JSONObject, restoredUris: Map<String, String>) {
        val tableData = data.getJSONObject("tables")
        MEDIA_COLUMNS.forEach { (table, columns) ->
            tableData.optJSONArray(table)?.objects()?.forEach { row ->
                columns.forEach { column -> row.put(column, JSONObject.NULL) }
            }
        }
        val references = manifest.getJSONArray("references").objects().toList()
        references.forEach { reference ->
            val table = reference.getString("table")
            val rowId = reference.getLong("rowId")
            val column = reference.getString("column")
            val mediaId = reference.getString("mediaId")
            val rows = tableData.optJSONArray(table) ?: return@forEach
            val row = rows.objects().firstOrNull { it.optLong("id") == rowId } ?: return@forEach
            restoredUris[mediaId]?.let { row.put(column, it) } ?: row.put(column, JSONObject.NULL)
        }
        val attachments = tableData.optJSONArray("attachment_references") ?: return
        for (index in attachments.length() - 1 downTo 0) {
            if (attachments.getJSONObject(index).isNull("uri")) attachments.remove(index)
        }
    }

    private fun collectUriReferences(root: JSONObject): List<UriReference> {
        val tableData = root.getJSONObject("tables")
        return buildList {
            MEDIA_COLUMNS.forEach { (table, columns) ->
                tableData.optJSONArray(table)?.objects()?.forEach { row ->
                    columns.forEach { column ->
                        val uri = row.optString(column).takeIf { it.isNotBlank() && it != "null" }
                        if (uri != null) add(UriReference(table, row.getLong("id"), column, uri))
                    }
                }
            }
        }
    }

    private fun recordCounts(root: JSONObject): JSONObject {
        val tableData = root.getJSONObject("tables")
        return JSONObject().also { counts -> tables.forEach { counts.put(it, tableData.optJSONArray(it)?.length() ?: 0) } }
    }

    private fun copyBackupToTemp(uri: Uri): File {
        val target = File.createTempFile("motocare-portable-", ".zip", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyToLimited(output, MAX_BACKUP_BYTES) }
            } ?: error("Unable to open backup")
            return target
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    private fun copyAttachmentToTemp(uri: Uri): TempAttachment? = runCatching {
        val target = File.createTempFile("motocare-attachment-", null, context.cacheDir)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_ATTACHMENT_BYTES) { "Attachment is too large" }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                }
            } ?: error("Unable to open attachment")
            TempAttachment(target, digest.digest().toHex())
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }.getOrNull()

    private fun displayName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull().orEmpty()

    private fun isZip(uri: Uri): Boolean = context.contentResolver.openInputStream(uri)?.use { input ->
        input.read() == 'P'.code && input.read() == 'K'.code
    } ?: false

    private fun readText(uri: Uri): String = context.contentResolver.openInputStream(uri)?.use { input ->
        val bytes = input.readBytesLimited(MAX_DATA_BYTES)
        bytes.decodeToString()
    } ?: error("Unable to open backup")

    private fun requireSafeArchivePath(path: String) {
        require(path.isNotBlank() && !path.startsWith('/') && !path.startsWith('\\')) { "Backup contains an unsafe file path" }
        require(path.split('/', '\\').none { it == ".." || it.isBlank() }) { "Backup contains an unsafe file path" }
    }

    private fun safeFileName(value: String): String = value
        .replace(Regex("[^A-Za-z0-9._-]"), "_")
        .trim('.', '_')
        .take(80)
        .ifBlank { "attachment" }

    private fun File.uniqueFile(): File {
        if (!exists()) return this
        val base = nameWithoutExtension
        val extension = extension.takeIf(String::isNotBlank)?.let { ".$it" }.orEmpty()
        var index = 2
        while (true) {
            val candidate = File(parentFile, "$base-$index$extension")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    suspend fun writeCsv(uri: Uri, table: String) = withContext(Dispatchers.IO) {
        require(table in setOf("expenses", "fuel_entries", "service_records", "odometer_entries"))
        val db = database.openHelper.readableDatabase
        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { writer ->
            db.query("SELECT * FROM $table ORDER BY id").use { cursor ->
                writer.appendLine(cursor.columnNames.joinToString(",") { csvCell(it) })
                while (cursor.moveToNext()) {
                    writer.appendLine(cursor.columnNames.indices.joinToString(",") { index ->
                        csvCell(if (cursor.isNull(index)) "" else cursor.getString(index))
                    })
                }
            }
        } ?: error("Unable to open export destination")
    }

    private fun Cursor.toJson(): JSONArray = JSONArray().also { rows ->
        while (moveToNext()) {
            val row = JSONObject()
            columnNames.forEachIndexed { index, name ->
                val value: Any = when (getType(index)) {
                    Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                    Cursor.FIELD_TYPE_INTEGER -> getLong(index)
                    Cursor.FIELD_TYPE_FLOAT -> getDouble(index)
                    Cursor.FIELD_TYPE_STRING -> getString(index)
                    else -> error("Unsupported value in $name")
                }
                row.put(name, value)
            }
            rows.put(row)
        }
    }

    private fun ContentValues.putJson(key: String, value: Any?) {
        when (value) {
            null, JSONObject.NULL -> putNull(key)
            is Int -> put(key, value)
            is Long -> put(key, value)
            is Double -> put(key, value)
            is Boolean -> put(key, if (value) 1 else 0)
            else -> put(key, value.toString())
        }
    }

    private fun csvCell(raw: String): String {
        val protected = if (raw.firstOrNull() in listOf('=', '+', '-', '@')) "'$raw" else raw
        return "\"${protected.replace("\"", "\"\"")}\""
    }

    private data class UriReference(val table: String, val rowId: Long, val column: String, val uri: String)
    private data class TempAttachment(val file: File, val sha256: String)
    private data class ValidatedPortable(val manifest: JSONObject, val data: JSONObject)

    private companion object {
        const val CURRENT_SCHEMA_VERSION = 5
        const val PORTABLE_FORMAT = "MotoCare portable backup"
        const val PORTABLE_VERSION = 1
        const val DATA_ENTRY = "data.json"
        const val MANIFEST_ENTRY = "manifest.json"
        const val MAX_ZIP_ENTRIES = 2_000
        const val MAX_MANIFEST_BYTES = 2L * 1024 * 1024
        const val MAX_DATA_BYTES = 20L * 1024 * 1024
        const val MAX_ATTACHMENT_BYTES = 100L * 1024 * 1024
        const val MAX_TOTAL_MEDIA_BYTES = 500L * 1024 * 1024
        const val MAX_BACKUP_BYTES = MAX_DATA_BYTES + MAX_TOTAL_MEDIA_BYTES + MAX_MANIFEST_BYTES
        val MEDIA_COLUMNS = linkedMapOf(
            "motorcycles" to setOf("photoUri"),
            "expenses" to setOf("receiptUri"),
            "problem_logs" to setOf("mediaUri"),
            "attachment_references" to setOf("uri"),
        )
    }
}

private fun JSONArray.objects(): Sequence<JSONObject> = sequence {
    for (index in 0 until length()) yield(getJSONObject(index))
}

private fun String.toUriSafely(): Uri? = runCatching { toUri() }.getOrNull()

private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256").digest(this).toHex()

private fun java.io.InputStream.sha256(limit: Long = Long.MAX_VALUE): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        require(total <= limit) { "Backup entry is too large" }
        digest.update(buffer, 0, count)
    }
    return digest.digest().toHex()
}

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

private fun java.io.InputStream.copyToLimited(output: java.io.OutputStream, limit: Long) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        require(total <= limit) { "Backup file is too large" }
        output.write(buffer, 0, count)
    }
}

private fun java.io.InputStream.readBytesLimited(limit: Long): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    copyToLimited(output, limit)
    return output.toByteArray()
}

private fun ZipFile.readLimited(entry: java.util.zip.ZipEntry, limit: Long): ByteArray =
    getInputStream(entry).use { it.readBytesLimited(limit) }
