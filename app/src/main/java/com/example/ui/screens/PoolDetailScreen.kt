package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.prefs.PoolConfig
import com.example.i18n.LocalStrings
import com.example.ui.MainViewModel
import com.example.ui.components.AnimatedPoolTankCanvas

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PoolDetailScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val s = LocalStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val telemetry by viewModel.poolTelemetry.collectAsStateWithLifecycle()
    val cfg = settings.poolConfig

    var lengthStr by remember(cfg) { mutableStateOf(cfg.lengthMeters.toString()) }
    var widthStr by remember(cfg) { mutableStateOf(cfg.widthMeters.toString()) }
    var depthStr by remember(cfg) { mutableStateOf(cfg.depthMeters.toString()) }
    var overflowStr by remember(cfg) { mutableStateOf(cfg.overflowBelowEdgeCm.toString()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.poolDetails) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.sensorModel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(MaterialTheme.shapes.large)
                    ) {
                        AnimatedPoolTankCanvas(
                            fillFraction = (telemetry.fillPercentage ?: 0f) / 100f,
                            alertState = telemetry.alertState,
                            modifier = Modifier.fillMaxSize()
                        )
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = telemetry.fillPercentage?.let { "%.1f%%".format(it) } ?: "--%",
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = telemetry.latestWaterLevelCm?.let { "${"%.1f".format(it)} cm / ${cfg.maxWaterHeightCm.toInt()} cm" }
                                    ?: s.insufficientHistory,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    Text(
                        "${s.estimatedFillTime}: ${telemetry.estimatedFillMinutes?.let { "$it ${s.minUnit}" } ?: s.insufficientHistory}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "${s.estimatedEmptyTime}: ${telemetry.estimatedEmptyMinutes?.let { "$it ${s.minUnit}" } ?: s.insufficientHistory}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.poolDimensions, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = lengthStr,
                            onValueChange = { lengthStr = it },
                            label = { Text(s.lengthLabel) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = widthStr,
                            onValueChange = { widthStr = it },
                            label = { Text(s.widthLabel) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = depthStr,
                            onValueChange = { depthStr = it },
                            label = { Text(s.depthLabel) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = overflowStr,
                            onValueChange = { overflowStr = it },
                            label = { Text(s.overflowOffsetLabel) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val newCfg = PoolConfig(
                        lengthMeters = lengthStr.toFloatOrNull() ?: cfg.lengthMeters,
                        widthMeters = widthStr.toFloatOrNull() ?: cfg.widthMeters,
                        depthMeters = depthStr.toFloatOrNull() ?: cfg.depthMeters,
                        overflowBelowEdgeCm = overflowStr.toIntOrNull() ?: cfg.overflowBelowEdgeCm
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.updatePoolConfig(newCfg, sendToController = false) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.save) }
                        Button(
                            onClick = { viewModel.updatePoolConfig(newCfg, sendToController = true) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.saveSchedule) }
                    }
                }
            }
        }
    }
}
