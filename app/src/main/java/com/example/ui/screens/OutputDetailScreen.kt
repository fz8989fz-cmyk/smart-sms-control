package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalStrings
import com.example.protocol.DurationFormatter
import com.example.protocol.DurationUnit
import com.example.protocol.OutputScheduleConfig
import com.example.ui.MainViewModel
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OutputDetailScreen(
    outputIndex: Int,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val s = LocalStrings.current
    val isPersian = LocalAppLanguage.current == AppLanguage.PERSIAN
    val outputs by viewModel.outputs.collectAsStateWithLifecycle()
    val output = outputs.firstOrNull { it.index == outputIndex }

    val parsedSchedule = remember(output?.scheduleJson) {
        runCatching {
            if (!output?.scheduleJson.isNullOrBlank()) {
                Json.decodeFromString<OutputScheduleConfig>(output!!.scheduleJson)
            } else {
                OutputScheduleConfig()
            }
        }.getOrDefault(OutputScheduleConfig())
    }

    var durationText by remember { mutableStateOf("90") }
    var durationUnit by remember { mutableStateOf(DurationUnit.MINUTES) }

    var cycleEnabled by remember(parsedSchedule) { mutableStateOf(parsedSchedule.cycleEnabled) }
    var cycleOnText by remember(parsedSchedule) { mutableStateOf(parsedSchedule.cycleOnSeconds.toString()) }
    var cycleOffText by remember(parsedSchedule) { mutableStateOf(parsedSchedule.cycleOffSeconds.toString()) }
    var dailyEnabled by remember(parsedSchedule) { mutableStateOf(parsedSchedule.dailyEnabled) }
    var onTimeText by remember(parsedSchedule) { mutableStateOf(parsedSchedule.specificOnTime.ifBlank { parsedSchedule.dailyOnTime }) }
    var offTimeText by remember(parsedSchedule) { mutableStateOf(parsedSchedule.specificOffTime.ifBlank { parsedSchedule.dailyOffTime }) }
    var weeklyMask by remember(parsedSchedule) { mutableIntStateOf(parsedSchedule.weeklyDaysMask) }
    var monthlyMask by remember(parsedSchedule) { mutableIntStateOf(parsedSchedule.monthlyDaysMask) }

    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(output?.customName ?: "${s.outputDefaultPrefix} ${outputIndex + 1}") },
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
            if (output != null) {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.outputDetails, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("GPIO ${output.gpio} • ${s.lastConfirmed}: ${if (output.lastConfirmedState) s.stateOn else s.stateOff}")
                        Text("${s.lastActivation}: ${output.lastOnTimestamp?.let { dateFmt.format(Date(it)) } ?: s.never}", style = MaterialTheme.typography.bodySmall)
                        Text("${s.lastDeactivation}: ${output.lastOffTimestamp?.let { dateFmt.format(Date(it)) } ?: s.never}", style = MaterialTheme.typography.bodySmall)
                        Text("${s.lastCommand}: ${output.lastCommand.ifBlank { s.never }}", style = MaterialTheme.typography.bodySmall)
                        Text("${s.totalActivations}: ${output.totalActivations}", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            Button(onClick = { viewModel.sendOutputCommand(outputIndex, true) }, modifier = Modifier.weight(1f)) {
                                Text(s.turnOn)
                            }
                            OutlinedButton(onClick = { viewModel.sendOutputCommand(outputIndex, false) }, modifier = Modifier.weight(1f)) {
                                Text(s.turnOff)
                            }
                        }
                    }
                }
            }

            // Timed ON / OFF with automatic hour conversion (e.g. 90 min = 1.5 hours)
            val computedSec = DurationFormatter.toSeconds(durationText.toIntOrNull() ?: 1, durationUnit)
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.quickTimerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = durationText,
                        onValueChange = { if (it.all(Char::isDigit)) durationText = it.take(5) },
                        label = { Text(s.durationLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            DurationUnit.SECONDS to s.secUnit,
                            DurationUnit.MINUTES to s.minUnit,
                            DurationUnit.HOURS to s.hourUnit
                        ).forEach { (u, label) ->
                            FilterChip(
                                selected = durationUnit == u,
                                onClick = { durationUnit = u },
                                label = { Text(label) }
                            )
                        }
                    }
                    Text(
                        text = DurationFormatter.formatDuration(computedSec, isPersian),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.sendOutputCommand(outputIndex, true, computedSec) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.startTimedOn) }
                        OutlinedButton(
                            onClick = { viewModel.sendOutputCommand(outputIndex, false, computedSec) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.startTimedOff) }
                    }
                }
            }

            // Advanced Scheduling (Independent Configuration)
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.advancedScheduling, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.repeatingCycle, style = MaterialTheme.typography.titleSmall)
                        Switch(checked = cycleEnabled, onCheckedChange = { cycleEnabled = it })
                    }
                    if (cycleEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = cycleOnText,
                                onValueChange = { if (it.all(Char::isDigit)) cycleOnText = it },
                                label = { Text("${s.onDuration} (${s.secUnit})") },
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = cycleOffText,
                                onValueChange = { if (it.all(Char::isDigit)) cycleOffText = it },
                                label = { Text("${s.offDuration} (${s.secUnit})") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.dailySchedule, style = MaterialTheme.typography.titleSmall)
                        Switch(checked = dailyEnabled, onCheckedChange = { dailyEnabled = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = onTimeText,
                            onValueChange = { onTimeText = it },
                            label = { Text(s.specificOnTime) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = offTimeText,
                            onValueChange = { offTimeText = it },
                            label = { Text(s.specificOffTime) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(s.weeklySchedule, style = MaterialTheme.typography.titleSmall)
                    val weekDays = if (isPersian) {
                        listOf("ش", "ی", "د", "س", "چ", "پ", "ج")
                    } else {
                        listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        weekDays.forEachIndexed { idx, label ->
                            val selected = ((weeklyMask shr idx) and 1) == 1
                            FilterChip(
                                selected = selected,
                                onClick = { weeklyMask = weeklyMask xor (1 shl idx) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text(s.monthlyDays, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (1..31).forEach { day ->
                            val bit = day - 1
                            val selected = ((monthlyMask shr bit) and 1) == 1
                            FilterChip(
                                selected = selected,
                                onClick = { monthlyMask = monthlyMask xor (1 shl bit) },
                                label = { Text(day.toString()) }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            viewModel.saveOutputSchedule(
                                outputIndex,
                                OutputScheduleConfig(
                                    cycleEnabled = cycleEnabled,
                                    cycleOnSeconds = cycleOnText.toIntOrNull() ?: 60,
                                    cycleOffSeconds = cycleOffText.toIntOrNull() ?: 60,
                                    dailyEnabled = dailyEnabled,
                                    dailyOnTime = onTimeText,
                                    dailyOffTime = offTimeText,
                                    weeklyDaysMask = weeklyMask,
                                    monthlyDaysMask = monthlyMask,
                                    specificOnTime = onTimeText,
                                    specificOffTime = offTimeText
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_schedule_button")
                    ) {
                        Text(s.saveSchedule)
                    }
                }
            }
        }
    }
}
