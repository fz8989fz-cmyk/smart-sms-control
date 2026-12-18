package com.example.transport

import com.example.data.db.AppDao
import com.example.data.db.AppDatabase
import com.example.data.db.DeviceStateEntity
import com.example.data.db.LogCategory
import com.example.data.db.LogEntryEntity
import com.example.data.db.LogSource
import com.example.data.db.PoolSampleEntity
import com.example.data.prefs.AppPreferencesRepository
import com.example.protocol.BinaryPayloadCodec
import com.example.protocol.ControllerCommand
import com.example.protocol.ControllerResponse
import com.example.protocol.Esp32HardwareMap
import com.example.protocol.LegacyStatusParser
import com.example.protocol.OutputScheduleConfig
import com.example.security.CryptoProtocol
import com.example.security.KeystoreManager
import com.example.security.ReplayGuard
import com.example.security.ReplayStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException

/**
 * Central Communication Core implementing the unified pipeline:
 * UI -> CommandValidator -> SecurityManager -> TransactionManager -> Transport -> ResponseParser -> Room DB & StateFlow
 */
class CommandManager(
    private val dao: AppDao,
    private val prefs: AppPreferencesRepository,
    private val keystore: KeystoreManager,
    val bluetoothTransport: BluetoothSppTransport,
    val wifiTransport: WifiLocalTransport,
    val smsTransport: SmsDirectTransport
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val replayGuard = ReplayGuard()

    private val _connectionState = MutableStateFlow(ConnectionUiState())
    val connectionState: StateFlow<ConnectionUiState> = _connectionState.asStateFlow()

    private val _activeTransaction = MutableStateFlow<ActiveTransactionState?>(null)
    val activeTransaction: StateFlow<ActiveTransactionState?> = _activeTransaction.asStateFlow()

    private val _activeSmsInfo = MutableStateFlow<ActiveSmsDispatchInfo?>(null)
    val activeSmsInfo: StateFlow<ActiveSmsDispatchInfo?> = _activeSmsInfo.asStateFlow()

    private val _activeSimCards = MutableStateFlow<List<SimCardInfo>>(emptyList())
    val activeSimCards: StateFlow<List<SimCardInfo>> = _activeSimCards.asStateFlow()

    private val _selectedSim = MutableStateFlow<SimCardInfo?>(null)
    val selectedSim: StateFlow<SimCardInfo?> = _selectedSim.asStateFlow()

    private val pendingSmsCommands = ConcurrentHashMap<Long, Pair<ControllerCommand, Long>>()
    private val smsTimeoutJobs = ConcurrentHashMap<Long, Job>()
    private var timerTickerJob: Job? = null

    init {
        scope.launch {
            AppDatabase.ensureSeeded(dao)
            refreshActiveSims()
        }
        startCountdownTicker()
    }

    private fun startCountdownTicker() {
        timerTickerJob?.cancel()
        timerTickerJob = scope.launch {
            while (true) {
                delay(1000)
                val outputs = dao.getOutputsOnce()
                outputs.filter { it.timerRemainingSec > 0 }.forEach { out ->
                    val nextRem = (out.timerRemainingSec - 1).coerceAtLeast(0)
                    dao.upsertOutput(out.copy(timerRemainingSec = nextRem))
                }
            }
        }
    }

    suspend fun refreshActiveSims() {
        val sims = smsTransport.getActiveSimCards()
        _activeSimCards.value = sims
        val prefId = prefs.getSettingsOnce().preferredSimSubscriptionId
        when (val res = SmsDirectTransport.selectSim(sims, prefId)) {
            is SimResolutionResult.Selected -> {
                _selectedSim.value = res.sim
                if (res.autoSelected && prefId != res.sim.subscriptionId) {
                    prefs.setPreferredSimSubscriptionId(res.sim.subscriptionId)
                }
            }
            is SimResolutionResult.Error -> _selectedSim.value = null
        }
    }

    suspend fun selectPreferredSim(subId: Int) {
        prefs.setPreferredSimSubscriptionId(subId)
        refreshActiveSims()
    }

    fun selectRemoteSmsMode() {
        bluetoothTransport.disconnect()
        wifiTransport.disconnect()
        scope.launch { refreshActiveSims() }
        _connectionState.value = ConnectionUiState(
            accessMode = AccessMode.REMOTE,
            nearbyMode = null,
            activeTransport = TransportType.SMS,
            phase = ConnectionPhase.CONNECTED,
            bluetoothStateLabel = "Idle",
            wifiStateLabel = "Idle",
            statusDetail = "Direct SMS Mode Ready"
        )
    }

    suspend fun connectBluetooth(device: BluetoothDeviceInfo) {
        val settings = prefs.getSettingsOnce()
        val timeoutMs = settings.bluetoothTimeoutSec * 1000L
        prefs.saveBluetoothDevice(device.address, device.name)

        _connectionState.value = ConnectionUiState(
            accessMode = AccessMode.NEARBY,
            nearbyMode = NearbyTransportMode.BLUETOOTH,
            activeTransport = TransportType.NONE,
            phase = ConnectionPhase.CONNECTING,
            bluetoothStateLabel = "Connecting (${settings.bluetoothTimeoutSec}s)",
            wifiStateLabel = "Idle",
            connectedDeviceName = device.name,
            connectedDeviceAddress = device.address
        )

        val connectResult = bluetoothTransport.connect(device.address, timeoutMs)
        if (connectResult.isFailure) {
            val err = connectResult.exceptionOrNull()?.message ?: "Bluetooth failed"
            recordCommLog(TransportType.BLUETOOTH, "Bluetooth connect failed", "اتصال بلوتوث ناموفق بود", false, err)
            _connectionState.value = _connectionState.value.copy(
                phase = ConnectionPhase.ERROR,
                bluetoothStateLabel = "Failed",
                statusDetail = err
            )
            return
        }

        _connectionState.value = _connectionState.value.copy(
            phase = ConnectionPhase.AUTHENTICATING,
            bluetoothStateLabel = "Authenticating…"
        )

        val authOk = performAuthenticatedHandshake(TransportType.BLUETOOTH)
        if (authOk.isSuccess) {
            recordCommLog(TransportType.BLUETOOTH, "Bluetooth SPP authenticated", "ارتباط بلوتوث SPP احراز هویت شد", true, "")
            _connectionState.value = _connectionState.value.copy(
                activeTransport = TransportType.BLUETOOTH,
                phase = ConnectionPhase.CONNECTED,
                bluetoothStateLabel = "Connected (SPP)",
                statusDetail = "Authenticated with ${device.name}"
            )
        } else {
            bluetoothTransport.disconnect()
            val err = authOk.exceptionOrNull()?.message ?: "Authentication failed"
            recordCommLog(TransportType.BLUETOOTH, "Bluetooth auth failed", "احراز هویت بلوتوث ناموفق بود", false, err)
            _connectionState.value = _connectionState.value.copy(
                activeTransport = TransportType.NONE,
                phase = ConnectionPhase.ERROR,
                bluetoothStateLabel = "Auth Failed",
                statusDetail = err
            )
        }
    }

    suspend fun connectWifi() {
        val settings = prefs.getSettingsOnce()
        val timeoutMs = settings.wifiTimeoutSec * 1000L
        val wifiPass = prefs.getWifiPassword()

        _connectionState.value = ConnectionUiState(
            accessMode = AccessMode.NEARBY,
            nearbyMode = NearbyTransportMode.WIFI,
            activeTransport = TransportType.NONE,
            phase = ConnectionPhase.CONNECTING,
            bluetoothStateLabel = "Idle",
            wifiStateLabel = "Connecting (${Esp32HardwareMap.WIFI_REQUIRED_SSID})…"
        )

        val res = wifiTransport.connectToControllerAp(wifiPass, timeoutMs)
        if (res.isFailure) {
            val err = res.exceptionOrNull()?.message ?: "Wi-Fi unavailable"
            recordCommLog(TransportType.WIFI, "Wi-Fi connect failed", "اتصال وای‌فای ناموفق بود", false, err)
            _connectionState.value = _connectionState.value.copy(
                phase = ConnectionPhase.ERROR,
                wifiStateLabel = "Failed",
                statusDetail = err
            )
            return
        }

        _connectionState.value = _connectionState.value.copy(
            phase = ConnectionPhase.AUTHENTICATING,
            wifiStateLabel = "Authenticating…"
        )

        val authOk = performAuthenticatedHandshake(TransportType.WIFI)
        if (authOk.isSuccess) {
            recordCommLog(TransportType.WIFI, "Local Wi-Fi authenticated", "وای‌فای محلی احراز هویت شد", true, "")
            _connectionState.value = _connectionState.value.copy(
                activeTransport = TransportType.WIFI,
                phase = ConnectionPhase.CONNECTED,
                wifiStateLabel = "Connected (${Esp32HardwareMap.WIFI_REQUIRED_SSID})",
                connectedDeviceName = Esp32HardwareMap.WIFI_REQUIRED_SSID,
                statusDetail = "Authenticated over local Wi-Fi"
            )
        } else {
            wifiTransport.disconnect()
            val err = authOk.exceptionOrNull()?.message ?: "Wi-Fi auth failed"
            recordCommLog(TransportType.WIFI, "Wi-Fi auth failed", "احراز هویت وای‌فای ناموفق بود", false, err)
            _connectionState.value = _connectionState.value.copy(
                activeTransport = TransportType.NONE,
                phase = ConnectionPhase.ERROR,
                wifiStateLabel = "Auth Failed",
                statusDetail = err
            )
        }
    }

    /**
     * Auto mode priority:
     * 1. Bluetooth Classic SPP + authenticated communication (default 10s timeout)
     * 2. Stop BT -> Switch to Wi-Fi ("SMART SMS CONTROL") + authenticate
     * Never silently falls back to SMS.
     */
    suspend fun connectAuto(preferredBtAddress: String?) {
        val settings = prefs.getSettingsOnce()
        val btTimeoutMs = settings.bluetoothTimeoutSec * 1000L
        val targetBt = preferredBtAddress?.takeIf { it.isNotBlank() }
            ?: settings.bluetoothDeviceAddress.takeIf { it.isNotBlank() }

        if (targetBt != null) {
            _connectionState.value = ConnectionUiState(
                accessMode = AccessMode.NEARBY,
                nearbyMode = NearbyTransportMode.AUTO,
                activeTransport = TransportType.NONE,
                phase = ConnectionPhase.CONNECTING,
                bluetoothStateLabel = "Trying SPP (${settings.bluetoothTimeoutSec}s)…",
                wifiStateLabel = "Standby",
                statusDetail = "Attempting priority Bluetooth Classic link…"
            )

            val btRes = bluetoothTransport.connect(targetBt, btTimeoutMs)
            if (btRes.isSuccess) {
                _connectionState.value = _connectionState.value.copy(
                    phase = ConnectionPhase.AUTHENTICATING,
                    bluetoothStateLabel = "Authenticating…"
                )
                val authRes = performAuthenticatedHandshake(TransportType.BLUETOOTH)
                if (authRes.isSuccess) {
                    recordCommLog(TransportType.BLUETOOTH, "Auto selected Bluetooth SPP", "حالت خودکار به بلوتوث متصل شد", true, "")
                    _connectionState.value = _connectionState.value.copy(
                        activeTransport = TransportType.BLUETOOTH,
                        phase = ConnectionPhase.CONNECTED,
                        bluetoothStateLabel = "Connected (SPP)",
                        connectedDeviceName = btRes.getOrNull(),
                        connectedDeviceAddress = targetBt,
                        statusDetail = "Auto mode active: Bluetooth Classic SPP"
                    )
                    return
                }
            }
            bluetoothTransport.disconnect()
            recordCommLog(
                TransportType.BLUETOOTH,
                "Auto: Bluetooth timed out after ${settings.bluetoothTimeoutSec}s, switching to Wi-Fi",
                "مهلت بلوتوث تمام شد؛ انتقال به وای‌فای",
                false,
                btRes.exceptionOrNull()?.message ?: "Timeout"
            )
        }

        _connectionState.value = ConnectionUiState(
            accessMode = AccessMode.NEARBY,
            nearbyMode = NearbyTransportMode.AUTO,
            activeTransport = TransportType.NONE,
            phase = ConnectionPhase.FALLBACK_TO_WIFI,
            bluetoothStateLabel = "Timed Out / Stopped",
            wifiStateLabel = "Connecting (${Esp32HardwareMap.WIFI_REQUIRED_SSID})…",
            statusDetail = "Switched to Wi-Fi (${Esp32HardwareMap.WIFI_REQUIRED_SSID})"
        )

        val wifiRes = wifiTransport.connectToControllerAp(prefs.getWifiPassword(), settings.wifiTimeoutSec * 1000L)
        if (wifiRes.isSuccess) {
            _connectionState.value = _connectionState.value.copy(
                phase = ConnectionPhase.AUTHENTICATING,
                wifiStateLabel = "Authenticating…"
            )
            val authRes = performAuthenticatedHandshake(TransportType.WIFI)
            if (authRes.isSuccess) {
                recordCommLog(TransportType.WIFI, "Auto fallback connected to Wi-Fi", "انتقال خودکار به وای‌فای موفق بود", true, "")
                _connectionState.value = _connectionState.value.copy(
                    activeTransport = TransportType.WIFI,
                    phase = ConnectionPhase.CONNECTED,
                    wifiStateLabel = "Connected (${Esp32HardwareMap.WIFI_REQUIRED_SSID})",
                    connectedDeviceName = Esp32HardwareMap.WIFI_REQUIRED_SSID,
                    statusDetail = "Auto mode active: Local Wi-Fi"
                )
                return
            }
            wifiTransport.disconnect()
        }

        val err = wifiRes.exceptionOrNull()?.message ?: "Both Bluetooth and Wi-Fi failed"
        _connectionState.value = _connectionState.value.copy(
            activeTransport = TransportType.NONE,
            phase = ConnectionPhase.ERROR,
            wifiStateLabel = "Failed",
            statusDetail = err
        )
    }

    fun disconnectAll() {
        bluetoothTransport.disconnect()
        wifiTransport.disconnect()
        _connectionState.value = ConnectionUiState()
    }

    /**
     * Authenticated local provisioning exchange (Bluetooth SPP or Local Wi-Fi only):
     * 1. Generate CSPRNG 256-bit candidateMasterSecret
     * 2. Encrypt PROV_REQ (0x04) with K_prov derived from device password
     * 3. Send over direct local link (never SMS)
     * 4. Verify PROV_ACK (0x05) encrypted with candidateMasterSecret (E2A) and matching 4-byte digest
     * 5. Persist secret in Android Keystore & mark provisioned ONLY after verification
     */
    suspend fun provisionMasterSecretLocally(): Result<String> {
        val transport = _connectionState.value.activeTransport
        if (transport != TransportType.BLUETOOTH && transport != TransportType.WIFI) {
            // Allow provisioning if raw socket/Wi-Fi is connected even before handshake completed
            val fallbackTransport = when {
                bluetoothTransport.isConnected() -> TransportType.BLUETOOTH
                wifiTransport.isConnected() -> TransportType.WIFI
                else -> return Result.failure(IllegalStateException("Connect via Bluetooth SPP or Wi-Fi (${Esp32HardwareMap.WIFI_REQUIRED_SSID}) first"))
            }
            return executeProvisioningOverLocalTransport(fallbackTransport)
        }
        return executeProvisioningOverLocalTransport(transport)
    }

    private suspend fun executeProvisioningOverLocalTransport(transport: TransportType): Result<String> {
        val settings = prefs.getSettingsOnce()
        val devicePassword = prefs.getDevicePassword()
        val candidateSecret = keystore.generateRandomBytes(32)
        val digestPrefix = CryptoProtocol.keyDigestPrefix(candidateSecret)
        val txId = prefs.nextTransactionId()

        val payload = BinaryPayloadCodec.encode(
            ControllerCommand.ProvisionMasterKey(digestPrefix, candidateSecret)
        )
        val provEnv = CryptoProtocol.encryptProvisioningEnvelope(
            devicePassword = devicePassword,
            transactionId = txId,
            plaintextPayload = payload
        )
        val frame = CryptoProtocol.encodeFrame(provEnv)

        val rawResponse = when (transport) {
            TransportType.BLUETOOTH -> bluetoothTransport.sendAndReceiveLine(frame, settings.bluetoothTimeoutSec * 1000L)
            TransportType.WIFI -> wifiTransport.sendFrame(frame)
            else -> Result.failure(IllegalStateException("Provisioning requires local Bluetooth or Wi-Fi"))
        }

        return rawResponse.fold(
            onSuccess = { replyFrame ->
                try {
                    val envBytes = CryptoProtocol.decodeFrame(replyFrame)
                    val decoded = CryptoProtocol.decryptEnvelope(
                        masterSecret = candidateSecret,
                        direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
                        envelope = envBytes
                    )
                    if (decoded.messageType != CryptoProtocol.MessageType.PROV_ACK || decoded.transactionId != txId) {
                        return@fold Result.failure(IllegalStateException("Invalid provisioning ACK type or TxID"))
                    }
                    val resp = BinaryPayloadCodec.decodeResponse(decoded.payload) as? ControllerResponse.ProvisionAck
                        ?: return@fold Result.failure(IllegalStateException("Unexpected provisioning payload"))
                    if (!resp.success || !resp.keyDigestPrefix.contentEquals(digestPrefix)) {
                        return@fold Result.failure(IllegalStateException("Controller key digest mismatch"))
                    }
                    prefs.saveMasterSecret(candidateSecret, verifiedWithDevice = true)
                    dao.insertLog(
                        LogEntryEntity(
                            category = LogCategory.SECURITY.name,
                            source = LogSource.ANDROID.name,
                            timestamp = System.currentTimeMillis(),
                            transport = transport.name,
                            transactionId = txId,
                            humanSummaryEn = "AES-256 master key provisioned & verified with controller",
                            humanSummaryFa = "کلید اصلی AES-256 روی کنترلر تنظیم و تایید شد",
                            executionStatus = TransactionStatus.EXECUTED_SUCCESS.name
                        )
                    )
                    Result.success(prefs.getMasterKeyFingerprint())
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            },
            onFailure = { Result.failure(it) }
        )
    }

    private suspend fun performAuthenticatedHandshake(transport: TransportType): Result<Unit> {
        val secret = prefs.getMasterSecret()
            ?: return Result.failure(IllegalStateException("Master encryption key not provisioned"))
        val txId = prefs.nextTransactionId()
        val payload = BinaryPayloadCodec.encode(ControllerCommand.PingAuth)
        val env = CryptoProtocol.encryptEnvelope(
            masterSecret = secret,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            messageType = CryptoProtocol.MessageType.CMD,
            transactionId = txId,
            plaintextPayload = payload
        )
        val frame = CryptoProtocol.encodeFrame(env)
        val settings = prefs.getSettingsOnce()

        val rawResponse = when (transport) {
            TransportType.BLUETOOTH -> bluetoothTransport.sendAndReceiveLine(frame, settings.bluetoothTimeoutSec * 1000L)
            TransportType.WIFI -> wifiTransport.sendFrame(frame)
            else -> Result.failure(IllegalStateException("Invalid local handshake transport"))
        }

        return rawResponse.fold(
            onSuccess = { reply ->
                verifyAndParseInboundFrame(reply, expectedTxId = txId, secret = secret, transport = transport)
                    .map { Unit }
            },
            onFailure = { Result.failure(it) }
        )
    }

    /**
     * Unified command execution entry point for Bluetooth, Wi-Fi, and direct SmsManager.
     */
    suspend fun sendCommand(command: ControllerCommand): Result<Long> {
        val settings = prefs.getSettingsOnce()
        val transport = _connectionState.value.activeTransport
        val targetOutput = (command as? ControllerCommand.SetOutput)?.outputIndex

        // CommandValidator: prevent duplicate taps while pending
        val active = _activeTransaction.value
        if (active != null && active.status in setOf(
                TransactionStatus.CREATED,
                TransactionStatus.SENT,
                TransactionStatus.DELIVERED,
                TransactionStatus.RECEIVED_BY_ESP32,
                TransactionStatus.EXECUTING
            )
        ) {
            if (targetOutput != null && active.outputIndex == targetOutput) {
                return Result.failure(IllegalStateException("Output ${targetOutput + 1} is already awaiting confirmation"))
            }
        }

        if (transport == TransportType.NONE) {
            return Result.failure(IllegalStateException("No active transport selected"))
        }
        if (transport == TransportType.SMS && settings.devicePhoneNumber.isBlank()) {
            return Result.failure(IllegalStateException("ESP32 SIM phone number is not configured"))
        }

        val masterSecret = prefs.getMasterSecret()
            ?: return Result.failure(IllegalStateException("AES-256 master key is not provisioned"))

        val txId = prefs.nextTransactionId()
        val payload = BinaryPayloadCodec.encode(command)
        val msgType = when (command) {
            is ControllerCommand.RequestHistory -> CryptoProtocol.MessageType.HIST_REQ
            is ControllerCommand.ProvisionMasterKey -> CryptoProtocol.MessageType.PROV_REQ
            else -> CryptoProtocol.MessageType.CMD
        }

        val envelope = CryptoProtocol.encryptEnvelope(
            masterSecret = masterSecret,
            direction = CryptoProtocol.Direction.ANDROID_TO_ESP32,
            messageType = msgType,
            transactionId = txId,
            plaintextPayload = payload
        )
        val frame = CryptoProtocol.encodeFrame(envelope)
        val segEst = smsTransport.estimateSegments(frame)
        val startedAt = System.currentTimeMillis()
        val summaryEn = command.humanLabel(isPersian = false)
        val summaryFa = command.humanLabel(isPersian = true)

        _activeTransaction.value = ActiveTransactionState(
            transactionId = txId,
            outputIndex = targetOutput,
            commandSummary = summaryEn,
            transport = transport,
            status = TransactionStatus.CREATED,
            startedAtMs = startedAt
        )

        if (transport == TransportType.SMS) {
            val smsOutcomeResult = smsTransport.sendDirectSms(
                destinationPhone = settings.devicePhoneNumber,
                encodedFrame = frame,
                preferredSubId = settings.preferredSimSubscriptionId,
                txId = txId,
                costPerSegment = settings.smsCostPerSegment
            )
            return smsOutcomeResult.fold(
                onSuccess = { outcome ->
                    _selectedSim.value = outcome.sim
                    val costStr = if (outcome.estimatedCost > 0f) "%.2f".format(outcome.estimatedCost) else "-"
                    dao.insertLog(
                        LogEntryEntity(
                            category = categorizeCommand(command).name,
                            source = LogSource.ANDROID.name,
                            timestamp = startedAt,
                            transport = TransportType.SMS.name,
                            transactionId = txId,
                            messageType = msgType.name,
                            destination = settings.devicePhoneNumber,
                            sender = outcome.sim.phoneNumber.ifBlank { settings.userPhoneNumber.ifBlank { "SIM ${outcome.sim.slotNumber}" } },
                            humanSummaryEn = summaryEn,
                            humanSummaryFa = summaryFa,
                            technicalDetail = "v2 tx=$txId (${outcome.segmentEstimate.encoding})",
                            deliveryStatus = TransactionStatus.CREATED.name,
                            executionStatus = TransactionStatus.SENT.name,
                            smsSegments = outcome.segmentEstimate.segmentCount,
                            smsEncoding = outcome.segmentEstimate.encoding.name,
                            simSubscriptionId = outcome.sim.subscriptionId,
                            simSlot = outcome.sim.slotNumber,
                            carrierName = outcome.sim.carrierName,
                            estimatedCostDisplay = costStr
                        )
                    )
                    pendingSmsCommands[txId] = command to startedAt
                    _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.SENT)
                    _activeSmsInfo.value = ActiveSmsDispatchInfo(
                        transactionId = txId,
                        destinationPhone = settings.devicePhoneNumber,
                        simSlot = outcome.sim.slotNumber,
                        carrierName = outcome.sim.carrierName,
                        segmentEstimate = outcome.segmentEstimate,
                        estimatedCost = outcome.estimatedCost,
                        humanSummary = summaryEn,
                        deliveryStatus = TransactionStatus.SENT,
                        createdAtMs = startedAt
                    )
                    startSmsTimeoutWatchdog(txId, settings.smsTimeoutSec * 1000L)
                    Result.success(txId)
                },
                onFailure = { err ->
                    dao.insertLog(
                        LogEntryEntity(
                            category = categorizeCommand(command).name,
                            source = LogSource.ANDROID.name,
                            timestamp = startedAt,
                            transport = TransportType.SMS.name,
                            transactionId = txId,
                            messageType = msgType.name,
                            destination = settings.devicePhoneNumber,
                            humanSummaryEn = summaryEn,
                            humanSummaryFa = summaryFa,
                            deliveryStatus = TransactionStatus.EXECUTION_FAILED.name,
                            executionStatus = TransactionStatus.EXECUTION_FAILED.name,
                            smsSegments = segEst.segmentCount,
                            smsEncoding = segEst.encoding.name,
                            errorDetail = err.message ?: "Direct SMS failed"
                        )
                    )
                    _activeTransaction.value = _activeTransaction.value?.copy(
                        status = TransactionStatus.EXECUTION_FAILED,
                        errorDetail = err.message
                    )
                    Result.failure(err)
                }
            )
        }

        // Local Bluetooth or Wi-Fi synchronous command
        dao.insertLog(
            LogEntryEntity(
                category = categorizeCommand(command).name,
                source = LogSource.ANDROID.name,
                timestamp = startedAt,
                transport = transport.name,
                transactionId = txId,
                messageType = msgType.name,
                destination = settings.deviceName,
                sender = settings.userPhoneNumber.ifBlank { "Android App" },
                humanSummaryEn = summaryEn,
                humanSummaryFa = summaryFa,
                technicalDetail = "v2 tx=$txId len=${frame.length}ch",
                deliveryStatus = TransactionStatus.SENT.name,
                executionStatus = TransactionStatus.EXECUTING.name
            )
        )

        _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.EXECUTING)
        val rawResult = when (transport) {
            TransportType.BLUETOOTH -> bluetoothTransport.sendAndReceiveLine(frame, settings.bluetoothTimeoutSec * 1000L)
            TransportType.WIFI -> wifiTransport.sendFrame(frame)
            else -> Result.failure(IllegalStateException("Unsupported transport"))
        }

        val elapsed = System.currentTimeMillis() - startedAt
        return rawResult.fold(
            onSuccess = { replyFrame ->
                val parsed = verifyAndParseInboundFrame(replyFrame, expectedTxId = txId, secret = masterSecret, transport = transport)
                parsed.fold(
                    onSuccess = { response ->
                        applyConfirmedResponse(txId, command, response, transport, elapsed, System.currentTimeMillis())
                        Result.success(txId)
                    },
                    onFailure = { err ->
                        markTransactionFailed(txId, TransactionStatus.EXECUTION_FAILED, elapsed, err.message ?: "Auth error")
                        Result.failure(err)
                    }
                )
            },
            onFailure = { err ->
                val isTimeout = err.message?.contains("timeout", ignoreCase = true) == true
                markTransactionFailed(
                    txId,
                    if (isTimeout) TransactionStatus.RESPONSE_TIMEOUT else TransactionStatus.EXECUTION_FAILED,
                    elapsed,
                    err.message ?: "Transport error"
                )
                Result.failure(err)
            }
        )
    }

    private fun startSmsTimeoutWatchdog(txId: Long, timeoutMs: Long) {
        smsTimeoutJobs[txId]?.cancel()
        smsTimeoutJobs[txId] = scope.launch {
            delay(timeoutMs)
            val removed = pendingSmsCommands.remove(txId)
            if (removed != null) {
                val elapsed = System.currentTimeMillis() - removed.second
                markTransactionFailed(txId, TransactionStatus.RESPONSE_TIMEOUT, elapsed, "SMS ACK timeout after ${timeoutMs / 1000}s")
            }
        }
    }

    suspend fun onSmsRadioSentCallback(txId: Long, success: Boolean, errorDetail: String?) {
        if (success) {
            dao.updateDeliveryByTxId(txId, TransactionStatus.SENT.name, "")
            if (_activeTransaction.value?.transactionId == txId) {
                _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.SENT)
            }
            if (_activeSmsInfo.value?.transactionId == txId) {
                _activeSmsInfo.value = _activeSmsInfo.value?.copy(deliveryStatus = TransactionStatus.SENT)
            }
        } else {
            smsTimeoutJobs.remove(txId)?.cancel()
            pendingSmsCommands.remove(txId)
            val existing = dao.getLogByTxId(txId)
            val elapsed = existing?.let { System.currentTimeMillis() - it.timestamp } ?: 0L
            markTransactionFailed(txId, TransactionStatus.EXECUTION_FAILED, elapsed, errorDetail ?: "SMS send failure")
        }
    }

    suspend fun onSmsCarrierDeliveredCallback(txId: Long, delivered: Boolean) {
        if (delivered) {
            dao.updateDeliveryByTxId(txId, TransactionStatus.DELIVERED.name, "")
            if (_activeTransaction.value?.transactionId == txId && _activeTransaction.value?.status == TransactionStatus.SENT) {
                _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.DELIVERED)
            }
            if (_activeSmsInfo.value?.transactionId == txId) {
                _activeSmsInfo.value = _activeSmsInfo.value?.copy(deliveryStatus = TransactionStatus.DELIVERED)
            }
        }
    }

    /**
     * Invoked automatically by SmsInboundReceiver for controller-candidate SMS messages.
     * Ignores unrelated/invalid frames, validates GCM tag, ReplayGuard, and exact transaction ID.
     */
    suspend fun onInboundSmsReceived(senderPhone: String, rawBody: String, receivedAtMs: Long) {
        val secret = prefs.getMasterSecret() ?: return
        val trimmed = rawBody.trim()

        if (trimmed.startsWith(CryptoProtocol.SMS_PREFIX)) {
            val envBytes = runCatching { CryptoProtocol.decodeFrame(trimmed) }.getOrNull() ?: return
            val decoded = try {
                CryptoProtocol.decryptEnvelope(
                    masterSecret = secret,
                    direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
                    envelope = envBytes
                )
            } catch (e: AEADBadTagException) {
                recordSecurityEvent("Inbound SMS GCM auth tag rejected from $senderPhone", "اصالت پیامک دریافتی رد شد")
                return
            } catch (_: Throwable) {
                return
            }

            val replayStatus = replayGuard.checkAndRecordInbound(decoded.transactionId, decoded.nonce, decoded.payload)
            if (replayStatus != ReplayStatus.ACCEPTED) {
                recordSecurityEvent("Duplicate/replayed SMS response rejected (Tx=${decoded.transactionId})", "پاسخ پیامکی تکراری یا بازپخش رد شد")
                return
            }

            val pendingEntry = pendingSmsCommands.remove(decoded.transactionId)
            val existingLog = dao.getLogByTxId(decoded.transactionId)
            if (pendingEntry == null && existingLog == null) {
                // Unrelated transaction ID not belonging to any tracked command
                return
            }
            smsTimeoutJobs.remove(decoded.transactionId)?.cancel()

            val startedAt = pendingEntry?.second ?: existingLog?.timestamp ?: receivedAtMs
            val elapsed = (receivedAtMs - startedAt).coerceAtLeast(0L)
            val response = BinaryPayloadCodec.decodeResponse(decoded.payload)

            if (_activeTransaction.value?.transactionId == decoded.transactionId) {
                _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.RECEIVED_BY_ESP32)
            }
            applyConfirmedResponse(decoded.transactionId, pendingEntry?.first, response, TransportType.SMS, elapsed, receivedAtMs)
            if (_activeSmsInfo.value?.transactionId == decoded.transactionId) {
                _activeSmsInfo.value = _activeSmsInfo.value?.copy(deliveryStatus = TransactionStatus.EXECUTED_SUCCESS)
            }
            return
        }

        // Legacy compatibility only if sender matches configured ESP32 phone AND a pending transaction exists
        if (LegacyStatusParser.canParse(trimmed)) {
            val legacy = LegacyStatusParser.parse(trimmed) ?: return
            val latestPending = pendingSmsCommands.entries.firstOrNull() ?: return
            val txId = latestPending.key
            pendingSmsCommands.remove(txId)
            smsTimeoutJobs.remove(txId)?.cancel()
            val elapsed = (receivedAtMs - latestPending.value.second).coerceAtLeast(0L)
            applyConfirmedResponse(txId, latestPending.value.first, legacy, TransportType.SMS, elapsed, receivedAtMs)
        }
    }

    fun clearActiveTransaction() {
        _activeTransaction.value = null
    }

    fun clearActiveSmsInfo() {
        _activeSmsInfo.value = null
    }

    private suspend fun verifyAndParseInboundFrame(
        rawFrame: String,
        expectedTxId: Long?,
        secret: ByteArray,
        transport: TransportType
    ): Result<ControllerResponse> {
        if (!rawFrame.trim().startsWith(CryptoProtocol.SMS_PREFIX)) {
            if (LegacyStatusParser.canParse(rawFrame)) {
                val legacy = LegacyStatusParser.parse(rawFrame)
                if (legacy != null) return Result.success(legacy)
            }
            return Result.failure(IllegalArgumentException("Invalid frame format"))
        }

        return try {
            val envBytes = CryptoProtocol.decodeFrame(rawFrame)
            val decoded = CryptoProtocol.decryptEnvelope(
                masterSecret = secret,
                direction = CryptoProtocol.Direction.ESP32_TO_ANDROID,
                envelope = envBytes
            )
            if (expectedTxId != null && decoded.transactionId != expectedTxId) {
                return Result.failure(IllegalStateException("Transaction ID mismatch (got ${decoded.transactionId}, expected $expectedTxId)"))
            }
            val replayStatus = replayGuard.checkAndRecordInbound(decoded.transactionId, decoded.nonce, decoded.payload)
            if (replayStatus != ReplayStatus.ACCEPTED) {
                recordSecurityEvent("Replay/duplicate packet blocked (Tx=${decoded.transactionId})", "بسته تکراری یا حمله بازپخش مسدود شد")
                return Result.failure(IllegalStateException("Replay or duplicate transaction rejected"))
            }
            Result.success(BinaryPayloadCodec.decodeResponse(decoded.payload))
        } catch (e: AEADBadTagException) {
            recordSecurityEvent("GCM auth tag failure over $transport", "خطای احراز اصالت بسته رمزنگاری‌شده")
            Result.failure(IllegalStateException("Authentication tag verification failed", e))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun applyConfirmedResponse(
        txId: Long,
        command: ControllerCommand?,
        response: ControllerResponse,
        transport: TransportType,
        elapsedMs: Long,
        responseAtMs: Long
    ) {
        val curDevice = dao.getDeviceStateOnce() ?: DeviceStateEntity()

        when (response) {
            is ControllerResponse.CommandAck -> {
                if (response.success) {
                    if (command is ControllerCommand.SetOutput) {
                        val existing = dao.getOutputsOnce().firstOrNull { it.index == command.outputIndex }
                        if (existing != null) {
                            dao.upsertOutput(
                                existing.copy(
                                    isOn = command.turnOn,
                                    lastConfirmedState = command.turnOn,
                                    timerRemainingSec = if (command.durationSeconds > 0) command.durationSeconds else 0,
                                    timerTotalSec = command.durationSeconds,
                                    lastOnTimestamp = if (command.turnOn) responseAtMs else existing.lastOnTimestamp,
                                    lastOffTimestamp = if (!command.turnOn) responseAtMs else existing.lastOffTimestamp,
                                    lastCommand = command.humanLabel(false),
                                    totalActivations = if (command.turnOn) existing.totalActivations + 1 else existing.totalActivations,
                                    lastUpdatedByEsp = true
                                )
                            )
                        }
                    } else if (command is ControllerCommand.ChangeDevicePassword) {
                        prefs.saveDevicePassword(command.newPassword)
                    } else if (command is ControllerCommand.SetSimPin) {
                        prefs.saveSimPin(command.simPin)
                    } else if (command is ControllerCommand.SetSecurityArmed) {
                        dao.upsertDeviceState(curDevice.copy(securityArmed = command.armed))
                    } else if (command is ControllerCommand.SetOutputSchedule) {
                        dao.updateOutputSchedule(
                            command.outputIndex,
                            Json.encodeToString(OutputScheduleConfig.serializer(), command.schedule)
                        )
                    }

                    response.outputMask?.let { mask -> syncOutputsFromMask(mask, IntArray(8), responseAtMs) }

                    dao.upsertDeviceState(
                        curDevice.copy(
                            lastSuccessfulCommTime = responseAtMs,
                            lastResponseTimeMs = elapsedMs
                        )
                    )
                    dao.updateLogByTxId(
                        txId = txId,
                        deliveryStatus = TransactionStatus.DELIVERED.name,
                        executionStatus = TransactionStatus.EXECUTED_SUCCESS.name,
                        response = response.detail.ifBlank { "ACK OK" },
                        responseTimeMs = elapsedMs,
                        responseTimestamp = responseAtMs,
                        errorDetail = ""
                    )
                    _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.EXECUTED_SUCCESS)
                } else {
                    markTransactionFailed(txId, TransactionStatus.EXECUTION_FAILED, elapsedMs, response.detail)
                }
            }

            is ControllerResponse.StatusSnapshot -> {
                syncOutputsFromMask(response.outputMask, response.outputTimersSec, responseAtMs)
                syncInputsFromMask(response.inputMask, responseAtMs)

                response.poolDistanceCm?.let { distCm ->
                    val cfg = prefs.getSettingsOnce().poolConfig
                    val depthCm = cfg.depthMeters * 100f
                    val waterCm = (depthCm - distCm).coerceIn(0f, depthCm)
                    val pct = ((waterCm / cfg.maxWaterHeightCm) * 100f).coerceIn(0f, 100f)
                    val volLiters = (cfg.lengthMeters * cfg.widthMeters * (waterCm / 100f)) * 1000f
                    dao.insertPoolSample(
                        PoolSampleEntity(
                            timestamp = responseAtMs,
                            distanceCm = distCm,
                            waterLevelCm = waterCm,
                            fillPercentage = pct,
                            volumeLiters = volLiters
                        )
                    )
                }

                dao.upsertDeviceState(
                    curDevice.copy(
                        sim800State = if (response.sim800Ready) "Ready" else "Error / Offline",
                        gsmSignalCsq = response.gsmCsq,
                        securityArmed = response.securityArmed,
                        lastSuccessfulStatusTime = responseAtMs,
                        lastSuccessfulCommTime = responseAtMs,
                        lastResponseTimeMs = elapsedMs,
                        firmwareVersion = response.firmwareVersion
                    )
                )

                dao.updateLogByTxId(
                    txId = txId,
                    deliveryStatus = TransactionStatus.DELIVERED.name,
                    executionStatus = TransactionStatus.EXECUTED_SUCCESS.name,
                    response = "Status Synced (CSQ=${response.gsmCsq})",
                    responseTimeMs = elapsedMs,
                    responseTimestamp = responseAtMs,
                    errorDetail = ""
                )
                _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.EXECUTED_SUCCESS)
            }

            is ControllerResponse.EspHistoryBatch -> {
                response.records.forEach { rec ->
                    dao.insertLog(
                        LogEntryEntity(
                            category = LogCategory.OUTPUT_ACTIVITY.name,
                            source = LogSource.ESP32.name,
                            timestamp = rec.epochSec * 1000L,
                            transport = rec.triggerSource,
                            transactionId = txId,
                            humanSummaryEn = "ESP32 Event: Output ${rec.outputIndex + 1} turned ${if (rec.turnedOn) "ON" else "OFF"}",
                            humanSummaryFa = "رویداد ESP32: خروجی ${rec.outputIndex + 1} ${if (rec.turnedOn) "روشن" else "خاموش"} شد",
                            executionStatus = TransactionStatus.EXECUTED_SUCCESS.name
                        )
                    )
                }
                dao.updateLogByTxId(
                    txId,
                    TransactionStatus.DELIVERED.name,
                    TransactionStatus.EXECUTED_SUCCESS.name,
                    "Imported ${response.records.size} ESP32 records",
                    elapsedMs,
                    responseAtMs,
                    ""
                )
                _activeTransaction.value = _activeTransaction.value?.copy(status = TransactionStatus.EXECUTED_SUCCESS)
            }

            is ControllerResponse.ProvisionAck -> Unit
        }
    }

    private suspend fun syncOutputsFromMask(mask: Int, timersSec: IntArray, now: Long) {
        val existing = dao.getOutputsOnce()
        val updated = existing.map { out ->
            val bitOn = ((mask shr out.index) and 1) == 1
            val rem = timersSec.getOrElse(out.index) { 0 }
            out.copy(
                isOn = bitOn,
                lastConfirmedState = bitOn,
                timerRemainingSec = rem,
                timerTotalSec = if (rem > out.timerTotalSec) rem else out.timerTotalSec,
                lastOnTimestamp = if (bitOn && !out.isOn) now else out.lastOnTimestamp,
                lastOffTimestamp = if (!bitOn && out.isOn) now else out.lastOffTimestamp,
                lastUpdatedByEsp = true
            )
        }
        dao.upsertOutputs(updated)
    }

    private suspend fun syncInputsFromMask(mask: Int, now: Long) {
        val existing = dao.getInputsOnce()
        val updated = existing.map { inp ->
            val active = ((mask shr inp.index) and 1) == 1
            if (active != inp.isTriggered) {
                dao.insertLog(
                    LogEntryEntity(
                        category = LogCategory.INPUT_EVENT.name,
                        source = LogSource.ESP32.name,
                        timestamp = now,
                        transport = _connectionState.value.activeTransport.name,
                        humanSummaryEn = "${inp.customName} changed to ${if (active) "Triggered" else "Normal"}",
                        humanSummaryFa = "وضعیت ${inp.customName} به ${if (active) "تحریک‌شده" else "عادی"} تغییر یافت",
                        executionStatus = TransactionStatus.EXECUTED_SUCCESS.name
                    )
                )
            }
            inp.copy(
                isTriggered = active,
                lastChangeTimestamp = if (active != inp.isTriggered || inp.lastChangeTimestamp == null) now else inp.lastChangeTimestamp
            )
        }
        dao.upsertInputs(updated)
    }

    private suspend fun markTransactionFailed(
        txId: Long,
        status: TransactionStatus,
        elapsedMs: Long,
        error: String
    ) {
        dao.updateLogByTxId(
            txId = txId,
            deliveryStatus = TransactionStatus.SENT.name,
            executionStatus = status.name,
            response = "",
            responseTimeMs = elapsedMs,
            responseTimestamp = System.currentTimeMillis(),
            errorDetail = error
        )
        _activeTransaction.value = _activeTransaction.value?.copy(
            status = status,
            errorDetail = error
        )
    }

    private suspend fun recordCommLog(
        transport: TransportType,
        en: String,
        fa: String,
        success: Boolean,
        error: String
    ) {
        dao.insertLog(
            LogEntryEntity(
                category = LogCategory.COMMUNICATION.name,
                source = LogSource.ANDROID.name,
                timestamp = System.currentTimeMillis(),
                transport = transport.name,
                humanSummaryEn = en,
                humanSummaryFa = fa,
                executionStatus = if (success) TransactionStatus.EXECUTED_SUCCESS.name else TransactionStatus.EXECUTION_FAILED.name,
                errorDetail = error
            )
        )
    }

    private suspend fun recordSecurityEvent(en: String, fa: String) {
        dao.insertLog(
            LogEntryEntity(
                category = LogCategory.SECURITY.name,
                source = LogSource.ANDROID.name,
                timestamp = System.currentTimeMillis(),
                transport = _connectionState.value.activeTransport.name,
                humanSummaryEn = en,
                humanSummaryFa = fa,
                executionStatus = TransactionStatus.EXECUTION_FAILED.name
            )
        )
    }

    private fun categorizeCommand(command: ControllerCommand): LogCategory = when (command) {
        is ControllerCommand.SetOutput, is ControllerCommand.SetOutputSchedule -> LogCategory.OUTPUT_ACTIVITY
        is ControllerCommand.ChangeDevicePassword,
        is ControllerCommand.SetSimPin,
        is ControllerCommand.UpdateAuthorizedNumber,
        is ControllerCommand.SetSecurityArmed,
        is ControllerCommand.ProvisionMasterKey -> LogCategory.SECURITY
        else -> LogCategory.COMMAND
    }
}
