package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.InputEntity
import com.example.data.db.OutputEntity
import com.example.i18n.LocalStrings
import com.example.protocol.DurationFormatter
import com.example.protocol.DurationUnit
import com.example.transport.TransactionStatus
import com.example.transport.TransportType
import com.example.ui.MainViewModel
import com.example.ui.components.DirectSmsStatusCard
import com.example.ui.components.PoolMonitorCard
import com.example.ui.components.TransactionFeedbackBanner
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusSuccess
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverviewScreen(
    viewModel: MainViewModel,
    onOpenOutputDetail: (Int) -> Unit,
    onOpenPoolDetail: () -> Unit,
    onSwitchConnectionMode: () -> Unit
) {
    val s = LocalStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle()
    val deviceState by viewModel.deviceState.collectAsStateWithLifecycle()
    val outputs by viewModel.outputs.collectAsStateWithLifecycle()
    val inputs by viewModel.inputs.collectAsStateWithLifecycle()
    val poolTelemetry by viewModel.poolTelemetry.collectAsStateWithLifecycle()
    val activeTx by viewModel.activeTransaction.collectAsStateWithLifecycle()
    val activeSms by viewModel.activeSmsInfo.collectAsStateWithLifecycle()
    val activeSims by viewModel.activeSimCards.collectAsStateWithLifecycle()
    val selectedSim by viewModel.selectedSim.collectAsStateWithLifecycle()

    var hasSmsPerms by remember { mutableStateOf(viewModel.smsTransport.hasDirectSmsPermissions()) }
    var quickTimerOutputIndex by remember { mutableStateOf<Int?>(null) }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        hasSmsPerms = granted.values.all { it }
        if (hasSmsPerms) {
            viewModel.refreshActiveSims()
        }
    }

    LaunchedEffect(connection.activeTransport) {
        if (connection.activeTransport == TransportType.SMS) {
            hasSmsPerms = viewModel.smsTransport.hasDirectSmsPermissions()
            if (hasSmsPerms) {
                viewModel.refreshActiveSims()
            }
        }
    }

    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Default Password Security Warning
        if (settings.isDefaultPasswordActive) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.defaultPasswordWarningTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(s.defaultPasswordWarningBody, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // Direct SMS Dispatch Status Card
        if (activeSms != null) {
            item {
                DirectSmsStatusCard(
                    info = activeSms!!,
                    onDismiss = { viewModel.clearActiveSmsInfo() }
                )
            }
        }

        // Live Transaction Feedback Banner
        if (activeTx != null) {
            item {
                TransactionFeedbackBanner(
                    transaction = activeTx,
                    onRetry = { viewModel.requestExplicitStatusRefresh() },
                    onDismiss = { viewModel.commandManager.clearActiveTransaction() }
                )
            }
        }

        // Connection & Hardware Telemetry Hero Card
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val transportIcon = when (connection.activeTransport) {
                                TransportType.BLUETOOTH -> Icons.Default.Bluetooth
                                TransportType.WIFI -> Icons.Default.Wifi
                                TransportType.SMS -> Icons.Default.Sms
                                TransportType.NONE -> Icons.Default.CellTower
                            }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    transportIcon,
                                    contentDescription = s.activeMethod,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(settings.deviceName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    text = when (connection.activeTransport) {
                                        TransportType.BLUETOOTH -> s.transportBluetooth
                                        TransportType.WIFI -> s.transportWifi
                                        TransportType.SMS -> s.transportSms
                                        TransportType.NONE -> s.transportNone
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(
                            onClick = onSwitchConnectionMode,
                            modifier = Modifier.testTag("switch_transport_button")
                        ) {
                            Icon(Icons.Default.SwapHoriz, contentDescription = s.selectAccessModeTitle)
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryChip(s.bluetoothState, connection.bluetoothStateLabel, Modifier.weight(1f))
                        TelemetryChip(s.wifiState, connection.wifiStateLabel, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryChip(s.sim800State, deviceState.sim800State, Modifier.weight(1f))
                        TelemetryChip(
                            s.gsmSignal,
                            if (deviceState.gsmSignalCsq > 0) "CSQ ${deviceState.gsmSignalCsq}/31" else "--",
                            Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryChip(
                            s.securityStatus,
                            "${if (deviceState.securityArmed) s.armed else s.disarmed} • ${if (settings.hasMasterSecret) s.encryptedV2 else s.keyNotProvisioned}",
                            Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${s.lastStatusUpdate}: ${deviceState.lastSuccessfulStatusTime?.let { timeFmt.format(Date(it)) } ?: s.never}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "${s.lastCommunication}: ${deviceState.lastSuccessfulCommTime?.let { timeFmt.format(Date(it)) } ?: s.never}" +
                                    (deviceState.lastResponseTimeMs?.let { " • ${it}${s.msUnit}" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = { viewModel.requestExplicitStatusRefresh() },
                            modifier = Modifier.testTag("refresh_status_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.refreshStatus)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        s.noAutoPollingNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (connection.activeTransport == TransportType.SMS) {
                        Spacer(Modifier.height(8.dp))
                        if (!hasSmsPerms) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = s.smsPermissionRequired,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedButton(
                                        onClick = {
                                            smsPermissionLauncher.launch(
                                                arrayOf(
                                                    Manifest.permission.SEND_SMS,
                                                    Manifest.permission.RECEIVE_SMS,
                                                    Manifest.permission.READ_PHONE_STATE
                                                )
                                            )
                                        },
                                        modifier = Modifier.testTag("overview_grant_sms_btn")
                                    ) {
                                        Text(s.grantPermission)
                                    }
                                }
                            }
                        } else if (activeSims.isEmpty()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = s.noActiveSimError,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(onClick = { viewModel.refreshActiveSims() }) {
                                        Icon(Icons.Default.Refresh, contentDescription = s.retry)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.SimCard, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                if (activeSims.size == 1) {
                                    val sim = activeSims.first()
                                    Text(
                                        text = "${s.simSlotLabel} ${sim.slotNumber} (${sim.carrierName}) • ${s.simAutoSelected}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    activeSims.forEach { sim ->
                                        FilterChip(
                                            selected = selectedSim?.subscriptionId == sim.subscriptionId,
                                            onClick = { viewModel.selectPreferredSim(sim.subscriptionId) },
                                            label = { Text("${s.simSlotLabel} ${sim.slotNumber} (${sim.carrierName})") },
                                            modifier = Modifier.testTag("overview_sim_${sim.slotNumber}_chip")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pool Monitoring Card
        item {
            PoolMonitorCard(
                telemetry = poolTelemetry,
                onClick = onOpenPoolDetail
            )
        }

        // 8 Outputs Header & Responsive Grid
        item {
            Text(
                text = s.outputsTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val columns = if (maxWidth > 680.dp) 3 else 2
                val rows = outputs.chunked(columns)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { out ->
                                val isBusy = activeTx?.outputIndex == out.index &&
                                    activeTx?.status in setOf(
                                        TransactionStatus.CREATED,
                                        TransactionStatus.SENT,
                                        TransactionStatus.EXECUTING
                                    )
                                OutputControlCard(
                                    output = out,
                                    isPending = isBusy,
                                    onTurnOn = { viewModel.sendOutputCommand(out.index, true) },
                                    onTurnOff = { viewModel.sendOutputCommand(out.index, false) },
                                    onTimerClick = { quickTimerOutputIndex = out.index },
                                    onCardClick = { onOpenOutputDetail(out.index) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // 4 Inputs Monitoring Cards
        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = s.inputsTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                inputs.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { inp ->
                            InputMonitorCard(
                                input = inp,
                                outputs = outputs,
                                timeFmt = timeFmt,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(2 - pair.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    quickTimerOutputIndex?.let { idx ->
        QuickTimerDialog(
            outputName = outputs.firstOrNull { it.index == idx }?.customName ?: "${s.outputDefaultPrefix} ${idx + 1}",
            onDismiss = { quickTimerOutputIndex = null },
            onConfirm = { turnOn, sec ->
                quickTimerOutputIndex = null
                viewModel.sendOutputCommand(idx, turnOn, sec)
            }
        )
    }
}

@Composable
private fun TelemetryChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun OutputControlCard(
    output: OutputEntity,
    isPending: Boolean,
    onTurnOn: () -> Unit,
    onTurnOff: () -> Unit,
    onTimerClick: () -> Unit,
    onCardClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    val containerColor by animateColorAsState(
        targetValue = if (output.isOn) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surface,
        label = "outputColor"
    )

    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = containerColor),
        modifier = modifier
            .testTag("output_card_${output.index}")
            .clickable(onClick = onCardClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = output.customName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "GPIO ${output.gpio} • ${if (output.isOn) s.stateOn else s.stateOff}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (output.isOn) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp)) {
                    if (isPending) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                    } else if (output.timerRemainingSec > 0 && output.timerTotalSec > 0) {
                        CircularProgressIndicator(
                            progress = { (output.timerRemainingSec.toFloat() / output.timerTotalSec.toFloat()).coerceIn(0f, 1f) },
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(30.dp)
                        )
                    } else {
                        Icon(
                            Icons.Default.PowerSettingsNew,
                            contentDescription = null,
                            tint = if (output.isOn) StatusSuccess else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            if (output.timerRemainingSec > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${s.remaining}: ${DurationFormatter.formatCountdown(output.timerRemainingSec)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = onTurnOn,
                    enabled = !isPending,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (output.isOn) StatusSuccess else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("output_${output.index}_on")
                ) {
                    Text(s.turnOn, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onTurnOff,
                    enabled = !isPending,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("output_${output.index}_off")
                ) {
                    Text(s.turnOff, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
            Spacer(Modifier.height(6.dp))
            FilledTonalButton(
                onClick = onTimerClick,
                enabled = !isPending,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("output_${output.index}_timer")
            ) {
                Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(s.timerAction, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun InputMonitorCard(
    input: InputEntity,
    outputs: List<OutputEntity>,
    timeFmt: SimpleDateFormat,
    modifier: Modifier = Modifier
) {
    val s = LocalStrings.current
    ElevatedCard(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        Icons.Default.Sensors,
                        contentDescription = null,
                        tint = if (input.isTriggered) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(input.customName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                if (input.securityZoneEnabled) {
                    Icon(Icons.Default.Security, contentDescription = s.securityZone, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${input.gpioLabel} • ${if (input.isTriggered) s.inputActive else s.inputInactive}",
                style = MaterialTheme.typography.bodySmall,
                color = if (input.isTriggered) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            val linkedName = input.linkedOutputIndex?.let { idx -> outputs.firstOrNull { it.index == idx }?.customName } ?: s.unlinked
            Text(
                text = "${s.linkedOutput}: $linkedName",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = input.lastChangeTimestamp?.let { timeFmt.format(Date(it)) } ?: s.never,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QuickTimerDialog(
    outputName: String,
    onDismiss: () -> Unit,
    onConfirm: (Boolean, Int) -> Unit
) {
    val s = LocalStrings.current
    var amountText by remember { mutableStateOf("15") }
    var unit by remember { mutableStateOf(DurationUnit.MINUTES) }
    var turnOn by remember { mutableStateOf(true) }

    val seconds = DurationFormatter.toSeconds(amountText.toIntOrNull() ?: 1, unit)
    val isPersian = LocalStrings.current.turnOn == "روشن"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${s.quickTimerTitle}: $outputName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { turnOn = true }, modifier = Modifier.weight(1f)) {
                        Text(if (turnOn) "✓ ${s.startTimedOn}" else s.startTimedOn)
                    }
                    OutlinedButton(onClick = { turnOn = false }, modifier = Modifier.weight(1f)) {
                        Text(if (!turnOn) "✓ ${s.startTimedOff}" else s.startTimedOff)
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { if (it.all(Char::isDigit)) amountText = it.take(5) },
                    label = { Text(s.durationLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        DurationUnit.SECONDS to s.secUnit,
                        DurationUnit.MINUTES to s.minUnit,
                        DurationUnit.HOURS to s.hourUnit
                    ).forEach { (u, label) ->
                        OutlinedButton(
                            onClick = { unit = u },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            Text(if (unit == u) "✓ $label" else label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Text(
                    text = "= ${DurationFormatter.formatDuration(seconds, isPersian)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(turnOn, seconds) }) {
                Text(s.confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(s.cancel)
            }
        }
    )
}
