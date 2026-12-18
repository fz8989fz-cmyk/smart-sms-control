package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.i18n.AppLanguage
import com.example.i18n.LocalStrings
import com.example.transport.ConnectionPhase
import com.example.transport.TransportType
import com.example.ui.MainViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onOpenDiagnostics: () -> Unit,
    onOpenPoolConfig: () -> Unit
) {
    val s = LocalStrings.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val outputs by viewModel.outputs.collectAsStateWithLifecycle()
    val inputs by viewModel.inputs.collectAsStateWithLifecycle()
    val deviceState by viewModel.deviceState.collectAsStateWithLifecycle()
    val activeSims by viewModel.activeSimCards.collectAsStateWithLifecycle()
    val selectedSim by viewModel.selectedSim.collectAsStateWithLifecycle()
    val connection by viewModel.connectionState.collectAsStateWithLifecycle()

    var deviceName by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    var devicePhone by remember(settings.devicePhoneNumber) { mutableStateOf(settings.devicePhoneNumber) }
    var userPhone by remember(settings.userPhoneNumber) { mutableStateOf(settings.userPhoneNumber) }
    var wifiPass by remember { mutableStateOf("") }
    var btTimeout by remember(settings.bluetoothTimeoutSec) { mutableStateOf(settings.bluetoothTimeoutSec.toString()) }
    var wifiTimeout by remember(settings.wifiTimeoutSec) { mutableStateOf(settings.wifiTimeoutSec.toString()) }
    var smsTimeout by remember(settings.smsTimeoutSec) { mutableStateOf(settings.smsTimeoutSec.toString()) }
    var smsCostText by remember(settings.smsCostPerSegment) { mutableStateOf(settings.smsCostPerSegment.toString()) }
    var hasSmsPerms by remember { mutableStateOf(viewModel.smsTransport.hasDirectSmsPermissions()) }

    var showPwdDialog by remember { mutableStateOf(false) }
    var showSimPinDialog by remember { mutableStateOf(false) }
    var showNamesDialog by remember { mutableStateOf(false) }
    var showKeyDialog by remember { mutableStateOf(false) }
    var newAuthPhone by remember { mutableStateOf("") }
    var newPinText by remember { mutableStateOf("") }
    var keyFingerprint by remember { mutableStateOf("…") }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        hasSmsPerms = granted.values.all { it }
        if (hasSmsPerms) viewModel.refreshActiveSims()
    }

    LaunchedEffect(Unit) {
        hasSmsPerms = viewModel.smsTransport.hasDirectSmsPermissions()
        if (hasSmsPerms) viewModel.refreshActiveSims()
    }

    LaunchedEffect(settings.hasMasterSecret, settings.isDeviceProvisioned) {
        keyFingerprint = viewModel.getMasterKeyFingerprint()
    }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportBackup(it) } }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.restoreBackup(it) } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(s.settingsTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        // Language & Theme (immediate apply)
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.languageSetting, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.language == lang,
                                onClick = { viewModel.setLanguage(lang) },
                                label = { Text(lang.displayName) },
                                modifier = Modifier.testTag("settings_lang_${lang.code}")
                            )
                        }
                    }

                    Text(s.themeSetting, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            ThemeMode.SYSTEM to s.themeSystem,
                            ThemeMode.LIGHT to s.themeLight,
                            ThemeMode.DARK to s.themeDark
                        ).forEach { (mode, label) ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.dynamicColorSetting, style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = settings.dynamicColor, onCheckedChange = { viewModel.setDynamicColor(it) })
                    }
                }
            }
        }

        // Controller Info & Timeouts
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.deviceConfigTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(value = deviceName, onValueChange = { deviceName = it }, label = { Text(s.deviceNameLabel) }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = devicePhone,
                        onValueChange = { devicePhone = it },
                        label = { Text(s.deviceSimNumberLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = userPhone,
                        onValueChange = { userPhone = it },
                        label = { Text(s.userPhoneNumberLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = wifiPass,
                        onValueChange = { wifiPass = it },
                        label = { Text(s.wifiPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = btTimeout,
                            onValueChange = { if (it.all(Char::isDigit)) btTimeout = it },
                            label = { Text(s.btTimeoutSec) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = wifiTimeout,
                            onValueChange = { if (it.all(Char::isDigit)) wifiTimeout = it },
                            label = { Text(s.wifiTimeoutSec) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = smsTimeout,
                            onValueChange = { if (it.all(Char::isDigit)) smsTimeout = it },
                            label = { Text(s.smsTimeoutSec) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            viewModel.saveDeviceAndTimeouts(
                                name = deviceName,
                                devicePhone = devicePhone,
                                userPhone = userPhone,
                                wifiPass = wifiPass,
                                btSec = btTimeout.toIntOrNull() ?: 10,
                                wifiSec = wifiTimeout.toIntOrNull() ?: 12,
                                smsSec = smsTimeout.toIntOrNull() ?: 90
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_device_settings_button")
                    ) { Text(s.save) }
                }
            }
        }

        // Multi-SIM & Direct SMS Configuration
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SimCard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(s.selectSimTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = { viewModel.refreshActiveSims() }) {
                            Icon(Icons.Default.Refresh, contentDescription = s.retry)
                        }
                    }

                    if (!hasSmsPerms) {
                        Text(s.smsPermissionRequired, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
                            modifier = Modifier.testTag("settings_grant_sms_btn")
                        ) {
                            Text(s.grantPermission)
                        }
                    } else if (activeSims.isEmpty()) {
                        Text(s.noActiveSimError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    } else {
                        if (activeSims.size == 1) {
                            Text(s.simAutoSelected, style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeSims.forEach { sim ->
                                FilterChip(
                                    selected = selectedSim?.subscriptionId == sim.subscriptionId,
                                    onClick = { viewModel.selectPreferredSim(sim.subscriptionId) },
                                    label = { Text("${s.simSlotLabel} ${sim.slotNumber} • ${sim.carrierName}") },
                                    modifier = Modifier.testTag("settings_sim_${sim.slotNumber}_chip")
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = smsCostText,
                            onValueChange = { smsCostText = it },
                            label = { Text(s.smsCostPerSegmentLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = {
                                val parsed = smsCostText.toFloatOrNull() ?: 0f
                                viewModel.setSmsCostPerSegment(parsed)
                            }
                        ) {
                            Text(s.save)
                        }
                    }
                }
            }
        }

        // Security Management
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(s.securityStatus, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(if (deviceState.securityArmed) s.armed else s.disarmed)
                        Switch(checked = deviceState.securityArmed, onCheckedChange = { viewModel.toggleSecurityArmed(it) })
                    }

                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (settings.isDeviceProvisioned) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (settings.isDeviceProvisioned) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Column {
                                Text("Key Fingerprint: $keyFingerprint", style = MaterialTheme.typography.labelSmall, fontFamily = JetBrainsMonoFamily)
                                Text(
                                    text = if (settings.isDeviceProvisioned) s.provisionSuccessMsg else s.keyNotProvisioned,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }

                    val isLocalConnected = connection.phase == ConnectionPhase.CONNECTED &&
                        (connection.activeTransport == TransportType.BLUETOOTH || connection.activeTransport == TransportType.WIFI)

                    Button(
                        onClick = { viewModel.provisionControllerLocally() },
                        enabled = isLocalConnected,
                        modifier = Modifier.fillMaxWidth().testTag("provision_local_button")
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(s.provisionViaLocalNow)
                    }
                    if (!isLocalConnected) {
                        Text(
                            text = s.provisionRequiresLocalLink,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showPwdDialog = true }, modifier = Modifier.weight(1f)) {
                            Text(s.changePasswordTitle, style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(onClick = { showSimPinDialog = true }, modifier = Modifier.weight(1f)) {
                            Text(s.simPinTitle, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    OutlinedButton(onClick = { showKeyDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Key, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(s.masterKeyProvisionTitle)
                    }

                    // Biometric / PIN App Lock
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(s.appLockSetting)
                        }
                        Switch(
                            checked = settings.appLockEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.configureAppLock(enabled, settings.autoLockMinutes, newPinText.takeIf { it.length >= 4 })
                            }
                        )
                    }
                    OutlinedTextField(
                        value = newPinText,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) newPinText = it },
                        label = { Text("${s.enterPinPrompt} (4-8 digits)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(
                                onClick = {
                                    if (newPinText.length >= 4) {
                                        viewModel.configureAppLock(true, settings.autoLockMinutes, newPinText)
                                        newPinText = ""
                                    }
                                },
                                enabled = newPinText.length >= 4
                            ) { Text(s.save) }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Authorized Numbers
                    Text(s.authorizedNumbersTitle, style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newAuthPhone,
                            onValueChange = { newAuthPhone = it },
                            label = { Text(s.addPhoneNumber) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            viewModel.addAuthorizedNumber(newAuthPhone)
                            newAuthPhone = ""
                        }) {
                            Icon(Icons.Default.Add, contentDescription = s.addPhoneNumber)
                        }
                    }
                    settings.authorizedNumbers.forEach { num ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(num, style = MaterialTheme.typography.bodySmall)
                            IconButton(onClick = { viewModel.removeAuthorizedNumber(num) }) {
                                Icon(Icons.Default.Delete, contentDescription = s.delete)
                            }
                        }
                    }
                }
            }
        }

        // Pool, Names, Backup & Diagnostics
        item {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenPoolConfig, modifier = Modifier.fillMaxWidth()) {
                        Text(s.poolDimensions)
                    }
                    OutlinedButton(onClick = { showNamesDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(s.customizeNames)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { backupLauncher.launch("smart_sms_backup.json") },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.backupData, style = MaterialTheme.typography.labelMedium) }
                        OutlinedButton(
                            onClick = { restoreLauncher.launch(arrayOf("application/json")) },
                            modifier = Modifier.weight(1f)
                        ) { Text(s.restoreData, style = MaterialTheme.typography.labelMedium) }
                    }
                    OutlinedButton(onClick = onOpenDiagnostics, modifier = Modifier.fillMaxWidth()) {
                        Text(s.firmwareCompatTitle)
                    }
                    TextButton(onClick = { viewModel.resetSetupWizard() }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Restore, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(s.resetSetupWizard)
                    }
                }
            }
        }
    }

    if (showPwdDialog) {
        var curPwd by remember { mutableStateOf("") }
        var nxtPwd by remember { mutableStateOf("") }
        var confPwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPwdDialog = false },
            title = { Text(s.changePasswordTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = curPwd, onValueChange = { curPwd = it }, label = { Text(s.currentPassword) })
                    OutlinedTextField(value = nxtPwd, onValueChange = { nxtPwd = it }, label = { Text(s.newPassword) })
                    OutlinedTextField(value = confPwd, onValueChange = { confPwd = it }, label = { Text(s.confirmNewPassword) })
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.changeDevicePassword(curPwd, nxtPwd)
                        showPwdDialog = false
                    },
                    enabled = curPwd.isNotEmpty() && nxtPwd.length >= 6 && nxtPwd == confPwd
                ) { Text(s.confirm) }
            },
            dismissButton = { TextButton(onClick = { showPwdDialog = false }) { Text(s.cancel) } }
        )
    }

    if (showSimPinDialog) {
        var simPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSimPinDialog = false },
            title = { Text(s.simPinTitle) },
            text = {
                OutlinedTextField(
                    value = simPin,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) simPin = it },
                    label = { Text(s.simPinTitle) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateSimPin(simPin)
                    showSimPinDialog = false
                }) { Text(s.confirm) }
            },
            dismissButton = { TextButton(onClick = { showSimPinDialog = false }) { Text(s.cancel) } }
        )
    }

    if (showKeyDialog) {
        var keyHex by remember { mutableStateOf("") }
        var generatedLocally by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showKeyDialog = false },
            title = { Text(s.masterKeyProvisionTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.wizardKeyDesc, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = keyHex,
                        onValueChange = {
                            generatedLocally = false
                            keyHex = it.filter { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }.take(64)
                        },
                        label = { Text("64-char Hex Key") },
                        textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                    )
                    OutlinedButton(onClick = {
                        keyHex = viewModel.generateAndStoreMasterSecret()
                        generatedLocally = true
                    }) {
                        Text(s.generateNewMasterKey)
                    }
                    if (generatedLocally) {
                        Text(
                            text = s.provisionRequiresLocalLink,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!generatedLocally) {
                            viewModel.importMasterSecretHex(keyHex)
                        }
                        showKeyDialog = false
                    },
                    enabled = keyHex.length == 64
                ) { Text(if (generatedLocally) s.close else s.save) }
            },
            dismissButton = { TextButton(onClick = { showKeyDialog = false }) { Text(s.cancel) } }
        )
    }

    if (showNamesDialog) {
        AlertDialog(
            onDismissRequest = { showNamesDialog = false },
            title = { Text(s.customizeNames) },
            text = {
                LazyColumn(modifier = Modifier.height(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(outputs.size) { i ->
                        val out = outputs[i]
                        var name by remember(out.customName) { mutableStateOf(out.customName) }
                        OutlinedTextField(
                            value = name,
                            onValueChange = {
                                name = it
                                viewModel.updateOutputName(out.index, it)
                            },
                            label = { Text("${s.outputDefaultPrefix} ${out.index + 1} (GPIO ${out.gpio})") },
                            singleLine = true
                        )
                    }
                    items(inputs.size) { i ->
                        val inp = inputs[i]
                        var name by remember(inp.customName) { mutableStateOf(inp.customName) }
                        OutlinedTextField(
                            value = name,
                            onValueChange = {
                                name = it
                                viewModel.updateInputName(inp.index, it)
                            },
                            label = { Text("${s.inputDefaultPrefix} ${inp.index + 1}") },
                            singleLine = true
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showNamesDialog = false }) { Text(s.close) }
            }
        )
    }
}
