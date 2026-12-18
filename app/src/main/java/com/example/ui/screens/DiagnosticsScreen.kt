package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.i18n.LocalStrings
import com.example.protocol.Esp32HardwareMap
import com.example.ui.MainViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val s = LocalStrings.current
    val testResults by viewModel.selfTestResults.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.protocolSpecTitle) },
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
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Protocol v2 & AES-256-GCM Specification", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "• Envelope (Big-Endian): [0]=Version(0x02) [1]=MsgType [2..5]=TxID(uint32) | [6..17]=Nonce(96-bit) | [18..N]=Ciphertext | [N+1..N+16]=GCM Tag(128-bit)\n" +
                            "• AAD: Visible 6-byte header ([0..5])\n" +
                            "• KDF: HKDF-SHA256(IKM=Master256, Salt='SSCv2-HKDF-SALT', Info='SSCv2-A2E' / 'SSCv2-E2A')\n" +
                            "• Provisioning: PROV_REQ (0x04) encrypted with HKDF-SHA256(password, 'SSCv2-PROV-SALT', 'SSCv2-PROV') over BT/Wi-Fi only -> PROV_ACK (0x05) encrypted with E2A key containing 4-byte SHA-256 key digest\n" +
                            "• Direct SMS Frame: 'S2:' + Base64URL_NoPad(envelope) via SmsManager (~62 GSM-7 chars = 1 SMS) + SMS_RECEIVED auto verification\n" +
                            "• BT SPP Frame: 'S2:...' + '\\n' (RFCOMM UUID 00001101-0000-1000-8000-00805F9B34FB)\n" +
                            "• Wi-Fi Frame: POST http://192.168.4.1/api/v2/cmd {\"v\":2,\"frame\":\"S2:...\"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = JetBrainsMonoFamily
                    )
                }
            }

            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Authoritative ESP32 GPIO Pinout (v2.8.4_PinChange_InputStatus.ino)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "• Relays (8): GPIOs ${Esp32HardwareMap.RELAY_GPIOS.joinToString(", ")}\n" +
                            "• Inputs (4): GPIOs ${Esp32HardwareMap.INPUT_GPIOS.joinToString(", ")}\n" +
                            "• Physical Touch Buttons (2): GPIOs ${Esp32HardwareMap.BUTTON_GPIOS.joinToString(", ")}\n" +
                            "• Ultrasonic (AJ-SR04M): TRIG=GPIO ${Esp32HardwareMap.ULTRASONIC_TRIG_GPIO}, ECHO=GPIO ${Esp32HardwareMap.ULTRASONIC_ECHO_GPIO}\n" +
                            "• I2C OLED: SDA=GPIO ${Esp32HardwareMap.I2C_SDA_GPIO}, SCL=GPIO ${Esp32HardwareMap.I2C_SCL_GPIO}\n" +
                            "• Wi-Fi AP SSID: '${Esp32HardwareMap.WIFI_REQUIRED_SSID}'\n\n" +
                            "Firmware Requirements for Full v2 Support:\n" +
                            "1. Implement mbedtls_gcm (AES-256-GCM) & mbedtls_hkdf (SHA-256) matching the 6-byte AAD envelope above.\n" +
                            "2. Handle PROV_REQ (0x04) over local Bluetooth SPP / Wi-Fi only, persist 256-bit Master Key to NVS, and return encrypted PROV_ACK (0x05).\n" +
                            "3. Add BluetoothSerial SPP listener + Wi-Fi HTTP POST /api/v2/cmd JSON endpoint + SIM800 S2: SMS responder.\n" +
                            "4. Persist NVS replay cache (last TxID/Nonce window) so delayed/retried SMS commands return cached ACK without re-toggling relays.\n" +
                            "5. Store AJ-SR04M & output activity ring buffer for on-demand HIST_REQ (0x11) sync.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Button(
                onClick = { viewModel.runSelfTests() },
                modifier = Modifier.fillMaxWidth().testTag("run_crypto_selftest_button")
            ) {
                Text(s.runSelfTests)
            }

            testResults.forEach { res ->
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (res.passed) Icons.Default.CheckCircle else Icons.Default.Error,
                            contentDescription = null,
                            tint = if (res.passed) StatusSuccess else StatusError
                        )
                        Spacer(Modifier.padding(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(res.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(res.detail, style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFamily)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
