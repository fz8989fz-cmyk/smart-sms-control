package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.i18n.AppLanguage
import com.example.i18n.LocalStrings
import com.example.protocol.Esp32HardwareMap
import com.example.ui.MainViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ThemeMode

@Composable
fun SetupWizardScreen(
    viewModel: MainViewModel,
    currentLanguage: AppLanguage,
    currentTheme: ThemeMode
) {
    val s = LocalStrings.current
    var step by remember { mutableIntStateOf(0) }
    var selectedLang by remember { mutableStateOf(currentLanguage) }
    var selectedTheme by remember { mutableStateOf(currentTheme) }
    var deviceName by remember { mutableStateOf("Smart SMS Controller") }
    var devicePhone by remember { mutableStateOf("") }
    var userPhone by remember { mutableStateOf("") }
    var devicePassword by remember { mutableStateOf(Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD) }
    var simPin by remember { mutableStateOf("") }
    var wifiPassword by remember { mutableStateOf("") }
    var masterKeyHex by remember { mutableStateOf(viewModel.generateAndStoreMasterSecret()) }
    var appLockEnabled by remember { mutableStateOf(false) }
    var appPin by remember { mutableStateOf("") }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(R.drawable.ic_smart_sms_logo),
                        contentDescription = s.appTitle,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(s.wizardTitle, style = MaterialTheme.typography.headlineSmall)
                        Text("${s.wizardStep} ${step + 1} / 4", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { (step + 1) / 4f },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(20.dp))

                when (step) {
                    0 -> {
                        Text(s.wizardWelcomeDesc, style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(16.dp))
                        Text(s.languageSetting, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = selectedLang == lang,
                                    onClick = {
                                        selectedLang = lang
                                        viewModel.setLanguage(lang)
                                    },
                                    label = { Text(lang.displayName) },
                                    modifier = Modifier.testTag("wizard_lang_${lang.code}")
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(s.themeSetting, style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ThemeMode.SYSTEM to s.themeSystem,
                                ThemeMode.LIGHT to s.themeLight,
                                ThemeMode.DARK to s.themeDark
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = selectedTheme == mode,
                                    onClick = {
                                        selectedTheme = mode
                                        viewModel.setThemeMode(mode)
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = deviceName,
                            onValueChange = { deviceName = it },
                            label = { Text(s.deviceNameLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("wizard_device_name")
                        )
                    }

                    1 -> {
                        OutlinedTextField(
                            value = devicePhone,
                            onValueChange = { devicePhone = it },
                            label = { Text(s.deviceSimNumberLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("wizard_device_phone")
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = userPhone,
                            onValueChange = { userPhone = it },
                            label = { Text(s.userPhoneNumberLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("wizard_user_phone")
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = simPin,
                            onValueChange = { simPin = it },
                            label = { Text("${s.simPinTitle} (Optional)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = wifiPassword,
                            onValueChange = { wifiPassword = it },
                            label = { Text("${s.wifiPasswordLabel} (SMART SMS CONTROL)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    2 -> {
                        OutlinedTextField(
                            value = devicePassword,
                            onValueChange = { devicePassword = it },
                            label = { Text(s.deviceConfigTitle + " • " + s.currentPassword) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (devicePassword == Esp32HardwareMap.DEFAULT_DEVICE_PASSWORD) {
                            Spacer(Modifier.height(8.dp))
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.defaultPasswordWarningBody, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(s.masterKeyProvisionTitle, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${s.wizardKeyDesc}\n${s.provisionRequiresLocalLink}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = masterKeyHex,
                            onValueChange = { masterKeyHex = it.filter { ch -> ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' }.take(64) },
                            label = { Text("256-bit Master Key (64 hex)") },
                            textStyle = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                TextButton(onClick = { masterKeyHex = viewModel.generateAndStoreMasterSecret() }) {
                                    Icon(Icons.Default.Refresh, contentDescription = s.generateNewMasterKey)
                                }
                            }
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Security, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(s.appLockSetting, style = MaterialTheme.typography.titleSmall)
                            }
                            Switch(checked = appLockEnabled, onCheckedChange = { appLockEnabled = it })
                        }
                        if (appLockEnabled) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = appPin,
                                onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) appPin = it },
                                label = { Text("${s.enterPinPrompt} (4-8 digits)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    3 -> {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Key, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.wizardCompleteMsg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.height(8.dp))
                                Text("• ${s.deviceNameLabel}: $deviceName", style = MaterialTheme.typography.bodySmall)
                                Text("• ${s.deviceSimNumberLabel}: ${devicePhone.ifBlank { "-" }}", style = MaterialTheme.typography.bodySmall)
                                Text("• ${s.encryptedV2}: ${masterKeyHex.take(12).uppercase()}…", style = MaterialTheme.typography.bodySmall)
                                Text("• ${s.appLockSetting}: ${if (appLockEnabled) "Enabled" else "Off"}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (step > 0) {
                        OutlinedButton(onClick = { step-- }) {
                            Text(s.back)
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (step < 3) {
                        Button(
                            onClick = { step++ },
                            modifier = Modifier.testTag("wizard_next_button")
                        ) {
                            Text(s.wizardNext)
                        }
                    } else {
                        Button(
                            onClick = {
                                viewModel.completeSetupWizard(
                                    deviceName = deviceName,
                                    devicePhone = devicePhone,
                                    userPhone = userPhone,
                                    devicePassword = devicePassword,
                                    simPin = simPin,
                                    wifiPassword = wifiPassword,
                                    language = selectedLang,
                                    themeMode = selectedTheme,
                                    appLockEnabled = appLockEnabled,
                                    appPin = appPin.takeIf { it.length >= 4 },
                                    masterKeyHex = masterKeyHex
                                )
                            },
                            modifier = Modifier.testTag("wizard_finish_button")
                        ) {
                            Text(s.wizardFinish)
                        }
                    }
                }
            }
        }
    }
}
