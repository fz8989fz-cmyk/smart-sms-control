package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SmartSmsApp
import com.example.data.db.DeviceStateEntity
import com.example.data.db.InputEntity
import com.example.data.db.LogCategory
import com.example.data.db.LogEntryEntity
import com.example.data.db.LogSource
import com.example.data.db.OutputEntity
import com.example.data.prefs.AppSettings
import com.example.data.prefs.PoolConfig
import com.example.i18n.AppLanguage
import com.example.protocol.ControllerCommand
import com.example.protocol.OutputScheduleConfig
import com.example.protocol.PoolAnalytics
import com.example.protocol.PoolTelemetryUi
import com.example.security.CryptoProtocol
import com.example.security.ProtocolTestVectors
import com.example.transport.BluetoothDeviceInfo
import com.example.transport.TransactionStatus
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as SmartSmsApp).container
    private val dao = container.dao
    private val prefs = container.preferences
    val commandManager = container.commandManager
    val bluetooth = container.bluetoothTransport
    val smsTransport = container.smsTransport
    private val exporter = container.reportExporter

    val settings: StateFlow<AppSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val outputs: StateFlow<List<OutputEntity>> = dao.observeOutputs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val inputs: StateFlow<List<InputEntity>> = dao.observeInputs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<LogEntryEntity>> = dao.observeLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deviceState: StateFlow<DeviceStateEntity> = dao.observeDeviceState()
        .combine(settings) { state, _ -> state ?: DeviceStateEntity() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DeviceStateEntity())

    val poolTelemetry: StateFlow<PoolTelemetryUi> = combine(
        settings,
        dao.observePoolSamples()
    ) { s, samples ->
        PoolAnalytics.analyze(s.poolConfig, samples)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PoolAnalytics.analyze(PoolConfig(), emptyList())
    )

    val connectionState = commandManager.connectionState
    val activeTransaction = commandManager.activeTransaction
    val activeSmsInfo = commandManager.activeSmsInfo
    val activeSimCards = commandManager.activeSimCards
    val selectedSim = commandManager.selectedSim
    val pairedBluetoothDevices = bluetooth.pairedDevices
    val discoveredBluetoothDevices = bluetooth.discoveredDevices
    val isBluetoothScanning = bluetooth.isScanning

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _selfTestResults = MutableStateFlow<List<ProtocolTestVectors.TestVectorResult>>(emptyList())
    val selfTestResults: StateFlow<List<ProtocolTestVectors.TestVectorResult>> = _selfTestResults.asStateFlow()

    private var lastPausedTimestampMs: Long = 0L

    init {
        viewModelScope.launch {
            val s = prefs.getSettingsOnce()
            if (s.appLockEnabled) {
                _isAppLocked.value = true
            }
        }
    }

    fun onAppPaused() {
        lastPausedTimestampMs = System.currentTimeMillis()
    }

    fun onAppResumed() {
        val s = settings.value
        if (s.appLockEnabled && lastPausedTimestampMs > 0L) {
            val elapsedMs = System.currentTimeMillis() - lastPausedTimestampMs
            if (elapsedMs >= s.autoLockMinutes * 60_000L) {
                _isAppLocked.value = true
            }
        }
    }

    fun unlockApp() {
        _isAppLocked.value = false
    }

    suspend fun verifyPinAndUnlock(pin: String): Boolean {
        val ok = prefs.verifyAppPin(pin)
        if (ok) _isAppLocked.value = false
        return ok
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun showMessage(msg: String) {
        _uiMessage.value = msg
    }

    fun setLanguage(lang: AppLanguage) {
        viewModelScope.launch { prefs.setLanguage(lang) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefs.setDynamicColor(enabled) }
    }

    fun refreshActiveSims() {
        viewModelScope.launch { commandManager.refreshActiveSims() }
    }

    fun selectPreferredSim(subId: Int) {
        viewModelScope.launch { commandManager.selectPreferredSim(subId) }
    }

    fun setSmsCostPerSegment(cost: Float) {
        viewModelScope.launch { prefs.setSmsCostPerSegment(cost) }
    }

    fun refreshBluetoothDevices() {
        bluetooth.refreshPairedDevices()
    }

    fun startBluetoothScan() {
        bluetooth.refreshPairedDevices()
        bluetooth.startDiscovery()
    }

    fun stopBluetoothScan() {
        bluetooth.stopDiscovery()
    }

    fun connectBluetooth(device: BluetoothDeviceInfo) {
        viewModelScope.launch {
            if (!device.isBonded) {
                bluetooth.pairDevice(device.address)
            }
            commandManager.connectBluetooth(device)
        }
    }

    fun connectWifi() {
        viewModelScope.launch { commandManager.connectWifi() }
    }

    fun connectAuto(preferredBtAddress: String? = null) {
        viewModelScope.launch { commandManager.connectAuto(preferredBtAddress) }
    }

    fun selectRemoteSms() {
        commandManager.selectRemoteSmsMode()
    }

    fun disconnectTransport() {
        commandManager.disconnectAll()
    }

    fun sendOutputCommand(outputIndex: Int, turnOn: Boolean, durationSeconds: Int = 0) {
        viewModelScope.launch {
            val res = commandManager.sendCommand(
                ControllerCommand.SetOutput(outputIndex, turnOn, durationSeconds)
            )
            res.onFailure { _uiMessage.value = it.message }
        }
    }

    fun saveOutputSchedule(outputIndex: Int, schedule: OutputScheduleConfig) {
        viewModelScope.launch {
            val res = commandManager.sendCommand(
                ControllerCommand.SetOutputSchedule(outputIndex, schedule)
            )
            res.onFailure { _uiMessage.value = it.message }
        }
    }

    fun requestExplicitStatusRefresh() {
        viewModelScope.launch {
            val res = commandManager.sendCommand(ControllerCommand.RequestStatus)
            res.onFailure { _uiMessage.value = it.message }
        }
    }

    fun fetchEsp32History() {
        viewModelScope.launch {
            val res = commandManager.sendCommand(ControllerCommand.RequestHistory(0L))
            res.onFailure { _uiMessage.value = it.message }
        }
    }

    fun clearActiveSmsInfo() {
        commandManager.clearActiveSmsInfo()
    }

    fun provisionControllerLocally(onResult: (Result<String>) -> Unit = {}) {
        viewModelScope.launch {
            val res = commandManager.provisionMasterSecretLocally()
            _uiMessage.value = res.fold(
                onSuccess = { fp -> "Provisioned & verified ($fp)" },
                onFailure = { it.message }
            )
            onResult(res)
        }
    }

    fun updateOutputName(index: Int, name: String) {
        viewModelScope.launch {
            if (name.isNotBlank()) dao.updateOutputName(index, name.trim())
        }
    }

    fun updateInputName(index: Int, name: String) {
        viewModelScope.launch {
            if (name.isNotBlank()) dao.updateInputName(index, name.trim())
        }
    }

    fun updatePoolConfig(config: PoolConfig, sendToController: Boolean) {
        viewModelScope.launch {
            prefs.savePoolConfig(config)
            if (sendToController) {
                val res = commandManager.sendCommand(
                    ControllerCommand.UpdatePoolConfig(
                        lengthCm = (config.lengthMeters * 100).toInt(),
                        widthCm = (config.widthMeters * 100).toInt(),
                        depthCm = (config.depthMeters * 100).toInt(),
                        overflowOffsetCm = config.overflowBelowEdgeCm
                    )
                )
                res.onFailure { _uiMessage.value = it.message }
            }
        }
    }

    fun saveDeviceAndTimeouts(
        name: String,
        devicePhone: String,
        userPhone: String,
        wifiPass: String,
        btSec: Int,
        wifiSec: Int,
        smsSec: Int
    ) {
        viewModelScope.launch {
            prefs.saveDeviceInfo(name, devicePhone, userPhone)
            if (wifiPass.isNotEmpty()) prefs.saveWifiPassword(wifiPass)
            prefs.saveTimeouts(btSec, wifiSec, smsSec)
            _uiMessage.value = if (settings.value.language == AppLanguage.PERSIAN) "تنظیمات ذخیره شد" else "Settings saved"
        }
    }

    fun changeDevicePassword(currentPwd: String, newPwd: String) {
        viewModelScope.launch {
            val res = commandManager.sendCommand(ControllerCommand.ChangeDevicePassword(currentPwd, newPwd))
            res.onFailure { _uiMessage.value = it.message }
        }
    }

    fun updateSimPin(simPin: String) {
        viewModelScope.launch {
            val res = commandManager.sendCommand(ControllerCommand.SetSimPin(simPin))
            res.onFailure { _uiMessage.value = it.message }
        }
    }

    fun toggleSecurityArmed(armed: Boolean) {
        viewModelScope.launch {
            val res = commandManager.sendCommand(ControllerCommand.SetSecurityArmed(armed))
            res.onFailure { _uiMessage.value = it.message }
        }
    }

    fun addAuthorizedNumber(phone: String) {
        viewModelScope.launch {
            val trimmed = phone.trim()
            if (trimmed.isEmpty()) return@launch
            val cur = prefs.getSettingsOnce().authorizedNumbers
            prefs.saveAuthorizedNumbers(cur + trimmed)
            commandManager.sendCommand(ControllerCommand.UpdateAuthorizedNumber(trimmed, add = true))
        }
    }

    fun removeAuthorizedNumber(phone: String) {
        viewModelScope.launch {
            val cur = prefs.getSettingsOnce().authorizedNumbers
            prefs.saveAuthorizedNumbers(cur.filterNot { it == phone })
            commandManager.sendCommand(ControllerCommand.UpdateAuthorizedNumber(phone, add = false))
        }
    }

    fun configureAppLock(enabled: Boolean, autoLockMin: Int, pin: String?) {
        viewModelScope.launch {
            prefs.configureAppLock(enabled, autoLockMin, pin)
        }
    }

    fun generateAndStoreMasterSecret(): String {
        val bytes = container.keystoreManager.generateRandomBytes(32)
        viewModelScope.launch {
            prefs.saveMasterSecret(bytes, verifiedWithDevice = false)
            dao.insertLog(
                LogEntryEntity(
                    category = LogCategory.SECURITY.name,
                    source = LogSource.ANDROID.name,
                    timestamp = System.currentTimeMillis(),
                    transport = "KEYSTORE",
                    humanSummaryEn = "Generated 256-bit local master secret (awaiting ESP32 provisioning)",
                    humanSummaryFa = "کلید ۲۵۶ بیتی تولید شد (در انتظار تخصیص روی کنترلر)",
                    executionStatus = TransactionStatus.CREATED.name
                )
            )
        }
        return CryptoProtocol.bytesToHex(bytes)
    }

    fun importMasterSecretHex(hex: String): Boolean {
        return runCatching {
            val bytes = CryptoProtocol.hexToBytes(hex)
            require(bytes.size == 32) { "Must be 64 hex chars (256-bit)" }
            viewModelScope.launch {
                prefs.saveMasterSecret(bytes, verifiedWithDevice = true)
            }
            true
        }.getOrDefault(false)
    }

    suspend fun getMasterKeyFingerprint(): String = prefs.getMasterKeyFingerprint()

    fun completeSetupWizard(
        deviceName: String,
        devicePhone: String,
        userPhone: String,
        devicePassword: String,
        simPin: String,
        wifiPassword: String,
        language: AppLanguage,
        themeMode: ThemeMode,
        appLockEnabled: Boolean,
        appPin: String?,
        masterKeyHex: String
    ) {
        viewModelScope.launch {
            prefs.setLanguage(language)
            prefs.setThemeMode(themeMode)
            prefs.saveDeviceInfo(deviceName, devicePhone, userPhone)
            prefs.saveDevicePassword(devicePassword.ifBlank { "12345678" })
            if (simPin.isNotBlank()) prefs.saveSimPin(simPin)
            if (wifiPassword.isNotBlank()) prefs.saveWifiPassword(wifiPassword)
            if (masterKeyHex.length == 64 && !prefs.getSettingsOnce().isDeviceProvisioned) {
                runCatching { prefs.saveMasterSecret(CryptoProtocol.hexToBytes(masterKeyHex), verifiedWithDevice = false) }
            }
            prefs.configureAppLock(appLockEnabled, 2, appPin)
            prefs.setSetupCompleted(true)
        }
    }

    fun resetSetupWizard() {
        viewModelScope.launch { prefs.setSetupCompleted(false) }
    }

    fun clearHistory() {
        viewModelScope.launch { dao.clearAllLogs() }
    }

    fun exportCsv(uri: Uri) {
        viewModelScope.launch {
            val res = exporter.exportLogsCsv(uri, logs.value)
            _uiMessage.value = res.fold(
                onSuccess = { count -> "Exported $count CSV records" },
                onFailure = { it.message }
            )
        }
    }

    fun exportPdf(uri: Uri) {
        viewModelScope.launch {
            val res = exporter.exportLogsPdf(uri, logs.value)
            _uiMessage.value = res.fold(
                onSuccess = { count -> "Exported $count PDF records" },
                onFailure = { it.message }
            )
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val res = exporter.exportBackupJson(uri)
            _uiMessage.value = res.fold(onSuccess = { "Backup saved" }, onFailure = { it.message })
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            val res = exporter.restoreBackupJson(uri)
            _uiMessage.value = res.fold(onSuccess = { "Backup restored" }, onFailure = { it.message })
        }
    }

    fun runSelfTests() {
        _selfTestResults.value = ProtocolTestVectors.runAllSelfTests()
    }
}
