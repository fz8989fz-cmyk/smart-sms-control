package com.example.data.export

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.data.db.AppDao
import com.example.data.db.LogEntryEntity
import com.example.data.prefs.AppPreferencesRepository
import com.example.data.prefs.PoolConfig
import com.example.i18n.AppLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAtMs: Long,
    val deviceName: String,
    val devicePhoneNumber: String,
    val userPhoneNumber: String,
    val languageCode: String,
    val themeMode: String,
    val bluetoothTimeoutSec: Int,
    val wifiTimeoutSec: Int,
    val smsTimeoutSec: Int,
    val poolConfig: PoolConfig,
    val authorizedNumbers: List<String>,
    val outputNames: List<String>,
    val inputNames: List<String>
)

class ReportExporter(
    private val context: Context,
    private val dao: AppDao,
    private val prefs: AppPreferencesRepository
) {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    suspend fun exportLogsCsv(uri: Uri, logs: List<LogEntryEntity>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.appendLine("ID,Timestamp,ResponseTimestamp,Category,Source,Transport,TxID,SimSlot,Carrier,SummaryEN,SummaryFA,Delivery,Execution,ResponseTimeMs,Segments,Encoding,EstCost,Error")
                    logs.forEach { log ->
                        val row = listOf(
                            log.id.toString(),
                            dateFmt.format(Date(log.timestamp)),
                            log.responseTimestamp?.let { dateFmt.format(Date(it)) } ?: "",
                            log.category,
                            log.source,
                            log.transport,
                            log.transactionId?.toString() ?: "",
                            log.simSlot?.toString() ?: "",
                            csvEscape(log.carrierName),
                            csvEscape(log.humanSummaryEn),
                            csvEscape(log.humanSummaryFa),
                            log.deliveryStatus,
                            log.executionStatus,
                            log.responseTimeMs?.toString() ?: "",
                            log.smsSegments?.toString() ?: "",
                            log.smsEncoding ?: "",
                            csvEscape(log.estimatedCostDisplay),
                            csvEscape(log.errorDetail)
                        ).joinToString(",")
                        writer.appendLine(row)
                    }
                }
            } ?: throw IllegalStateException("Unable to open destination file")
            logs.size
        }
    }

    suspend fun exportLogsPdf(uri: Uri, logs: List<LogEntryEntity>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val titlePaint = Paint().apply {
                textSize = 16f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint().apply {
                textSize = 10f
                typeface = Typeface.MONOSPACE
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
            var canvas = page.canvas
            var y = 44f
            canvas.drawText("Smart SMS Control — Event History Report", 32f, y, titlePaint)
            y += 18f
            canvas.drawText("Generated: ${dateFmt.format(Date())}", 32f, y, bodyPaint)
            y += 22f

            logs.forEach { log ->
                if (y > pageHeight - 48) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = 40f
                }
                val line1 = "[${dateFmt.format(Date(log.timestamp))}] ${log.transport} | ${log.source} | ${log.executionStatus}"
                val line2 = "  ${log.humanSummaryEn} (Tx=${log.transactionId ?: "-"}, ${log.responseTimeMs ?: "-"}ms)"
                canvas.drawText(line1.take(92), 32f, y, bodyPaint)
                y += 13f
                canvas.drawText(line2.take(92), 32f, y, bodyPaint)
                y += 17f
            }

            doc.finishPage(page)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                doc.writeTo(out)
            } ?: throw IllegalStateException("Unable to open PDF output")
            doc.close()
            logs.size
        }
    }

    suspend fun exportBackupJson(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val s = prefs.getSettingsOnce()
            val outputs = dao.getOutputsOnce().map { it.customName }
            val inputs = dao.getInputsOnce().map { it.customName }
            val payload = BackupPayload(
                exportedAtMs = System.currentTimeMillis(),
                deviceName = s.deviceName,
                devicePhoneNumber = s.devicePhoneNumber,
                userPhoneNumber = s.userPhoneNumber,
                languageCode = s.language.code,
                themeMode = s.themeMode.name,
                bluetoothTimeoutSec = s.bluetoothTimeoutSec,
                wifiTimeoutSec = s.wifiTimeoutSec,
                smsTimeoutSec = s.smsTimeoutSec,
                poolConfig = s.poolConfig,
                authorizedNumbers = s.authorizedNumbers,
                outputNames = outputs,
                inputNames = inputs
            )
            val text = json.encodeToString(payload)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Unable to open backup destination")
            Unit
        }
    }

    suspend fun restoreBackupJson(uri: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { inp ->
                inp.bufferedReader(Charsets.UTF_8).readText()
            } ?: throw IllegalStateException("Unable to read backup file")
            val payload = json.decodeFromString<BackupPayload>(raw)
            prefs.saveDeviceInfo(payload.deviceName, payload.devicePhoneNumber, payload.userPhoneNumber)
            AppLanguage.entries.firstOrNull { it.code == payload.languageCode }?.let { prefs.setLanguage(it) }
            ThemeMode.entries.firstOrNull { it.name == payload.themeMode }?.let { prefs.setThemeMode(it) }
            prefs.saveTimeouts(payload.bluetoothTimeoutSec, payload.wifiTimeoutSec, payload.smsTimeoutSec)
            prefs.savePoolConfig(payload.poolConfig)
            prefs.saveAuthorizedNumbers(payload.authorizedNumbers)
            payload.outputNames.forEachIndexed { idx, name ->
                if (idx in 0..7) dao.updateOutputName(idx, name)
            }
            payload.inputNames.forEachIndexed { idx, name ->
                if (idx in 0..3) dao.updateInputName(idx, name)
            }
            Unit
        }
    }

    private fun csvEscape(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        return "\"$escaped\""
    }
}
