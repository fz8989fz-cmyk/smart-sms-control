package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.LogCategory
import com.example.data.db.LogEntryEntity
import com.example.data.db.LogSource
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalStrings
import com.example.transport.TransactionStatus
import com.example.ui.MainViewModel
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    viewModel: MainViewModel,
    onOpenDiagnostics: () -> Unit
) {
    val s = LocalStrings.current
    val isPersian = LocalAppLanguage.current == AppLanguage.PERSIAN
    val logs by viewModel.logs.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedStatusFilter by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let { viewModel.exportCsv(it) } }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> uri?.let { viewModel.exportPdf(it) } }

    val filtered = remember(logs, query, selectedCategory, selectedStatusFilter) {
        logs.filter { log ->
            val matchesCat = selectedCategory == null || log.category == selectedCategory
            val matchesStatus = when (selectedStatusFilter) {
                "SUCCESS" -> log.executionStatus == TransactionStatus.EXECUTED_SUCCESS.name
                "FAILED" -> log.executionStatus in setOf(TransactionStatus.EXECUTION_FAILED.name, TransactionStatus.RESPONSE_TIMEOUT.name)
                "PENDING" -> log.executionStatus in setOf(TransactionStatus.CREATED.name, TransactionStatus.SENT.name, TransactionStatus.EXECUTING.name)
                else -> true
            }
            val matchesQ = query.isBlank() ||
                log.humanSummaryEn.contains(query, true) ||
                log.humanSummaryFa.contains(query, true) ||
                log.transport.contains(query, true) ||
                (log.transactionId?.toString()?.contains(query) == true)
            matchesCat && matchesStatus && matchesQ
        }
    }

    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(s.historyTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { viewModel.fetchEsp32History() }) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ESP32", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.testTag("open_diagnostics_button")
                    ) {
                        Icon(Icons.Default.BugReport, contentDescription = s.technicalDiagnostics, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Animated summary bar chart
        if (logs.isNotEmpty()) {
            item {
                HistoryChartCard(logs = logs)
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                label = { Text(s.searchLogsHint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("history_search_input")
            )
        }

        // Category filter chips
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val cats = listOf(
                    null to s.filterAll,
                    LogCategory.COMMAND.name to s.filterCommands,
                    LogCategory.OUTPUT_ACTIVITY.name to s.filterOutputs,
                    LogCategory.INPUT_EVENT.name to s.filterInputs,
                    LogCategory.COMMUNICATION.name to s.filterCommunication,
                    LogCategory.SECURITY.name to s.filterSecurity,
                    LogCategory.SYSTEM.name to s.filterSystem
                )
                cats.forEach { (cat, label) ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(label) }
                    )
                }
            }
        }

        // Status filter chips + Exports
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    null to s.filterAll,
                    "SUCCESS" to s.filterSuccess,
                    "FAILED" to s.filterFailed,
                    "PENDING" to s.filterPending
                ).forEach { (st, label) ->
                    FilterChip(
                        selected = selectedStatusFilter == st,
                        onClick = { selectedStatusFilter = st },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { csvLauncher.launch("smart_sms_logs_${System.currentTimeMillis()}.csv") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.exportCsv, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { pdfLauncher.launch("smart_sms_report_${System.currentTimeMillis()}.pdf") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.exportPdf, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    enabled = logs.isNotEmpty()
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = s.clearHistory, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(28.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(10.dp))
                        Text(s.noLogsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            items(filtered, key = { it.id }) { log ->
                HumanReadableLogCard(log = log, isPersian = isPersian, dateFmt = dateFmt)
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(s.clearHistory) },
            text = { Text(s.clearHistoryConfirm) },
            confirmButton = {
                Button(onClick = {
                    showClearConfirm = false
                    viewModel.clearHistory()
                }) { Text(s.delete) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
private fun HistoryChartCard(logs: List<LogEntryEntity>) {
    val s = LocalStrings.current
    val reducedMotion = rememberReducedMotion()
    val successCount = logs.count { it.executionStatus == TransactionStatus.EXECUTED_SUCCESS.name }
    val failCount = logs.count {
        it.executionStatus in setOf(TransactionStatus.EXECUTION_FAILED.name, TransactionStatus.RESPONSE_TIMEOUT.name)
    }
    val smsCount = logs.count { it.transport == "SMS" }
    val localCount = logs.count { it.transport == "BLUETOOTH" || it.transport == "WIFI" }
    val maxVal = maxOf(1, successCount, failCount, smsCount, localCount).toFloat()

    val animProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 550),
        label = "chartAnim"
    )

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${s.filterSuccess}: $successCount", style = MaterialTheme.typography.labelMedium, color = StatusSuccess)
                Text("${s.filterFailed}: $failCount", style = MaterialTheme.typography.labelMedium, color = StatusError)
                Text("BT/Wi-Fi: $localCount • SMS: $smsCount", style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.height(8.dp))
            Canvas(modifier = Modifier.fillMaxWidth().height(54.dp)) {
                val values = listOf(
                    successCount to StatusSuccess,
                    failCount to StatusError,
                    localCount to primary,
                    smsCount to secondary
                )
                val barWidth = size.width / (values.size * 2f)
                values.forEachIndexed { i, (count, color) ->
                    val frac = (count / maxVal) * animProgress
                    val barH = (size.height * frac).coerceAtLeast(4f)
                    val x = (i * 2 + 0.5f) * barWidth
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, size.height - barH),
                        size = Size(barWidth, barH),
                        cornerRadius = CornerRadius(8f, 8f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HumanReadableLogCard(
    log: LogEntryEntity,
    isPersian: Boolean,
    dateFmt: SimpleDateFormat
) {
    val s = LocalStrings.current
    val summary = if (isPersian) log.humanSummaryFa else log.humanSummaryEn
    val isOk = log.executionStatus == TransactionStatus.EXECUTED_SUCCESS.name
    val isFail = log.executionStatus in setOf(TransactionStatus.EXECUTION_FAILED.name, TransactionStatus.RESPONSE_TIMEOUT.name)

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(summary, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (log.source == LogSource.ESP32.name) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = if (log.source == LogSource.ESP32.name) s.sourceEsp32 else s.sourceAndroid,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            val simInfo = if (log.simSlot != null) {
                "${s.simSlotLabel} ${log.simSlot}" +
                    (log.carrierName.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
            } else null

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = listOfNotNull(
                        log.transport,
                        simInfo,
                        log.destination.ifBlank { null }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = dateFmt.format(Date(log.timestamp)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val statusColor = when {
                    isOk -> StatusSuccess
                    isFail -> StatusError
                    else -> MaterialTheme.colorScheme.primary
                }
                Text(
                    text = log.executionStatus,
                    style = MaterialTheme.typography.labelMedium,
                    color = statusColor,
                    fontWeight = FontWeight.SemiBold
                )
                val meta = buildList {
                    log.transactionId?.let { add("Tx #$it") }
                    log.responseTimeMs?.let { add("${it}ms") }
                    log.smsSegments?.let { add("$it SMS (${log.smsEncoding ?: "GSM-7"})") }
                    if (log.estimatedCostDisplay.isNotBlank()) add(log.estimatedCostDisplay)
                }.joinToString(" • ")
                if (meta.isNotEmpty()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (log.responseTimestamp != null) {
                Text(
                    text = "${s.lastConfirmed}: ${dateFmt.format(Date(log.responseTimestamp))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (log.errorDetail.isNotBlank()) {
                Text(log.errorDetail, style = MaterialTheme.typography.bodySmall, color = StatusError)
            }
        }
    }
}
