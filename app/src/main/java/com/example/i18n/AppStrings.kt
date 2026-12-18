package com.example.i18n

interface AppStrings {
    val appTitle: String
    val appSubtitle: String

    // Bottom Navigation (exactly 3)
    val navOverview: String
    val navHistory: String
    val navSettings: String

    // Initial Connection Selection (no technical names on first choice)
    val selectAccessModeTitle: String
    val selectAccessModeSubtitle: String
    val nearbyDeviceTitle: String
    val nearbyDeviceDesc: String
    val remoteDeviceTitle: String
    val remoteDeviceDesc: String
    val chooseNearbyMethod: String
    val bluetoothOption: String
    val bluetoothOptionDesc: String
    val wifiOption: String
    val wifiOptionDesc: String
    val autoOption: String
    val autoOptionDesc: String
    val back: String
    val cancel: String
    val connect: String
    val disconnect: String
    val retry: String
    val save: String
    val confirm: String
    val close: String
    val delete: String
    val pasteAck: String
    val importAckTitle: String
    val importAckHint: String
    val verifyAndApply: String

    // Bluetooth & Wi-Fi discovery
    val btScanning: String
    val btPairedDevices: String
    val btDiscoveredDevices: String
    val btConnectClassic: String
    val btTimeoutNotice: String
    val btSwitchToWifiNotice: String
    val btPermissionRequired: String
    val grantPermission: String
    val wifiTargetSsid: String
    val wifiConnecting: String
    val wifiNoInternetNote: String
    val autoTryingBluetooth: String
    val autoFallbackWifi: String

    // Connection & Transaction states
    val statusConnected: String
    val statusConnecting: String
    val statusAuthenticating: String
    val statusDisconnected: String
    val statusError: String
    val transportBluetooth: String
    val transportWifi: String
    val transportSms: String
    val transportNone: String

    // Overview Dashboard
    val connectionStatus: String
    val activeMethod: String
    val bluetoothState: String
    val wifiState: String
    val sim800State: String
    val gsmSignal: String
    val securityStatus: String
    val armed: String
    val disarmed: String
    val encryptedV2: String
    val keyNotProvisioned: String
    val refreshStatus: String
    val noAutoPollingNote: String
    val lastStatusUpdate: String
    val lastCommunication: String
    val lastResponseTime: String
    val never: String
    val msUnit: String
    val secUnit: String
    val minUnit: String
    val hourUnit: String

    // Outputs
    val outputsTitle: String
    val outputDefaultPrefix: String
    val turnOn: String
    val turnOff: String
    val timerAction: String
    val stateOn: String
    val stateOff: String
    val remaining: String
    val lastActivation: String
    val lastDeactivation: String
    val lastCommand: String
    val lastConfirmed: String
    val totalActivations: String
    val outputDetails: String
    val quickTimerTitle: String
    val durationLabel: String
    val startTimedOn: String
    val startTimedOff: String
    val advancedScheduling: String
    val repeatingCycle: String
    val onDuration: String
    val offDuration: String
    val dailySchedule: String
    val weeklySchedule: String
    val monthlyDays: String
    val specificOnTime: String
    val specificOffTime: String
    val saveSchedule: String
    val clearSchedule: String

    // Inputs
    val inputsTitle: String
    val inputDefaultPrefix: String
    val inputMonitoringOnly: String
    val inputActive: String
    val inputInactive: String
    val linkedOutput: String
    val securityZone: String
    val unlinked: String

    // Pool Monitoring
    val poolTitle: String
    val waterLevel: String
    val waterPercentage: String
    val overflowAlert: String
    val lowLevelAlert: String
    val normalLevel: String
    val estimatedFillTime: String
    val estimatedEmptyTime: String
    val insufficientHistory: String
    val poolDimensions: String
    val lengthLabel: String
    val widthLabel: String
    val depthLabel: String
    val overflowOffsetLabel: String
    val poolDetails: String
    val sensorModel: String

    // Transaction Feedback
    val txSent: String
    val txDelivered: String
    val txReceivedEsp: String
    val txExecuting: String
    val txSuccess: String
    val txFailed: String
    val txTimeout: String
    val smsReadyToSend: String
    val smsSegmentEstimate: String
    val smsEstimatedCost: String
    val smsCostPerSegmentLabel: String
    val smsPermissionRequired: String
    val smsDirectSentNote: String
    val selectSimTitle: String
    val simAutoSelected: String
    val noActiveSimError: String
    val simSlotLabel: String
    val smsOperatorNote: String
    val provisionViaLocalNow: String
    val provisionSuccessMsg: String
    val provisionRequiresLocalLink: String

    // History & Logs
    val historyTitle: String
    val searchLogsHint: String
    val filterAll: String
    val filterCommands: String
    val filterCommunication: String
    val filterSystem: String
    val filterOutputs: String
    val filterInputs: String
    val filterSecurity: String
    val filterSuccess: String
    val filterFailed: String
    val filterPending: String
    val sourceAndroid: String
    val sourceEsp32: String
    val exportCsv: String
    val exportPdf: String
    val clearHistory: String
    val clearHistoryConfirm: String
    val noLogsYet: String
    val technicalDiagnostics: String
    val protocolSpecTitle: String
    val runSelfTests: String

    // Security & App Lock
    val appLockTitle: String
    val unlockWithBiometric: String
    val enterPinPrompt: String
    val incorrectPin: String
    val defaultPasswordWarningTitle: String
    val defaultPasswordWarningBody: String
    val changePasswordTitle: String
    val currentPassword: String
    val newPassword: String
    val confirmNewPassword: String
    val passwordMismatch: String
    val simPinTitle: String
    val authorizedNumbersTitle: String
    val addPhoneNumber: String
    val masterKeyProvisionTitle: String
    val provisionKeyAction: String
    val generateNewMasterKey: String

    // Settings
    val settingsTitle: String
    val languageSetting: String
    val themeSetting: String
    val themeSystem: String
    val themeLight: String
    val themeDark: String
    val dynamicColorSetting: String
    val communicationSettings: String
    val btTimeoutSec: String
    val wifiTimeoutSec: String
    val smsTimeoutSec: String
    val deviceConfigTitle: String
    val deviceNameLabel: String
    val deviceSimNumberLabel: String
    val userPhoneNumberLabel: String
    val wifiPasswordLabel: String
    val appLockSetting: String
    val autoLockMinutes: String
    val customizeNames: String
    val backupData: String
    val restoreData: String
    val firmwareCompatTitle: String
    val resetSetupWizard: String

    // Setup Wizard
    val wizardTitle: String
    val wizardStep: String
    val wizardNext: String
    val wizardSkipTest: String
    val wizardFinish: String
    val wizardTestComm: String
    val wizardWelcomeDesc: String
    val wizardKeyDesc: String
    val wizardCompleteMsg: String

    // Validation & Errors
    val errEmptyPhone: String
    val errNoMasterKey: String
    val errCommandPending: String
    val errInvalidFrame: String
    val errReplayDetected: String
    val errAuthFailed: String
}
