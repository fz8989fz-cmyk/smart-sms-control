package com.example.transport

import com.example.security.SmsSegmentCalculator

enum class AccessMode {
    NEARBY,
    REMOTE
}

enum class NearbyTransportMode {
    BLUETOOTH,
    WIFI,
    AUTO
}

enum class TransportType {
    BLUETOOTH,
    WIFI,
    SMS,
    NONE
}

enum class ConnectionPhase {
    DISCONNECTED,
    CONNECTING,
    AUTHENTICATING,
    CONNECTED,
    FALLBACK_TO_WIFI,
    ERROR
}

enum class TransactionStatus {
    CREATED,
    SENT,
    DELIVERED,
    RECEIVED_BY_ESP32,
    EXECUTING,
    EXECUTED_SUCCESS,
    EXECUTION_FAILED,
    RESPONSE_TIMEOUT
}

data class BluetoothDeviceInfo(
    val name: String,
    val address: String,
    val isBonded: Boolean,
    val rssi: Int? = null
)

data class ConnectionUiState(
    val accessMode: AccessMode? = null,
    val nearbyMode: NearbyTransportMode? = null,
    val activeTransport: TransportType = TransportType.NONE,
    val phase: ConnectionPhase = ConnectionPhase.DISCONNECTED,
    val bluetoothStateLabel: String = "Disconnected",
    val wifiStateLabel: String = "Disconnected",
    val connectedDeviceName: String? = null,
    val connectedDeviceAddress: String? = null,
    val statusDetail: String = ""
)

data class ActiveSmsDispatchInfo(
    val transactionId: Long,
    val destinationPhone: String,
    val simSlot: Int,
    val carrierName: String,
    val segmentEstimate: SmsSegmentCalculator.SegmentEstimate,
    val estimatedCost: Float,
    val humanSummary: String,
    val deliveryStatus: TransactionStatus,
    val createdAtMs: Long
)

data class ActiveTransactionState(
    val transactionId: Long,
    val outputIndex: Int?,
    val commandSummary: String,
    val transport: TransportType,
    val status: TransactionStatus,
    val startedAtMs: Long,
    val errorDetail: String? = null
)
